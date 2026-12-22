import { computeFingerprint } from './queue.mjs';
import { evaluateProposal } from './rules.mjs';

function autoBranchName(nowMs, itemId) {
    const date = new Date(nowMs);
    const stamp = `${date.getUTCFullYear()}${String(date.getUTCMonth() + 1).padStart(2, '0')}${String(
        date.getUTCDate()
    ).padStart(2, '0')}-${String(date.getUTCHours()).padStart(2, '0')}${String(date.getUTCMinutes()).padStart(2, '0')}`;
    return `auto/ai-fix-${stamp}-${itemId}`;
}

/**
 * PR 提案编排与评审事件闭环（M2）：
 * - enqueueProposal：入持久化队列（按来源优先级 + 需求指纹去重/背压）；
 * - processNext：领取任务 → 可注入 generator 生成提案 → 规则校验 → GitHub 建 PR → 审计/指标/告警；
 *   GitHub 熔断/限流时放回队列延迟重试，避免雪崩；
 * - handleReviewEvent：处理 Webhook 的评审/CI/合并事件，统计指标、写审计、REQUEST_CHANGES 回流建跟进任务。
 * 不直接实现代码生成/LLM：generator 由测试或后续宿主 Agent 注入。
 */
export function createProposalPipeline({
    queue,
    generator = null,
    github = null,
    audit = null,
    metrics = null,
    alerts = null,
    config = {},
    logger = null,
    rateLimiter = null,
    deferMs = 5000,
    now = () => Date.now()
} = {}) {
    if (!queue) throw new Error('createProposalPipeline 需要 queue');

    function appendAudit(entry) {
        if (!audit || typeof audit.append !== 'function') return null;
        try {
            return audit.append(entry);
        } catch (error) {
            logger?.error?.('audit.append_failed', { error, action: entry?.action });
            return null;
        }
    }

    function alert(kind, detail) {
        if (!alerts || typeof alerts.record !== 'function') return null;
        try {
            return alerts.record(kind, detail);
        } catch {
            return null;
        }
    }

    function enqueueProposal({ sourceType = 'user_request', payload = {}, traceId = '-', fingerprint = null } = {}) {
        const fp = fingerprint || computeFingerprint(`proposal:${sourceType}`, payload);
        let result;
        try {
            result = queue.enqueue({
                type: 'proposal',
                sourceType,
                payload,
                traceId,
                fingerprint: fp
            });
        } catch (error) {
            if (error?.code === 'QUEUE_FULL') {
                logger?.warn?.('proposal.queue_full', { traceId });
                return { queued: false, duplicate: false, reason: 'QUEUE_FULL', message: error.message };
            }
            throw error;
        }
        if (result.duplicate) {
            logger?.info?.('proposal.duplicate', {
                traceId,
                itemId: result.item?.id,
                reason: result.reason
            });
            return {
                queued: false,
                duplicate: true,
                reason: result.reason,
                item: result.item
            };
        }
        logger?.info?.('proposal.queued', {
            traceId,
            itemId: result.item.id,
            sourceType,
            priority: result.item.priority
        });
        return { queued: true, duplicate: false, reason: null, item: result.item };
    }

    async function processNext() {
        if (!generator || typeof generator.generate !== 'function') {
            throw new Error('未配置可用的 proposalGenerator（需要 generate()）');
        }
        if (!github || typeof github.createPullRequest !== 'function') {
            throw new Error('未配置可用的 GitHub 客户端（需要 createPullRequest()）');
        }
        const item = queue.claim();
        if (!item) return { status: 'idle' };
        const traceId = item.traceId || '-';
        if (metrics) metrics.inc('tasks_total');

        if (rateLimiter && typeof rateLimiter.consume === 'function') {
            const ticket = rateLimiter.consume('proposal-generate');
            if (!ticket.allowed) {
                queue.release(item.id, { delayMs: Math.max(deferMs, ticket.retryAfterMs || 0) });
                logger?.warn?.('proposal.rate_limited', { traceId, itemId: item.id });
                return { status: 'deferred', reason: 'RATE_LIMITED', retryAfterMs: ticket.retryAfterMs, item };
            }
        }

        let proposal;
        try {
            proposal = await generator.generate({
                item,
                sourceType: item.sourceType,
                payload: item.payload,
                config,
                traceId
            });
        } catch (error) {
            const code = error?.code || 'GENERATION_FAILED';
            if (metrics) metrics.inc('tasks_failed_total');
            alert('scan_error', { traceId, code, message: error?.message || String(error) });
            queue.fail(
                item.id,
                { code, message: error?.message || String(error) },
                { retryable: Boolean(error?.retryable) }
            );
            logger?.warn?.('proposal.generation_failed', { traceId, itemId: item.id, code });
            return {
                status: 'failed',
                stage: 'generate',
                item,
                error: { code, message: error?.message || String(error) }
            };
        }

        const validShape =
            proposal &&
            typeof proposal === 'object' &&
            typeof proposal.title === 'string' &&
            proposal.title.trim().length > 0 &&
            Array.isArray(proposal.files);
        if (!validShape) {
            const error = { code: 'INVALID_PROPOSAL', message: '提案缺少 title 或 files 列表' };
            if (metrics) metrics.inc('tasks_failed_total');
            alert('scan_error', { traceId, code: error.code });
            queue.fail(item.id, error, { retryable: false });
            logger?.warn?.('proposal.invalid', { traceId, itemId: item.id });
            return { status: 'failed', stage: 'validate', item, error };
        }

        const decision = evaluateProposal(proposal.files, {
            sourceType: item.sourceType,
            config,
            whitelistPaths: Array.isArray(proposal.whitelistPaths) ? proposal.whitelistPaths : [],
            allowFormatOnly: Boolean(proposal.allowFormatOnly)
        });
        if (!decision.allowed) {
            const code = decision.requiresUserConfirmation ? 'NEEDS_USER_CONFIRMATION' : 'RULES_DENIED';
            const error = {
                code,
                message: decision.violations[0]?.message || '提案未通过边界规则',
                violations: decision.violations
            };
            if (metrics) metrics.inc('tasks_failed_total');
            appendAudit({
                actor: 'agent',
                action: 'proposal.denied',
                object: item.id,
                detail: {
                    traceId,
                    sourceType: item.sourceType,
                    code,
                    violations: decision.violations.map((violation) => violation.code)
                }
            });
            queue.fail(item.id, error, { retryable: false });
            alert('scan_error', { traceId, code });
            logger?.warn?.('proposal.denied', { traceId, itemId: item.id, code });
            return { status: 'denied', item, decision, error };
        }

        const branch = typeof proposal.branch === 'string' && proposal.branch.trim()
            ? proposal.branch.trim()
            : autoBranchName(now(), item.id);
        const owner = proposal.owner || config.github?.owner;
        const repo = proposal.repo || config.github?.repo;
        let pr;
        try {
            pr = await github.createPullRequest({
                owner,
                repo,
                title: proposal.title.trim(),
                body: typeof proposal.body === 'string' ? proposal.body : '',
                head: branch,
                base: typeof proposal.base === 'string' && proposal.base.trim() ? proposal.base.trim() : 'main',
                draft: Boolean(proposal.draft)
            });
        } catch (error) {
            const code = error?.code || 'PR_CREATE_FAILED';
            const message = error?.message || String(error);
            if (code === 'CIRCUIT_OPEN' || code === 'RATE_LIMITED') {
                queue.release(item.id, { delayMs: Math.max(deferMs, error?.retryAfterMs || 0) });
                if (code !== 'CIRCUIT_OPEN') {
                    alert('pr_create_failed', { traceId, code, message });
                }
                logger?.warn?.('proposal.deferred', { traceId, itemId: item.id, code });
                return { status: 'deferred', reason: code, item };
            }
            if (metrics) metrics.inc('tasks_failed_total');
            alert('pr_create_failed', { traceId, code, message });
            queue.fail(item.id, { code, message }, { retryable: code === 'UPSTREAM_UNAVAILABLE' });
            logger?.warn?.('proposal.publish_failed', { traceId, itemId: item.id, code });
            return { status: 'failed', stage: 'publish', item, error: { code, message } };
        }

        if (metrics) {
            metrics.inc('pr_created_total');
            metrics.inc('tasks_success_total');
        }
        alert('pr_create_succeeded', { traceId });
        const prNumber = pr?.number ?? null;
        const prUrl = pr?.html_url ?? pr?.url ?? null;
        queue.complete(item.id, { prNumber, url: prUrl, branch });
        appendAudit({
            actor: 'agent',
            action: 'pr.created',
            object: prUrl || `pr#${prNumber ?? '?'}`,
            detail: {
                traceId,
                itemId: item.id,
                prNumber,
                branch,
                title: proposal.title.trim(),
                files: proposal.files.map((file) => (typeof file === 'string' ? file : file?.path))
            }
        });
        logger?.info?.('proposal.created', {
            traceId,
            itemId: item.id,
            prNumber,
            branch
        });
        return { status: 'created', item, pr, proposal, branch, prNumber, prUrl };
    }

    /** 处理 Webhook 里的评审/CI/关闭事件（同步，不发起网络）。 */
    function handleReviewEvent({ event, action = null, payload = {}, traceId = '-' } = {}) {
        if (event === 'pull_request_review' && payload?.review) {
            const state = payload.review.state;
            const prNumber = payload.pull_request?.number ?? null;
            const actor = payload.sender?.login || 'github';
            if (state === 'changes_requested') {
                const followUp = enqueueProposal({
                    sourceType: 'review',
                    traceId,
                    fingerprint: computeFingerprint('review-followup', {
                        prNumber,
                        reviewId: payload.review.id ?? null
                    }),
                    payload: {
                        prNumber,
                        headBranch: payload.pull_request?.head?.ref ?? null,
                        reviewId: payload.review.id ?? null,
                        state,
                        body: typeof payload.review.body === 'string' ? payload.review.body.slice(0, 2000) : ''
                    }
                });
                // 重复投递（同 reviewId）不重复计数、不重复写审计。
                if (followUp.duplicate) {
                    return { handled: true, kind: 'changes_requested', duplicate: true, followUp };
                }
                if (metrics) metrics.inc('pr_review_request_changes_total');
                appendAudit({
                    actor,
                    action: 'review.changes_requested',
                    object: `pr#${prNumber ?? '?'}`,
                    detail: { traceId, prNumber, reviewId: payload.review.id ?? null }
                });
                return { handled: true, kind: 'changes_requested', followUp };
            }
            if (state === 'approved') {
                appendAudit({
                    actor,
                    action: 'review.approved',
                    object: `pr#${prNumber ?? '?'}`,
                    detail: { traceId, prNumber, reviewId: payload.review.id ?? null }
                });
                return { handled: true, kind: 'approved' };
            }
            return { handled: true, kind: 'commented_or_other' };
        }
        if (event === 'pull_request' && action === 'closed' && payload?.pull_request) {
            const prNumber = payload.pull_request.number ?? null;
            const merged = Boolean(payload.pull_request.merged);
            appendAudit({
                actor: payload.sender?.login || 'github',
                action: merged ? 'pr.merged' : 'pr.closed',
                object: `pr#${prNumber ?? '?'}`,
                detail: { traceId, prNumber, merged }
            });
            return { handled: true, kind: merged ? 'merged' : 'closed' };
        }
        if (event === 'workflow_run' && action === 'completed' && payload?.workflow_run?.conclusion === 'failure') {
            if (metrics) metrics.inc('ci_failed_total');
            appendAudit({
                actor: payload.sender?.login || 'github',
                action: 'ci.failed',
                object: payload.workflow_run.name || String(payload.workflow_run.id ?? 'workflow'),
                detail: {
                    traceId,
                    runId: payload.workflow_run.id ?? null,
                    headBranch: payload.workflow_run.head_branch ?? null
                }
            });
            return { handled: true, kind: 'ci_failed' };
        }
        return { handled: false };
    }

    return { enqueueProposal, processNext, handleReviewEvent };
}

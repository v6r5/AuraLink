import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { createAlertEngine } from '../src/alerts.mjs';
import { createAuditLog } from '../src/audit.mjs';
import { createDefaultConfig } from '../src/config.mjs';
import { createMetrics } from '../src/metrics.mjs';
import { createProposalPipeline } from '../src/pipeline.mjs';
import { createTaskQueue } from '../src/queue.mjs';

function fixture({ generator, github, config = createDefaultConfig(), thresholds } = {}) {
    const dir = mkdtempSync(path.join(os.tmpdir(), 'auralink-pipeline-test-'));
    const now = () => 1797900000000;
    const queue = createTaskQueue({
        filePath: path.join(dir, 'queue.json'),
        now,
        dedupeWindowMs: 60_000
    });
    const audit = createAuditLog({ filePath: path.join(dir, 'audit.jsonl') });
    const metrics = createMetrics({ startedAt: 0, now });
    const sentAlerts = [];
    const alerts = createAlertEngine({
        thresholds: thresholds || { prFailed: 3, webhookErrors: 5, scanErrors: 5 },
        cooldownMs: 0,
        now,
        sink: (alert) => sentAlerts.push(alert)
    });
    const githubCalls = [];
    const fakeGithub = github || {
        createPullRequest: async (input) => {
            githubCalls.push(input);
            return { number: 7, html_url: 'https://github.com/o/r/pull/7' };
        }
    };
    const logs = [];
    const logger = {
        info: (event, fields) => logs.push({ level: 'info', event, fields }),
        warn: (event, fields) => logs.push({ level: 'warn', event, fields }),
        error: (event, fields) => logs.push({ level: 'error', event, fields })
    };
    const pipeline = createProposalPipeline({
        queue,
        generator,
        github: fakeGithub,
        audit,
        metrics,
        alerts,
        config: {
            ...config,
            github: { ...config.github, owner: 'o', repo: 'r' }
        },
        logger,
        now,
        deferMs: 5000
    });
    return { dir, queue, audit, metrics, alerts, sentAlerts, githubCalls, logs, pipeline, now };
}

function fakeGenerator(proposal) {
    const calls = [];
    return {
        calls,
        generate: async (input) => {
            calls.push(input);
            return typeof proposal === 'function' ? proposal(input) : proposal;
        }
    };
}

test('提案→PR 闭环：生成→规则通过→建 PR→审计/指标/队列完成', async () => {
    const generator = fakeGenerator({
        title: 'fix: 修复登录超时',
        body: 'AI 生成',
        files: [{ path: 'src/login.js', status: 'modified' }]
    });
    const fx = fixture({ generator });
    try {
        const queued = fx.pipeline.enqueueProposal({
            sourceType: 'user_request',
            payload: { goal: '修复登录超时' },
            traceId: 'trace-p-1'
        });
        assert.equal(queued.queued, true);
        assert.equal(queued.item.priority, 100);
        assert.equal(fx.queue.stats().pending, 1);

        const result = await fx.pipeline.processNext();
        assert.equal(result.status, 'created');
        assert.equal(result.prNumber, 7);
        assert.match(result.branch, /^auto\/ai-fix-20261222-0040-q-1$/);
        assert.equal(generator.calls.length, 1);
        assert.equal(generator.calls[0].traceId, 'trace-p-1');
        assert.equal(fx.githubCalls.length, 1);
        assert.equal(fx.githubCalls[0].owner, 'o');
        assert.equal(fx.githubCalls[0].repo, 'r');
        assert.equal(fx.githubCalls[0].head, result.branch);
        assert.equal(fx.githubCalls[0].base, 'main');

        const item = fx.queue.get(queued.item.id);
        assert.equal(item.status, 'done');
        assert.equal(item.result.prNumber, 7);
        assert.equal(fx.metrics.snapshot().counters.tasks_total, 1);
        assert.equal(fx.metrics.snapshot().counters.tasks_success_total, 1);
        assert.equal(fx.metrics.snapshot().counters.pr_created_total, 1);
        assert.equal(fx.audit.verify().ok, true);
        const lastAudit = fx.audit.list().at(-1);
        assert.equal(lastAudit.action, 'pr.created');
        assert.equal(lastAudit.actor, 'agent');
        assert.equal(lastAudit.detail.traceId, 'trace-p-1');
        assert.equal(fx.sentAlerts.length, 0);

        const empty = await fx.pipeline.processNext();
        assert.deepEqual(empty, { status: 'idle' });
    } finally {
        rmSync(fx.dir, { recursive: true, force: true });
    }
});

test('需求指纹去重：active 与窗口内复用，不重复入队/生成', async () => {
    const generator = fakeGenerator({
        title: 'fix',
        files: [{ path: 'src/a.js', status: 'modified' }]
    });
    const fx = fixture({ generator });
    try {
        const first = fx.pipeline.enqueueProposal({ sourceType: 'user_request', payload: { goal: '同一个需求' } });
        const second = fx.pipeline.enqueueProposal({ sourceType: 'user_request', payload: { goal: ' 同一个需求 ' } });
        assert.equal(first.queued, true);
        assert.equal(second.queued, false);
        assert.equal(second.duplicate, true);
        assert.equal(second.reason, 'DUPLICATE_ACTIVE');
        assert.equal(fx.queue.stats().pending, 1);

        await fx.pipeline.processNext();
        const third = fx.pipeline.enqueueProposal({ sourceType: 'user_request', payload: { goal: '同一个需求' } });
        assert.equal(third.duplicate, true);
        assert.equal(third.reason, 'DUPLICATE_RECENT');
        assert.equal(generator.calls.length, 1);
    } finally {
        rmSync(fx.dir, { recursive: true, force: true });
    }
});

test('规则拦截：受保护路径/大改动不创建 PR，写审计并不计入 PR 指标', async () => {
    const generator = fakeGenerator({
        title: 'bad change',
        files: [
            { path: '.github/workflows/ci.yml', status: 'modified' },
            { path: 'src/a.js', status: 'modified' }
        ]
    });
    const fx = fixture({ generator });
    try {
        fx.pipeline.enqueueProposal({ sourceType: 'user_request', payload: { goal: '改 CI' } });
        const result = await fx.pipeline.processNext();
        assert.equal(result.status, 'denied');
        assert.ok(result.decision.violations.some((violation) => violation.code === 'PROTECTED_PATH'));
        assert.equal(fx.githubCalls.length, 0);
        assert.equal(fx.metrics.snapshot().counters.pr_created_total, 0);
        assert.equal(fx.metrics.snapshot().counters.tasks_failed_total, 1);
        assert.equal(fx.audit.list().at(-1).action, 'proposal.denied');
        assert.equal(fx.queue.list()[0].status, 'failed');

        const bigFiles = Array.from({ length: 11 }, (_, i) => ({ path: `src/f${i}.js`, status: 'modified' }));
        const autoGenerator = fakeGenerator({ title: 'big', files: bigFiles });
        const fx2 = fixture({ generator: autoGenerator });
        try {
            fx2.pipeline.enqueueProposal({ sourceType: 'agent_auto', payload: { scan: 'repo' } });
            const bigResult = await fx2.pipeline.processNext();
            assert.equal(bigResult.status, 'denied');
            assert.equal(bigResult.error.code, 'NEEDS_USER_CONFIRMATION');
            assert.equal(bigResult.decision.autoAbandoned, true);
            assert.equal(fx2.githubCalls.length, 0);
        } finally {
            rmSync(fx2.dir, { recursive: true, force: true });
        }
    } finally {
        rmSync(fx.dir, { recursive: true, force: true });
    }
});

test('发布失败：不可重试错误 → failed + 任务失败指标 + 告警；可重试 → 回到 pending', async () => {
    const failure = (code) => ({
        createPullRequest: async () => {
            const error = new Error('boom');
            error.code = code;
            throw error;
        }
    });
    const generator = fakeGenerator({ title: 'fix', files: [{ path: 'src/a.js', status: 'modified' }] });

    const fx = fixture({ generator, github: failure('NOT_FOUND'), thresholds: { prFailed: 1, webhookErrors: 5, scanErrors: 5 } });
    try {
        const queued = fx.pipeline.enqueueProposal({ sourceType: 'user_request', payload: { goal: 'a' } });
        const result = await fx.pipeline.processNext();
        assert.equal(result.status, 'failed');
        assert.equal(result.stage, 'publish');
        assert.equal(fx.queue.get(queued.item.id).status, 'failed');
        assert.equal(fx.metrics.snapshot().counters.tasks_failed_total, 1);
        assert.equal(fx.sentAlerts.at(-1).type, 'pr_create_failed');
        assert.equal(fx.audit.list().length, 0);
    } finally {
        rmSync(fx.dir, { recursive: true, force: true });
    }

    const transient = fixture({ generator, github: failure('UPSTREAM_UNAVAILABLE') });
    try {
        const queued = transient.pipeline.enqueueProposal({ sourceType: 'user_request', payload: { goal: 'b' } });
        const result = await transient.pipeline.processNext();
        assert.equal(result.status, 'failed');
        const item = transient.queue.get(queued.item.id);
        assert.equal(item.status, 'pending');
        assert.equal(item.attempts, 1);
    } finally {
        rmSync(transient.dir, { recursive: true, force: true });
    }
});

test('熔断/限流/生成限速：任务释放回队列延迟重试，不创建 PR', async () => {
    const generator = fakeGenerator({ title: 'fix', files: [{ path: 'src/a.js', status: 'modified' }] });
    const circuitGithub = {
        createPullRequest: async () => {
            const error = new Error('circuit open');
            error.code = 'CIRCUIT_OPEN';
            error.retryAfterMs = 3000;
            throw error;
        }
    };
    const fx = fixture({ generator, github: circuitGithub });
    try {
        const queued = fx.pipeline.enqueueProposal({ sourceType: 'user_request', payload: { goal: 'c' } });
        const result = await fx.pipeline.processNext();
        assert.equal(result.status, 'deferred');
        assert.equal(result.reason, 'CIRCUIT_OPEN');
        const item = fx.queue.get(queued.item.id);
        assert.equal(item.status, 'pending');
        assert.equal(item.attempts, 0);
        assert.equal(fx.metrics.snapshot().counters.tasks_failed_total, 0);
        assert.equal(fx.metrics.snapshot().counters.pr_created_total, 0);
        assert.equal(fx.sentAlerts.length, 0);
    } finally {
        rmSync(fx.dir, { recursive: true, force: true });
    }

    // 本地生成限流
    const limitedGenerator = fakeGenerator({ title: 'fix', files: [{ path: 'src/a.js', status: 'modified' }] });
    const limited = fixture({ generator: limitedGenerator });
    limited.pipeline = createProposalPipeline({
        queue: limited.queue,
        generator: limitedGenerator,
        github: {
            createPullRequest: async () => {
                throw new Error('不应创建 PR');
            }
        },
        audit: limited.audit,
        metrics: limited.metrics,
        alerts: limited.alerts,
        rateLimiter: { consume: () => ({ allowed: false, retryAfterMs: 1234 }) },
        deferMs: 5000,
        now: limited.now
    });
    try {
        const queued = limited.pipeline.enqueueProposal({ sourceType: 'user_request', payload: { goal: 'd' } });
        const result = await limited.pipeline.processNext();
        assert.equal(result.status, 'deferred');
        assert.equal(result.reason, 'RATE_LIMITED');
        assert.equal(limitedGenerator.calls.length, 0);
        assert.equal(limited.queue.get(queued.item.id).attempts, 0);
    } finally {
        rmSync(limited.dir, { recursive: true, force: true });
    }
});

test('生成失败/非法提案：计入失败与巡检告警，队列失败或按可重试回 pending', async () => {
    const failing = {
        calls: 0,
        generate: async () => {
            failing.calls += 1;
            const error = new Error('model timeout');
            error.code = 'GENERATION_TIMEOUT';
            throw error;
        }
    };
    const fx = fixture({
        generator: failing,
        thresholds: { prFailed: 3, webhookErrors: 5, scanErrors: 1 }
    });
    try {
        fx.pipeline.enqueueProposal({ sourceType: 'user_request', payload: { goal: 'fail' } });
        const result = await fx.pipeline.processNext();
        assert.equal(result.status, 'failed');
        assert.equal(result.stage, 'generate');
        assert.equal(fx.queue.list()[0].status, 'failed');
        assert.equal(fx.metrics.snapshot().counters.tasks_failed_total, 1);
        assert.equal(fx.sentAlerts.at(-1).type, 'scan_error_storm');

        const invalid = fixture({
            generator: fakeGenerator({ title: '', files: [] })
        });
        try {
            invalid.pipeline.enqueueProposal({ sourceType: 'user_request', payload: { goal: 'bad' } });
            const invalidResult = await invalid.pipeline.processNext();
            assert.equal(invalidResult.status, 'failed');
            assert.equal(invalidResult.error.code, 'INVALID_PROPOSAL');
            assert.equal(invalid.githubCalls.length, 0);
        } finally {
            rmSync(invalid.dir, { recursive: true, force: true });
        }
    } finally {
        rmSync(fx.dir, { recursive: true, force: true });
    }
});

test('评审/CI 事件闭环：changes_requested 计数+审计+跟进任务；CI 失败计数', () => {
    const generator = fakeGenerator({ title: 'fix', files: [{ path: 'src/a.js', status: 'modified' }] });
    const fx = fixture({ generator });
    try {
        const reviewPayload = {
            review: { id: 101, state: 'changes_requested', body: '请补充测试' },
            pull_request: { number: 9, head: { ref: 'auto/ai-fix-1' } },
            sender: { login: 'alice' }
        };
        const changes = fx.pipeline.handleReviewEvent({
            event: 'pull_request_review',
            action: 'submitted',
            payload: reviewPayload,
            traceId: 'trace-r-1'
        });
        assert.equal(changes.handled, true);
        assert.equal(changes.kind, 'changes_requested');
        assert.equal(changes.followUp.queued, true);
        assert.equal(changes.followUp.item.sourceType, 'review');
        assert.equal(changes.followUp.item.priority, 50);
        assert.equal(fx.metrics.snapshot().counters.pr_review_request_changes_total, 1);
        assert.equal(fx.audit.list().at(-1).action, 'review.changes_requested');
        assert.equal(fx.audit.list().at(-1).actor, 'alice');

        const duplicate = fx.pipeline.handleReviewEvent({
            event: 'pull_request_review',
            payload: reviewPayload,
            traceId: 'trace-r-2'
        });
        assert.equal(duplicate.followUp.duplicate, true);
        assert.equal(fx.queue.stats().pending, 1);

        const approved = fx.pipeline.handleReviewEvent({
            event: 'pull_request_review',
            payload: { ...reviewPayload, review: { id: 102, state: 'approved' } }
        });
        assert.equal(approved.kind, 'approved');
        assert.equal(fx.audit.list().at(-1).action, 'review.approved');

        const merged = fx.pipeline.handleReviewEvent({
            event: 'pull_request',
            action: 'closed',
            payload: {
                pull_request: { number: 9, merged: true },
                sender: { login: 'bob' }
            }
        });
        assert.equal(merged.kind, 'merged');
        assert.equal(fx.audit.list().at(-1).action, 'pr.merged');
        assert.equal(fx.audit.list().at(-1).actor, 'bob');

        const ci = fx.pipeline.handleReviewEvent({
            event: 'workflow_run',
            action: 'completed',
            payload: {
                workflow_run: { id: 55, name: 'CI', conclusion: 'failure', head_branch: 'auto/ai-fix-1' },
                sender: { login: 'github-actions' }
            },
            traceId: 'trace-ci-1'
        });
        assert.equal(ci.kind, 'ci_failed');
        assert.equal(fx.metrics.snapshot().counters.ci_failed_total, 1);
        assert.equal(fx.audit.list().at(-1).action, 'ci.failed');

        assert.deepEqual(fx.pipeline.handleReviewEvent({ event: 'push', payload: {} }), { handled: false });
    } finally {
        rmSync(fx.dir, { recursive: true, force: true });
    }
});

import { createHash, randomUUID } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, renameSync, rmSync, writeFileSync } from 'node:fs';
import path from 'node:path';

export class QueueError extends Error {
    constructor(code, message, { item = null } = {}) {
        super(message);
        this.name = 'QueueError';
        this.code = code;
        this.item = item;
    }
}

function canonicalize(value) {
    if (Array.isArray(value)) return value.map(canonicalize);
    if (value && typeof value === 'object') {
        const sorted = {};
        for (const key of Object.keys(value).sort()) sorted[key] = canonicalize(value[key]);
        return sorted;
    }
    if (typeof value === 'string') return value.trim().replace(/\s+/g, ' ');
    return value;
}

/** 计算需求/告警指纹：类型 + 作用域 + 规范化 payload 的 sha256。 */
export function computeFingerprint(scope, payload) {
    const canonical = JSON.stringify(canonicalize({ scope, payload: payload ?? null }));
    return createHash('sha256').update(canonical).digest('hex');
}

export const PRIORITY = Object.freeze({ agent_auto: 10, review: 50, user_request: 100 });

/**
 * 持久化任务队列：
 * - 优先级：user_request(100) > review(50) > agent_auto(10)，同优先级按 seq FIFO；
 * - 背压：pending 数达到 maxPending 抛 QUEUE_FULL；
 * - 指纹去重：active（pending/running）直接复用；最近完成/失败在去重窗口内也复用；
 * - 重启恢复：加载时把遗留的 running 重置为 pending，避免任务卡死；
 * - 每次变更原子写 queue.json（临时文件 + rename）。
 */
export function createTaskQueue({
    filePath,
    maxPending = 100,
    dedupeWindowMs = 24 * 60 * 60 * 1000,
    maxAttempts = 3,
    now = () => Date.now(),
    logger = null
} = {}) {
    if (!filePath) throw new Error('createTaskQueue 需要 filePath');
    let state;

    function defaultState() {
        return { version: 1, seq: 0, items: [], fingerprints: {} };
    }

    function load() {
        if (!existsSync(filePath)) return defaultState();
        let parsed;
        try {
            parsed = JSON.parse(readFileSync(filePath, 'utf8'));
        } catch (error) {
            throw new QueueError('QUEUE_CORRUPT', `队列文件不是合法 JSON：${error.message}`);
        }
        if (!parsed || parsed.version !== 1 || !Array.isArray(parsed.items) || typeof parsed.seq !== 'number') {
            throw new QueueError('QUEUE_CORRUPT', '队列文件结构非法');
        }
        parsed.fingerprints = parsed.fingerprints || {};
        let recovered = 0;
        for (const item of parsed.items) {
            if (item.status === 'running') {
                item.status = 'pending';
                delete item.startedAt;
                recovered += 1;
            }
            item.notBefore = item.notBefore || 0;
            item.attempts = item.attempts || 0;
        }
        if (recovered > 0 && logger?.warn) {
            logger.warn('queue.recovered', { recovered });
        }
        return parsed;
    }

    function persist() {
        mkdirSync(path.dirname(filePath), { recursive: true });
        const tmp = `${filePath}.tmp-${process.pid}-${randomUUID()}`;
        try {
            writeFileSync(tmp, `${JSON.stringify(state, null, 2)}\n`, 'utf8');
            renameSync(tmp, filePath);
        } catch (error) {
            rmSync(tmp, { force: true });
            throw error;
        }
    }

    state = load();
    persist();

    function pendingCount() {
        return state.items.filter((item) => item.status === 'pending' || item.status === 'running').length;
    }

    function enqueue({
        type = 'proposal',
        sourceType = 'user_request',
        payload = {},
        traceId = '-',
        fingerprint = null,
        priority = null,
        maxAttempts: itemMaxAttempts = maxAttempts
    } = {}) {
        const nowMs = now();
        const fp = fingerprint || computeFingerprint(`${type}:${sourceType}`, payload);
        const existingByFp = state.fingerprints[fp];
        if (existingByFp) {
            const existing = state.items.find((item) => item.id === existingByFp.itemId) || null;
            const isActive = existing && (existing.status === 'pending' || existing.status === 'running');
            if (isActive) {
                return { item: existing, duplicate: true, reason: 'DUPLICATE_ACTIVE' };
            }
            if (nowMs - existingByFp.at < dedupeWindowMs) {
                return { item: existing, duplicate: true, reason: 'DUPLICATE_RECENT' };
            }
        }
        if (pendingCount() >= maxPending) {
            throw new QueueError('QUEUE_FULL', `队列已满（pending ${pendingCount()}/${maxPending}），稍后再试`);
        }
        state.seq += 1;
        const item = {
            id: `q-${state.seq}`,
            seq: state.seq,
            type,
            sourceType,
            priority:
                Number.isFinite(priority)
                    ? priority
                    : (PRIORITY[sourceType] ?? PRIORITY.user_request),
            status: 'pending',
            attempts: 0,
            maxAttempts: Number.isInteger(itemMaxAttempts) && itemMaxAttempts > 0 ? itemMaxAttempts : maxAttempts,
            notBefore: 0,
            fingerprint: fp,
            payload,
            traceId,
            createdAt: nowMs,
            updatedAt: nowMs
        };
        state.items.push(item);
        state.fingerprints[fp] = { itemId: item.id, status: item.status, at: nowMs };
        persist();
        logger?.info?.('queue.enqueued', {
            traceId,
            itemId: item.id,
            sourceType,
            priority: item.priority
        });
        return { item, duplicate: false, reason: null };
    }

    function duePending() {
        const nowMs = now();
        return state.items
            .filter((item) => item.status === 'pending' && (item.notBefore || 0) <= nowMs)
            .sort((a, b) => b.priority - a.priority || a.seq - b.seq);
    }

    function claim() {
        const item = duePending()[0];
        if (!item) return null;
        item.status = 'running';
        item.attempts += 1;
        item.startedAt = now();
        item.updatedAt = now();
        persist();
        return { ...item };
    }

    function updateFingerprint(item, status) {
        if (!item?.fingerprint) return;
        state.fingerprints[item.fingerprint] = { itemId: item.id, status, at: now() };
    }

    function complete(id, result = null) {
        const item = state.items.find((entry) => entry.id === id);
        if (!item) throw new QueueError('ITEM_NOT_FOUND', `队列项不存在：${id}`);
        if (item.status !== 'running') {
            throw new QueueError('INVALID_STATE', `只能完成 running 任务（当前 ${item.status}）`, { item });
        }
        item.status = 'done';
        item.result = result;
        item.completedAt = now();
        item.updatedAt = now();
        delete item.notBefore;
        updateFingerprint(item, 'done');
        persist();
        logger?.info?.('queue.done', { itemId: item.id, traceId: item.traceId });
        return { ...item };
    }

    function fail(id, error = { code: 'FAILED', message: '任务失败' }, { retryable = false } = {}) {
        const item = state.items.find((entry) => entry.id === id);
        if (!item) throw new QueueError('ITEM_NOT_FOUND', `队列项不存在：${id}`);
        if (item.status !== 'running') {
            throw new QueueError('INVALID_STATE', `只能失败 running 任务（当前 ${item.status}）`, { item });
        }
        const canRetry = retryable && item.attempts < item.maxAttempts;
        item.status = canRetry ? 'pending' : 'failed';
        item.error = error;
        item.updatedAt = now();
        if (canRetry) {
            item.notBefore = now();
            delete item.startedAt;
            updateFingerprint(item, 'pending');
        } else {
            item.failedAt = now();
            updateFingerprint(item, 'failed');
        }
        persist();
        logger?.warn?.('queue.failed', {
            itemId: item.id,
            traceId: item.traceId,
            code: error.code || 'FAILED',
            retryable: canRetry,
            attempts: item.attempts
        });
        return { ...item };
    }

    /** 把 running 任务放回 pending（熔断/限流时暂停而非失败），可延迟再次领取。 */
    function release(id, { delayMs = 0 } = {}) {
        const item = state.items.find((entry) => entry.id === id);
        if (!item) throw new QueueError('ITEM_NOT_FOUND', `队列项不存在：${id}`);
        if (item.status !== 'running') {
            throw new QueueError('INVALID_STATE', `只能释放 running 任务（当前 ${item.status}）`, { item });
        }
        item.status = 'pending';
        item.attempts = Math.max(0, item.attempts - 1);
        item.notBefore = now() + Math.max(0, delayMs);
        item.updatedAt = now();
        delete item.startedAt;
        updateFingerprint(item, 'pending');
        persist();
        return { ...item };
    }

    function list({ status = null, limit = 100 } = {}) {
        return state.items
            .filter((item) => !status || item.status === status)
            .slice(-limit)
            .map((item) => ({ ...item }));
    }

    function get(id) {
        const item = state.items.find((entry) => entry.id === id);
        return item ? { ...item } : null;
    }

    function stats() {
        const counts = { pending: 0, running: 0, done: 0, failed: 0 };
        for (const item of state.items) {
            if (Object.prototype.hasOwnProperty.call(counts, item.status)) counts[item.status] += 1;
        }
        return { total: state.items.length, ...counts, pendingIncludingRunning: pendingCount() };
    }

    return { enqueue, claim, complete, fail, release, list, get, stats, filePath };
}

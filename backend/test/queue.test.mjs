import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { createTaskQueue, QueueError } from '../src/queue.mjs';

function tempQueuePath() {
    const dir = mkdtempSync(path.join(os.tmpdir(), 'auralink-queue-test-'));
    return { dir, filePath: path.join(dir, 'queue.json') };
}

test('优先级：user_request > review > agent_auto，同优先级按 seq FIFO', () => {
    const { dir, filePath } = tempQueuePath();
    try {
        const queue = createTaskQueue({ filePath, now: () => 1000 });
        const auto1 = queue.enqueue({ sourceType: 'agent_auto', payload: { goal: 'scan-1' } });
        const user1 = queue.enqueue({ sourceType: 'user_request', payload: { goal: 'do-1' } });
        const review = queue.enqueue({ sourceType: 'review', payload: { pr: 7 } });
        const auto2 = queue.enqueue({ sourceType: 'agent_auto', payload: { goal: 'scan-2' } });
        const user2 = queue.enqueue({ sourceType: 'user_request', payload: { goal: 'do-2' } });

        assert.equal(auto1.item.priority, 10);
        assert.equal(review.item.priority, 50);
        assert.equal(user1.item.priority, 100);

        assert.equal(queue.claim().id, user1.item.id);
        assert.equal(queue.claim().id, user2.item.id);
        assert.equal(queue.claim().id, review.item.id);
        assert.equal(queue.claim().id, auto1.item.id);
        assert.equal(queue.claim().id, auto2.item.id);
        assert.equal(queue.claim(), null);
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

test('持久化与重启恢复：running 任务重置为 pending，不丢已完成/失败记录', () => {
    const { dir, filePath } = tempQueuePath();
    try {
        let now = 1000;
        const first = createTaskQueue({ filePath, now: () => now });
        const a = first.enqueue({ sourceType: 'user_request', payload: { goal: 'a' } });
        const b = first.enqueue({ sourceType: 'user_request', payload: { goal: 'b' } });
        first.enqueue({ sourceType: 'user_request', payload: { goal: 'c' } });
        const claimedA = first.claim();
        assert.equal(claimedA.id, a.item.id);
        first.complete(claimedA.id, { ok: true });
        const claimedB = first.claim();
        assert.equal(claimedB.id, b.item.id);

        now = 2000;
        const second = createTaskQueue({ filePath, now: () => now });
        const stats = second.stats();
        assert.equal(stats.done, 1);
        assert.equal(stats.pending, 2);
        assert.equal(stats.running, 0);
        const recovered = second.get(b.item.id);
        assert.equal(recovered.status, 'pending');
        assert.equal(recovered.attempts, 1);
        const next = second.claim();
        assert.equal(next.id, b.item.id);
        assert.equal(next.attempts, 2);
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

test('背压：pending 达上限抛 QUEUE_FULL，完成/失败释放名额', () => {
    const { dir, filePath } = tempQueuePath();
    try {
        const queue = createTaskQueue({ filePath, maxPending: 2, now: () => 1000 });
        const first = queue.enqueue({ payload: { goal: '1' } });
        queue.enqueue({ payload: { goal: '2' } });
        assert.throws(
            () => queue.enqueue({ payload: { goal: '3' } }),
            (error) => error instanceof QueueError && error.code === 'QUEUE_FULL'
        );
        const claimed = queue.claim();
        assert.equal(claimed.id, first.item.id);
        // running 仍占用名额
        assert.throws(() => queue.enqueue({ payload: { goal: '4' } }), (error) => error.code === 'QUEUE_FULL');
        queue.complete(claimed.id, { ok: true });
        const accepted = queue.enqueue({ payload: { goal: '5' } });
        assert.equal(accepted.duplicate, false);
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

test('指纹去重：active 复用、完成后窗口内复用、过期后可重新入队', () => {
    const { dir, filePath } = tempQueuePath();
    try {
        let now = 1000;
        const queue = createTaskQueue({ filePath, dedupeWindowMs: 5000, now: () => now });
        const first = queue.enqueue({ sourceType: 'user_request', payload: { goal: '改登录 bug' } });
        const activeDup = queue.enqueue({ sourceType: 'user_request', payload: { goal: '  改登录   bug ' } });
        assert.equal(first.duplicate, false);
        assert.equal(activeDup.duplicate, true);
        assert.equal(activeDup.reason, 'DUPLICATE_ACTIVE');
        assert.equal(activeDup.item.id, first.item.id);

        queue.claim();
        queue.complete(first.item.id, { ok: true });
        now = 2000;
        const recentDup = queue.enqueue({ sourceType: 'user_request', payload: { goal: '改登录 bug' } });
        assert.equal(recentDup.duplicate, true);
        assert.equal(recentDup.reason, 'DUPLICATE_RECENT');

        const different = queue.enqueue({ sourceType: 'user_request', payload: { goal: '改注册 bug' } });
        assert.equal(different.duplicate, false);

        now = 1000 + 5000 + 1;
        const expired = queue.enqueue({ sourceType: 'user_request', payload: { goal: '改登录 bug' } });
        assert.equal(expired.duplicate, false);
        assert.notEqual(expired.item.id, first.item.id);
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

test('失败重试：retryable 且未达 maxAttempts 回 pending，耗尽或不可重试则 failed', () => {
    const { dir, filePath } = tempQueuePath();
    try {
        const queue = createTaskQueue({ filePath, now: () => 1000 });
        const item = queue.enqueue({ payload: { goal: 'x' }, maxAttempts: 2 }).item;
        let claimed = queue.claim();
        let result = queue.fail(claimed.id, { code: 'UPSTREAM_UNAVAILABLE' }, { retryable: true });
        assert.equal(result.status, 'pending');
        claimed = queue.claim();
        assert.equal(claimed.attempts, 2);
        result = queue.fail(claimed.id, { code: 'UPSTREAM_UNAVAILABLE' }, { retryable: true });
        assert.equal(result.status, 'failed');
        assert.equal(result.error.code, 'UPSTREAM_UNAVAILABLE');
        assert.equal(queue.stats().failed, 1);

        const other = queue.enqueue({ payload: { goal: 'y' } }).item;
        const c2 = queue.claim();
        assert.equal(c2.id, other.id);
        const failed = queue.fail(c2.id, { code: 'RULES_DENIED' }, { retryable: false });
        assert.equal(failed.status, 'failed');
        assert.equal(queue.get(item.id).status, 'failed');
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

test('release：放回 pending 且按延迟时间不可领取', () => {
    const { dir, filePath } = tempQueuePath();
    try {
        let now = 1000;
        const queue = createTaskQueue({ filePath, now: () => now });
        const item = queue.enqueue({ payload: { goal: 'defer' } }).item;
        const claimed = queue.claim();
        assert.equal(claimed.attempts, 1);
        const released = queue.release(claimed.id, { delayMs: 1000 });
        assert.equal(released.status, 'pending');
        assert.equal(released.attempts, 0);
        assert.equal(released.notBefore, 2000);
        assert.equal(queue.claim(), null);
        now = 2000;
        const again = queue.claim();
        assert.equal(again.id, item.id);
        assert.equal(again.attempts, 1);
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

import test from 'node:test';
import assert from 'node:assert/strict';
import { createRateLimiter } from '../src/ratelimit.mjs';

test('滑动窗口限流：超限拒绝并给出 retryAfterMs，窗口滑过后恢复', () => {
    let now = 1000;
    const limiter = createRateLimiter({ limit: 2, windowMs: 1000, now: () => now });
    assert.deepEqual(limiter.consume('github'), { allowed: true, remaining: 1, retryAfterMs: 0 });
    now = 1500;
    assert.deepEqual(limiter.consume('github'), { allowed: true, remaining: 0, retryAfterMs: 0 });
    const denied = limiter.consume('github');
    assert.equal(denied.allowed, false);
    assert.equal(denied.remaining, 0);
    assert.equal(denied.retryAfterMs, 500);
    // 其他 key 不受影响
    assert.equal(limiter.consume('other').allowed, true);
    now = 2001;
    assert.equal(limiter.consume('github').allowed, true);
});

test('批量消耗与 reset 生效', () => {
    const now = 1000;
    const limiter = createRateLimiter({ limit: 3, windowMs: 1000, now: () => now });
    assert.equal(limiter.consume('k', 2).allowed, true);
    assert.equal(limiter.consume('k', 2).allowed, false);
    assert.equal(limiter.consume('k', 1).allowed, true);
    assert.equal(limiter.snapshot('k').used, 3);
    limiter.reset('k');
    assert.equal(limiter.consume('k').allowed, true);
    assert.throws(() => limiter.consume('k', 0), RangeError);
});

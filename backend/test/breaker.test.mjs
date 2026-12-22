import test from 'node:test';
import assert from 'node:assert/strict';
import { CircuitOpenError, createCircuitBreaker } from '../src/breaker.mjs';

test('连续失败达到阈值后打开，冷却期内直接拒绝且不执行请求', async () => {
    let now = 1000;
    const changes = [];
    const breaker = createCircuitBreaker({
        failureThreshold: 3,
        cooldownMs: 10_000,
        now: () => now,
        onStateChange: (detail) => changes.push(detail)
    });
    const boom = async () => {
        throw new Error('github down');
    };
    await assert.rejects(() => breaker.execute(boom));
    await assert.rejects(() => breaker.execute(boom));
    assert.equal(breaker.getState(), 'closed');
    await assert.rejects(() => breaker.execute(boom));
    assert.equal(breaker.getState(), 'open');
    assert.equal(changes.at(-1).state, 'open');

    let called = 0;
    await assert.rejects(
        () =>
            breaker.execute(async () => {
                called += 1;
                return 'ok';
            }),
        (error) => error instanceof CircuitOpenError && error.code === 'CIRCUIT_OPEN'
    );
    assert.equal(called, 0);
    assert.equal(breaker.snapshot().remainingMs, 10_000);
});

test('冷却后半开：探测成功关闭，探测失败重新打开', async () => {
    let now = 1000;
    const breaker = createCircuitBreaker({ failureThreshold: 1, cooldownMs: 5000, now: () => now });
    await assert.rejects(() => breaker.execute(async () => { throw new Error('x'); }));
    assert.equal(breaker.getState(), 'open');
    now += 4999;
    assert.equal(breaker.snapshot().state, 'open');
    now += 1;
    await assert.rejects(() => breaker.execute(async () => { throw new Error('probe fail'); }));
    assert.equal(breaker.getState(), 'open');
    assert.equal(breaker.snapshot().remainingMs, 5000);
    now += 5000;
    const value = await breaker.execute(async () => 'recovered');
    assert.equal(value, 'recovered');
    assert.equal(breaker.getState(), 'closed');
    assert.equal(breaker.snapshot().failures, 0);
});

test('半开探测进行中拒绝并发请求', async () => {
    let now = 1000;
    const breaker = createCircuitBreaker({ failureThreshold: 1, cooldownMs: 1000, now: () => now });
    await assert.rejects(() => breaker.execute(async () => { throw new Error('open'); }));
    now += 1000;
    let release;
    const probing = breaker.execute(
        () =>
            new Promise((resolve) => {
                release = () => resolve('probe-ok');
            })
    );
    await assert.rejects(
        () => breaker.execute(async () => 'second'),
        (error) => error.code === 'CIRCUIT_OPEN'
    );
    release();
    assert.equal(await probing, 'probe-ok');
    assert.equal(breaker.getState(), 'closed');
});

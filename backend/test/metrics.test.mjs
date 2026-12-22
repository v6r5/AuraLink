import test from 'node:test';
import assert from 'node:assert/strict';
import { COUNTER_NAMES, createMetrics } from '../src/metrics.mjs';

test('指标初始值齐全且为 0，uptime_seconds 来自时钟差', () => {
    const metrics = createMetrics({ startedAt: 1000, now: () => 6000 });
    const snapshot = metrics.snapshot();
    for (const name of COUNTER_NAMES) {
        assert.equal(snapshot.counters[name], 0, `${name} 初值应为 0`);
    }
    assert.deepEqual(Object.keys(snapshot.counters).sort(), [...COUNTER_NAMES].sort());
    assert.equal(snapshot.gauges.uptime_seconds, 5);
});

test('inc / setGauge 更新快照，未知计数器与非法值被拒绝', () => {
    const metrics = createMetrics({ startedAt: 1000, now: () => 1000 });
    assert.equal(metrics.inc('tasks_total', 2), 2);
    assert.equal(metrics.inc('tasks_total'), 3);
    assert.equal(metrics.inc('tasks_success_total'), 1);
    assert.equal(metrics.inc('pr_created_total', 4), 4);
    metrics.setGauge('queue_depth', 7);
    const snapshot = metrics.snapshot();
    assert.equal(snapshot.counters.tasks_total, 3);
    assert.equal(snapshot.counters.tasks_success_total, 1);
    assert.equal(snapshot.counters.pr_created_total, 4);
    assert.equal(snapshot.gauges.queue_depth, 7);
    assert.equal(snapshot.gauges.uptime_seconds, 0);

    assert.throws(() => metrics.inc('no_such_counter'), RangeError);
    assert.throws(() => metrics.inc('tasks_total', -1), RangeError);
    assert.throws(() => metrics.setGauge('x', Number.NaN), RangeError);
    assert.throws(() => metrics.setGauge('', 1), RangeError);
});

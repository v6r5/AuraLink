import test from 'node:test';
import assert from 'node:assert/strict';
import { createAlertEngine } from '../src/alerts.mjs';

test('连续 PR 创建失败达到阈值触发告警，成功清零，冷却期内不重复', () => {
    let now = 1000;
    const sent = [];
    const alerts = createAlertEngine({
        thresholds: { prFailed: 3, webhookErrors: 2, scanErrors: 2 },
        cooldownMs: 5000,
        windowMs: 1000,
        now: () => now,
        sink: (alert) => sent.push(alert)
    });
    assert.equal(alerts.record('pr_create_failed', { traceId: 't1' }), null);
    assert.equal(alerts.record('pr_create_failed', { traceId: 't2' }), null);
    const first = alerts.record('pr_create_failed', { traceId: 't3' });
    assert.equal(first.type, 'pr_create_failed');
    assert.equal(first.detail.consecutive, 3);
    assert.equal(sent.length, 1);

    // 冷却期内不重复
    now = 2000;
    assert.equal(alerts.record('pr_create_failed', { traceId: 't4' }), null);
    assert.equal(sent.length, 1);

    alerts.record('pr_create_succeeded', {});
    assert.equal(alerts.snapshot().prFailedConsecutive, 0);

    // 冷却结束后再次达到阈值才再次告警
    now = 7000;
    assert.equal(alerts.record('pr_create_failed'), null);
    assert.equal(alerts.record('pr_create_failed'), null);
    const second = alerts.record('pr_create_failed');
    assert.equal(second.type, 'pr_create_failed');
    assert.equal(sent.length, 2);
});

test('Webhook 错误与巡检错误按滑动窗口计数，窗口外过期', () => {
    let now = 1000;
    const sent = [];
    const alerts = createAlertEngine({
        thresholds: { prFailed: 3, webhookErrors: 2, scanErrors: 2 },
        cooldownMs: 0,
        windowMs: 1000,
        now: () => now,
        sink: (alert) => sent.push(alert)
    });
    assert.equal(alerts.record('webhook_error', { reason: 'BAD' }), null);
    now = 1500;
    const webhook = alerts.record('webhook_error', { reason: 'BAD' });
    assert.equal(webhook.type, 'webhook_dropped');
    assert.equal(webhook.detail.count, 2);

    now = 3000; // 第一次已过期
    assert.equal(alerts.record('scan_error', { code: 'GEN' }), null);
    now = 4500; // 第一次 scan 已过期，计数为 1
    assert.equal(alerts.record('scan_error', { code: 'GEN' }), null);
    assert.equal(alerts.record('scan_error', { code: 'GEN' }).type, 'scan_error_storm');
});

test('GitHub token 到期提醒：将过期/已过期分别告警', () => {
    let now = 1_000_000_000;
    const sent = [];
    const alerts = createAlertEngine({
        tokenExpiryLeadMs: 24 * 60 * 60 * 1000,
        cooldownMs: 0,
        now: () => now,
        sink: (alert) => sent.push(alert)
    });
    assert.equal(alerts.record('github_token', { expiresAtMs: now + 7 * 24 * 60 * 60 * 1000 }), null);
    const expiring = alerts.record('github_token', { expiresAtMs: now + 2 * 60 * 60 * 1000 });
    assert.equal(expiring.type, 'github_token_expiring');
    assert.equal(expiring.detail.hoursLeft, 2);
    const expired = alerts.record('github_token', { expiresAtMs: now - 1000 });
    assert.equal(expired.type, 'github_token_expired');
    assert.equal(sent.length, 2);
    assert.equal(alerts.record('github_token', { expiresAtMs: 'bad' }), null);
});

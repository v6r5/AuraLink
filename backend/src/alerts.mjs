/**
 * 告警引擎（M2）：
 * - pr_create_failed：连续 PR 创建失败达到阈值（成功即清零）；
 * - webhook_dropped：滑动窗口内 Webhook 错误/拒绝次数达到阈值；
 * - github_token_expiring / github_token_expired：GitHub token 将过期或已过期；
 * - scan_error_storm：滑动窗口内巡检/生成错误达到阈值；
 * 同类告警在 cooldownMs 内不重复发送，通道由 sink 注入（App 通知/Webhook 均可后续接）。
 */
export function createAlertEngine({
    thresholds = { prFailed: 3, webhookErrors: 5, scanErrors: 5 },
    cooldownMs = 30 * 60 * 1000,
    windowMs = 10 * 60 * 1000,
    tokenExpiryLeadMs = 7 * 24 * 60 * 60 * 1000,
    now = () => Date.now(),
    sink = null,
    logger = null
} = {}) {
    const limits = {
        prFailed: thresholds.prFailed ?? 3,
        webhookErrors: thresholds.webhookErrors ?? 5,
        scanErrors: thresholds.scanErrors ?? 5
    };
    const lastSent = new Map();
    const stamps = { webhook: [], scan: [] };
    let prFailedConsecutive = 0;
    let seq = 0;

    function prune(list, nowMs) {
        const cutoff = nowMs - windowMs;
        for (let i = list.length - 1; i >= 0; i -= 1) {
            if (list[i] <= cutoff) list.splice(i, 1);
        }
        return list;
    }

    function emit(type, detail) {
        const nowMs = now();
        const last = lastSent.get(type);
        if (last !== undefined && nowMs - last < cooldownMs) return null;
        lastSent.set(type, nowMs);
        seq += 1;
        const alert = {
            id: `alert-${seq}`,
            type,
            at: new Date(nowMs).toISOString(),
            detail
        };
        if (logger && typeof logger.warn === 'function') {
            logger.warn('alert.raised', { alertType: type, ...detail });
        }
        if (typeof sink === 'function') {
            try {
                sink(alert);
            } catch {
                // 告警通道失败不应影响主流程。
            }
        }
        return alert;
    }

    function record(kind, detail = {}) {
        const nowMs = now();
        switch (kind) {
            case 'pr_create_failed':
                prFailedConsecutive += 1;
                if (prFailedConsecutive >= limits.prFailed) {
                    return emit('pr_create_failed', { consecutive: prFailedConsecutive, ...detail });
                }
                return null;
            case 'pr_create_succeeded':
                prFailedConsecutive = 0;
                return null;
            case 'webhook_error': {
                const list = prune(stamps.webhook, nowMs);
                list.push(nowMs);
                if (list.length >= limits.webhookErrors) {
                    return emit('webhook_dropped', { count: list.length, ...detail });
                }
                return null;
            }
            case 'scan_error': {
                const list = prune(stamps.scan, nowMs);
                list.push(nowMs);
                if (list.length >= limits.scanErrors) {
                    return emit('scan_error_storm', { count: list.length, ...detail });
                }
                return null;
            }
            case 'github_token': {
                const expiresAtMs = Number(detail.expiresAtMs);
                if (!Number.isFinite(expiresAtMs)) return null;
                const expiresAt = new Date(expiresAtMs).toISOString();
                if (expiresAtMs <= nowMs) {
                    return emit('github_token_expired', { expiresAt, ...detail });
                }
                if (expiresAtMs - nowMs <= tokenExpiryLeadMs) {
                    return emit('github_token_expiring', {
                        expiresAt,
                        hoursLeft: Math.round(((expiresAtMs - nowMs) / 3_600_000) * 10) / 10,
                        ...detail
                    });
                }
                return null;
            }
            default:
                return null;
        }
    }

    function snapshot() {
        return {
            prFailedConsecutive,
            webhookErrorsInWindow: stamps.webhook.length,
            scanErrorsInWindow: stamps.scan.length,
            lastSentAt: Object.fromEntries(
                [...lastSent.entries()].map(([type, at]) => [type, new Date(at).toISOString()])
            )
        };
    }

    function reset() {
        lastSent.clear();
        stamps.webhook = [];
        stamps.scan = [];
        prFailedConsecutive = 0;
    }

    return { record, snapshot, reset };
}

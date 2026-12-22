/**
 * 滑动窗口速率限制器（进程内）：
 * - limit / windowMs 对所有 key 共享同一配置；
 * - consume(key, cost) 返回 {allowed, remaining, retryAfterMs}；
 * - 用于 GitHub API 调用、提案生成（巡检）频率等。
 */
export function createRateLimiter({ limit = 60, windowMs = 60_000, now = () => Date.now() } = {}) {
    if (!Number.isInteger(limit) || limit < 1) throw new RangeError('limit 必须是正整数');
    if (!Number.isFinite(windowMs) || windowMs < 1) throw new RangeError('windowMs 必须是正数');
    const buckets = new Map();

    function active(key, nowMs) {
        const stamps = buckets.get(key) || [];
        const cutoff = nowMs - windowMs;
        const kept = stamps.filter((stamp) => stamp > cutoff);
        if (kept.length > 0) buckets.set(key, kept);
        else buckets.delete(key);
        return kept;
    }

    function consume(key = 'default', cost = 1) {
        if (!Number.isInteger(cost) || cost < 1) throw new RangeError('cost 必须是正整数');
        const nowMs = now();
        const stamps = active(key, nowMs);
        if (stamps.length + cost > limit) {
            const oldest = stamps.length > 0 ? stamps[0] : nowMs;
            return {
                allowed: false,
                remaining: Math.max(0, limit - stamps.length),
                retryAfterMs: Math.max(0, oldest + windowMs - nowMs)
            };
        }
        for (let i = 0; i < cost; i += 1) stamps.push(nowMs);
        buckets.set(key, stamps);
        return { allowed: true, remaining: limit - stamps.length, retryAfterMs: 0 };
    }

    function reset(key) {
        if (key === undefined) buckets.clear();
        else buckets.delete(key);
    }

    function snapshot(key) {
        const nowMs = now();
        return { key, used: active(key, nowMs).length, limit, windowMs };
    }

    return { consume, reset, snapshot };
}

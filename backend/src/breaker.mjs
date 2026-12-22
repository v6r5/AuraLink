export class CircuitOpenError extends Error {
    constructor(message, { retryAfterMs = 0 } = {}) {
        super(message);
        this.name = 'CircuitOpenError';
        this.code = 'CIRCUIT_OPEN';
        this.retryAfterMs = retryAfterMs;
    }
}

/**
 * 熔断器（closed → open → half-open）：
 * - 连续失败达到 failureThreshold 后打开，冷却 cooldownMs 内的调用立即抛 CIRCUIT_OPEN；
 * - 冷却结束放行一个半开探测，成功则关闭，失败则重新打开；
 * - 半开期间并发调用同样被拒绝，避免雪崩。
 */
export function createCircuitBreaker({
    failureThreshold = 3,
    cooldownMs = 30_000,
    now = () => Date.now(),
    onStateChange = null
} = {}) {
    if (!Number.isInteger(failureThreshold) || failureThreshold < 1) {
        throw new RangeError('failureThreshold 必须是正整数');
    }
    if (!Number.isFinite(cooldownMs) || cooldownMs < 0) {
        throw new RangeError('cooldownMs 必须是非负数');
    }
    let state = 'closed';
    let failures = 0;
    let openUntil = 0;
    let probeInFlight = false;

    function transition(next, detail = {}) {
        if (state === next) return;
        state = next;
        if (typeof onStateChange === 'function') {
            try {
                onStateChange({ state: next, at: now(), ...detail });
            } catch {
                // 状态回调异常不影响熔断逻辑。
            }
        }
    }

    function open(reason) {
        openUntil = now() + cooldownMs;
        probeInFlight = false;
        transition('open', { reason, failures });
    }

    async function execute(fn) {
        if (state === 'open') {
            if (now() < openUntil) {
                throw new CircuitOpenError('GitHub 熔断中，暂停自动操作', { retryAfterMs: openUntil - now() });
            }
            transition('half-open');
        }
        if (state === 'half-open') {
            if (probeInFlight) {
                throw new CircuitOpenError('GitHub 半开探测进行中，拒绝并发请求', {
                    retryAfterMs: Math.max(0, openUntil - now())
                });
            }
            probeInFlight = true;
        }
        try {
            const result = await fn();
            failures = 0;
            probeInFlight = false;
            transition('closed');
            return result;
        } catch (error) {
            failures += 1;
            if (state === 'half-open') {
                open(error?.message || String(error));
            } else if (failures >= failureThreshold) {
                open(error?.message || String(error));
            }
            throw error;
        }
    }

    function reset() {
        state = 'closed';
        failures = 0;
        openUntil = 0;
        probeInFlight = false;
    }

    function snapshot() {
        return {
            state,
            failures,
            openUntil,
            remainingMs: state === 'open' ? Math.max(0, openUntil - now()) : 0,
            probeInFlight
        };
    }

    return { execute, reset, snapshot, getState: () => state };
}

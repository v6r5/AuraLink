export const COUNTER_NAMES = Object.freeze([
    'tasks_total',
    'tasks_success_total',
    'tasks_failed_total',
    'pr_created_total',
    'pr_review_request_changes_total',
    'ci_failed_total',
    'memory_reads_total',
    'memory_writes_total'
]);

/**
 * 进程内指标注册表：计数器 + 仪表（含 uptime_seconds）。
 * 零依赖、无持久化；M0 先提供接口与初值，业务埋点由后续里程碑接入。
 */
export function createMetrics({ startedAt = Date.now(), now = () => Date.now() } = {}) {
    const counters = Object.fromEntries(COUNTER_NAMES.map((name) => [name, 0]));
    const gauges = new Map();

    function inc(name, delta = 1) {
        if (!Object.prototype.hasOwnProperty.call(counters, name)) {
            throw new RangeError(`未知计数器：${name}`);
        }
        if (!Number.isFinite(delta) || delta < 0) {
            throw new RangeError(`计数器增量必须是非负数：${delta}`);
        }
        counters[name] += delta;
        return counters[name];
    }

    function setGauge(name, value) {
        if (typeof name !== 'string' || !name) throw new RangeError('仪表名不能为空');
        if (!Number.isFinite(value)) throw new RangeError(`仪表值必须是数字：${value}`);
        gauges.set(name, value);
        return value;
    }

    function snapshot() {
        const uptimeSeconds = Math.max(0, Math.floor((now() - startedAt) / 1000));
        return {
            counters: { ...counters },
            gauges: {
                uptime_seconds: uptimeSeconds,
                ...Object.fromEntries(gauges)
            }
        };
    }

    return {
        inc,
        setGauge,
        snapshot,
        get counterNames() {
            return [...COUNTER_NAMES];
        }
    };
}

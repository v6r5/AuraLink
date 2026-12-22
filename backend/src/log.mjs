import { randomUUID } from 'node:crypto';
import { isSecretKey } from './config.mjs';

export const TRACE_HEADER = 'x-trace-id';
const TRACE_PATTERN = /^[A-Za-z0-9._-]{8,64}$/;
const LEVEL_WEIGHT = { debug: 10, info: 20, warn: 30, error: 40 };

const PRIVATE_KEY_BLOCK = /-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----/g;
const BEARER_TOKEN = /Bearer\s+[A-Za-z0-9._~+/-]+=*/gi;

export function isValidTraceId(value) {
    return typeof value === 'string' && TRACE_PATTERN.test(value.trim());
}

/** 合法 X-Trace-Id 沿用，非法或缺失则生成新的 UUID。 */
export function resolveTraceId(value) {
    if (typeof value === 'string') {
        const trimmed = value.trim();
        if (TRACE_PATTERN.test(trimmed)) return trimmed;
    }
    return randomUUID();
}

function redactString(text) {
    return text
        .replace(PRIVATE_KEY_BLOCK, '[REDACTED_PRIVATE_KEY]')
        .replace(BEARER_TOKEN, 'Bearer [REDACTED]');
}

/** 递归脱敏：敏感键值置为 [REDACTED]，字符串中的私钥块与 Bearer token 也替换。 */
export function sanitizeForLog(value, seen = new WeakSet()) {
    if (typeof value === 'string') return redactString(value);
    if (value === null || typeof value !== 'object') return value;
    if (value instanceof Error) {
        return { name: value.name, message: redactString(value.message) };
    }
    if (seen.has(value)) return '[Circular]';
    seen.add(value);
    if (Array.isArray(value)) {
        return value.map((item) => sanitizeForLog(item, seen));
    }
    const result = {};
    for (const [key, child] of Object.entries(value)) {
        result[key] = isSecretKey(key) ? '[REDACTED]' : sanitizeForLog(child, seen);
    }
    return result;
}

/**
 * JSON 行日志：每行包含 ts/level/event/traceId，其余字段经脱敏后平铺。
 * 日志级别低于配置级别时不输出（返回 null）。
 */
export function createLogger({
    level = 'info',
    stream = process.stdout,
    clock = () => new Date()
} = {}) {
    const threshold = LEVEL_WEIGHT[level] ?? LEVEL_WEIGHT.info;
    const effectiveLevel = Object.prototype.hasOwnProperty.call(LEVEL_WEIGHT, level) ? level : 'info';

    function write(lvl, event, fields = {}) {
        if ((LEVEL_WEIGHT[lvl] ?? 0) < threshold) return null;
        const safeFields = sanitizeForLog(fields || {});
        const traceId =
            typeof safeFields.traceId === 'string' && safeFields.traceId
                ? safeFields.traceId
                : '-';
        const rest = { ...safeFields };
        delete rest.ts;
        delete rest.level;
        delete rest.event;
        delete rest.traceId;
        const entry = {
            ts: clock().toISOString(),
            level: lvl,
            event: typeof event === 'string' ? event : String(event),
            traceId,
            ...rest
        };
        stream.write(`${JSON.stringify(entry)}\n`);
        return entry;
    }

    return {
        level: effectiveLevel,
        log: write,
        debug: (event, fields) => write('debug', event, fields),
        info: (event, fields) => write('info', event, fields),
        warn: (event, fields) => write('warn', event, fields),
        error: (event, fields) => write('error', event, fields)
    };
}

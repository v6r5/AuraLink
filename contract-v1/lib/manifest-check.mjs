/**
 * 契约清单闭合校验（v0.12）。
 *
 * 目的：把「清单即契约」变成可执行的检查，而不是靠人肉 review。借鉴
 * minimax-code 的 plugin-v1 校验思路（schema + 向量测试 + 明确错误码），
 * 但只针对本项目已有的 host-adapter 契约，不引入任何依赖。
 *
 * 检查分三层：
 *   1) 结构：顶层章节、版本格式、pathPrefix、envelope 必填字段；
 *   2) 闭合：端点 id/路由唯一、能力引用必须已声明、错误码必须已声明、
 *      写端点必须要求 Idempotency-Key 且 scope=write；
 *   3) 提示：声明了却没有任何端点引用的能力（孤儿能力）等。
 *
 * 返回 { ok, errors[], warnings[], stats }，不抛异常（CLI 与测试共用）。
 */

const METHODS = new Set(['GET', 'POST', 'PUT', 'PATCH', 'DELETE']);
const WRITE_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);
const TOP_REQUIRED = ['contract', 'version', 'status', 'pathPrefix', 'envelope', 'errorCodes', 'capabilities', 'endpoints'];
const ENVELOPE_REQUIRED = ['hostId', 'schemaVersion', 'generatedAt', 'availability', 'data'];
const ENVELOPE_AVAILABILITY = ['status', 'reasons', 'source', 'checkedAt'];

function isObject(value) {
    return Boolean(value) && typeof value === 'object' && !Array.isArray(value);
}

/** 递归收集能力键（含 subcapabilities）并检查命名。 */
function collectCapabilities(defs, out, errors, at) {
    if (!isObject(defs)) {
        errors.push({ code: 'CAPABILITIES_NOT_OBJECT', path: at, message: 'capabilities 必须是对象' });
        return;
    }
    for (const [key, def] of Object.entries(defs)) {
        const here = at + '.' + key;
        // 子能力沿用「命名空间.能力」的写法（如 workflow.dispatch），逐段校验；
        // 空段、首尾点、非法字符一律拦下。
        const keyOk = key.length > 0 && key.split('.').every((part) => /^[a-z0-9][a-z0-9-]*$/.test(part));
        if (!keyOk) {
            errors.push({ code: 'BAD_CAPABILITY_KEY', path: here, message: '能力键只允许小写字母/数字/连字符：' + key });
        }
        if (out.has(key)) {
            errors.push({ code: 'DUPLICATE_CAPABILITY', path: here, message: '能力键重复：' + key });
            continue;
        }
        out.add(key);
        if (!isObject(def)) {
            errors.push({ code: 'BAD_CAPABILITY_DEF', path: here, message: '能力定义必须是对象' });
            continue;
        }
        if (def.subcapabilities) collectCapabilities(def.subcapabilities, out, errors, here + '.subcapabilities');
    }
}

export function checkContract(spec) {
    const errors = [];
    const warnings = [];
    const err = (code, path, message) => errors.push({ code, path, message });
    const warn = (code, path, message) => warnings.push({ code, path, message });

    if (!isObject(spec)) {
        err('NOT_OBJECT', '$', '契约必须是 JSON 对象');
        return { ok: false, errors, warnings, stats: { endpoints: 0, capabilities: 0, errorCodes: 0 } };
    }

    // ---------- 1) 结构 ----------
    for (const key of TOP_REQUIRED) {
        if (!(key in spec)) err('MISSING_SECTION', key, '缺少顶层字段：' + key);
    }
    const version = String(spec.version || '');
    if (!/^\d+\.[0-9]+$/.test(version)) {
        err('BAD_VERSION', 'version', 'version 必须形如 major.minor：' + version);
    }
    const major = version.split('.')[0];
    if (typeof spec.pathPrefix !== 'string' || !spec.pathPrefix.startsWith('/') || spec.pathPrefix.endsWith('/')) {
        err('BAD_PATH_PREFIX', 'pathPrefix', 'pathPrefix 必须以 / 开头且不以 / 结尾（当前：' + spec.pathPrefix + '）');
    }

    const lock = spec.versionLock;
    if (!isObject(lock)) {
        err('MISSING_VERSION_LOCK', 'versionLock', '缺少 versionLock（版本锁定规则）');
    } else {
        if (String(lock.contractMajor) !== major) {
            err('VERSION_LOCK_MISMATCH', 'versionLock.contractMajor', 'contractMajor(' + lock.contractMajor + ') 与 version 主版本(' + major + ') 不一致');
        }
        if (typeof lock.adapterPluginVersionPattern !== 'string') {
            err('MISSING_ADAPTER_PATTERN', 'versionLock.adapterPluginVersionPattern', '缺少适配层版本正则');
        } else {
            try {
                new RegExp(lock.adapterPluginVersionPattern);
            } catch {
                err('BAD_ADAPTER_PATTERN', 'versionLock.adapterPluginVersionPattern', '适配层版本正则不合法');
            }
        }
    }

    const envelope = spec.envelope;
    if (isObject(envelope)) {
        const fields = Array.isArray(envelope.requiredFields) ? envelope.requiredFields : [];
        for (const f of ENVELOPE_REQUIRED) {
            if (!fields.includes(f)) err('ENVELOPE_FIELD', 'envelope.requiredFields', '信封必填字段缺失：' + f);
        }
        const availability = isObject(envelope.availability) ? envelope.availability : {};
        const availFields = Array.isArray(availability.requiredFields) ? availability.requiredFields : [];
        for (const f of ENVELOPE_AVAILABILITY) {
            if (!availFields.includes(f)) err('ENVELOPE_AVAILABILITY_FIELD', 'envelope.availability.requiredFields', 'availability 必填字段缺失：' + f);
        }
        if (typeof envelope.schemaVersionPattern !== 'string') {
            err('ENVELOPE_PATTERN', 'envelope.schemaVersionPattern', '缺少 schemaVersionPattern');
        } else {
            try {
                if (!new RegExp(envelope.schemaVersionPattern).test(version)) {
                    err('ENVELOPE_PATTERN_MISMATCH', 'envelope.schemaVersionPattern', 'schemaVersionPattern 不匹配 version：' + version);
                }
            } catch {
                err('ENVELOPE_PATTERN', 'envelope.schemaVersionPattern', 'schemaVersionPattern 不是合法正则');
            }
        }
    } else {
        err('MISSING_ENVELOPE', 'envelope', '缺少 envelope');
    }

    // ---------- 2) 能力与错误码 ----------
    const capabilityKeys = new Set();
    collectCapabilities(spec.capabilities, capabilityKeys, errors, 'capabilities');
    if (capabilityKeys.size === 0) err('NO_CAPABILITIES', 'capabilities', '能力表为空');

    const errorCodes = isObject(spec.errorCodes) ? new Set(Object.keys(spec.errorCodes)) : new Set();
    if (errorCodes.size === 0) err('NO_ERROR_CODES', 'errorCodes', '错误码表为空');
    const reasonCodes = new Set(Array.isArray(spec.capabilityReasonCodes) ? spec.capabilityReasonCodes : []);
    const detailReasons = isObject(spec.capabilityDetailReasons) ? new Set(Object.keys(spec.capabilityDetailReasons)) : new Set();

    // ---------- 3) 端点闭合 ----------
    const endpoints = Array.isArray(spec.endpoints) ? spec.endpoints : [];
    if (endpoints.length === 0) err('NO_ENDPOINTS', 'endpoints', '端点列表为空');

    const ids = new Set();
    const routes = new Map();
    const referencedCaps = new Set();

    endpoints.forEach((endpoint, index) => {
        const at = 'endpoints[' + index + ']' + (isObject(endpoint) && endpoint.id ? '(' + endpoint.id + ')' : '');
        if (!isObject(endpoint)) {
            err('BAD_ENDPOINT', at, '端点必须是对象');
            return;
        }
        if (typeof endpoint.id !== 'string' || !endpoint.id.trim()) {
            err('ENDPOINT_ID', at, '端点缺少 id');
        } else if (ids.has(endpoint.id)) {
            err('DUPLICATE_ENDPOINT_ID', at, '端点 id 重复：' + endpoint.id);
        } else {
            ids.add(endpoint.id);
        }
        if (!METHODS.has(endpoint.method)) {
            err('BAD_METHOD', at, 'method 非法：' + endpoint.method);
        }
        if (typeof endpoint.path !== 'string' || !endpoint.path.startsWith('/')) {
            err('BAD_PATH', at, 'path 必须以 / 开头：' + endpoint.path);
        } else {
            if (typeof spec.pathPrefix === 'string' && endpoint.path.startsWith(spec.pathPrefix)) {
                err('PATH_HAS_PREFIX', at, 'path 不应包含 pathPrefix（' + spec.pathPrefix + '）：' + endpoint.path);
            }
            const route = endpoint.method + ' ' + endpoint.path;
            if (routes.has(route)) {
                err('DUPLICATE_ROUTE', at, '方法+路径重复：' + route + '（与 ' + routes.get(route) + ' 冲突）');
            } else {
                routes.set(route, at);
            }
        }

        const isSystem = endpoint.system === true;
        const capability = endpoint.capability || null;
        if (isSystem && capability) {
            err('SYSTEM_HAS_CAPABILITY', at, 'system 端点不应绑定能力：' + capability);
        }
        if (!isSystem && !capability) {
            err('MISSING_CAPABILITY', at, '非 system 端点必须声明 capability');
        }
        if (capability) {
            if (!capabilityKeys.has(capability)) {
                err('UNKNOWN_CAPABILITY', at, '引用了未声明的能力：' + capability);
            } else {
                referencedCaps.add(capability);
            }
        }

        const writable = endpoint.writable === true;
        if (writable) {
            if (!WRITE_METHODS.has(endpoint.method)) {
                err('WRITABLE_READ_METHOD', at, '写端点不能是 ' + endpoint.method);
            }
            if (endpoint.idempotencyKeyRequired !== true) {
                err('WRITE_NO_IDEMPOTENCY', at, '写端点必须要求 Idempotency-Key');
            }
            if (endpoint.authScope !== 'write') {
                err('WRITE_SCOPE', at, '写端点 authScope 必须是 write（当前 ' + endpoint.authScope + '）');
            }
        } else if (endpoint.idempotencyKeyRequired === true) {
            err('IDEMPOTENCY_ON_READ', at, '只读端点不应要求 Idempotency-Key');
        }

        const failures = Array.isArray(endpoint.failureStates) ? endpoint.failureStates : [];
        failures.forEach((failure, i) => {
            const atFailure = at + '.failureStates[' + i + ']';
            if (!isObject(failure)) {
                err('BAD_FAILURE_STATE', atFailure, '失败态必须是对象');
                return;
            }
            if (!Number.isInteger(failure.http)) {
                err('BAD_HTTP', atFailure, 'http 必须是整数');
            }
            if (!failure.code) {
                err('MISSING_ERROR_CODE', atFailure, '失败态缺少 code');
            } else if (!errorCodes.has(failure.code)) {
                err('UNKNOWN_ERROR_CODE', atFailure, '使用了未声明的错误码：' + failure.code);
            }
            if (failure.reason) {
                if (!detailReasons.has(failure.reason) && !reasonCodes.has(failure.reason)) {
                    warn('UNKNOWN_REASON', atFailure, 'reason 未登记（capabilityDetailReasons / capabilityReasonCodes）：' + failure.reason);
                }
            }
        });
    });

    // 声明了却没有任何端点引用：多半是清单与实现对不上（只提示，不阻塞）。
    for (const key of capabilityKeys) {
        if (!referencedCaps.has(key)) {
            warn('ORPHAN_CAPABILITY', 'capabilities.' + key, '能力 ' + key + ' 没有任何端点引用');
        }
    }

    return {
        ok: errors.length === 0,
        errors,
        warnings,
        stats: { endpoints: endpoints.length, capabilities: capabilityKeys.size, errorCodes: errorCodes.size }
    };
}

/** 两处契约副本必须逐字段一致（先出现漂移就报错，避免 App 与适配层读到不同真源）。 */
export function diffContracts(left, right) {
    const errors = [];
    const a = JSON.stringify(left, Object.keys(left || {}).sort());
    const b = JSON.stringify(right, Object.keys(right || {}).sort());
    if (a !== b) {
        errors.push({ code: 'CONTRACT_COPY_DRIFT', path: 'contract-v1 ↔ adapters', message: '两份契约副本内容不一致' });
    }
    return errors;
}

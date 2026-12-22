const DANGEROUS_KEYS = new Set(['__proto__', 'prototype', 'constructor']);
const MAX_PATH_LENGTH = 400;
const MAX_FILES_PER_PAYLOAD = 3000;
const MAX_STRING_LENGTH = 100000;
const MAX_DEPTH = 12;

function isPlainObject(value) {
    return value !== null && typeof value === 'object' && !Array.isArray(value);
}

/** 查找原型污染类键名（__proto__ / prototype / constructor）或超深/超大字符串。 */
export function inspectPayload(value, at = '$', depth = 0, findings = []) {
    if (depth > MAX_DEPTH) {
        findings.push({ code: 'PAYLOAD_TOO_DEEP', path: at, message: 'payload 嵌套层级过深' });
        return findings;
    }
    if (typeof value === 'string') {
        if (value.length > MAX_STRING_LENGTH) {
            findings.push({ code: 'STRING_TOO_LONG', path: at, message: '字段字符串过长' });
        }
        if (value.includes('\u0000')) {
            findings.push({ code: 'INVALID_CHARACTER', path: at, message: '字段包含 NUL 字符' });
        }
        return findings;
    }
    if (Array.isArray(value)) {
        if (value.length > MAX_FILES_PER_PAYLOAD) {
            findings.push({ code: 'ARRAY_TOO_LONG', path: at, message: '数组元素过多' });
            return findings;
        }
        value.forEach((item, index) => inspectPayload(item, `${at}[${index}]`, depth + 1, findings));
        return findings;
    }
    if (isPlainObject(value)) {
        for (const key of Object.keys(value)) {
            if (DANGEROUS_KEYS.has(key)) {
                findings.push({ code: 'UNSAFE_KEY', path: `${at}.${key}`, message: `危险键名：${key}` });
                continue;
            }
            inspectPayload(value[key], `${at}.${key}`, depth + 1, findings);
        }
    }
    return findings;
}

/**
 * 仓库相对路径校验：拒绝绝对路径、盘符、反斜杠、`..`/`.` 段、控制字符与超长路径。
 * 返回 {ok:true} 或 {ok:false, reason, message}。
 */
export function validateRepoPath(input) {
    if (typeof input !== 'string' || !input.trim()) {
        return { ok: false, reason: 'INVALID_PATH', message: '路径必须是非空字符串' };
    }
    if (input.length > MAX_PATH_LENGTH) {
        return { ok: false, reason: 'PATH_TOO_LONG', message: '路径过长' };
    }
    if (/[\u0000-\u001f\u007f]/.test(input)) {
        return { ok: false, reason: 'INVALID_PATH', message: '路径包含控制字符' };
    }
    if (input.includes('\\')) {
        return { ok: false, reason: 'INVALID_PATH', message: '路径不能包含反斜杠' };
    }
    if (input.startsWith('/') || /^[A-Za-z]:/.test(input)) {
        return { ok: false, reason: 'INVALID_PATH', message: '只接受仓库相对路径' };
    }
    const segments = input.split('/');
    if (segments.some((segment) => segment === '' || segment === '.' || segment === '..')) {
        return { ok: false, reason: 'PATH_TRAVERSAL', message: '路径包含空段、. 或 ..' };
    }
    return { ok: true };
}

/** Git 分支/引用名校验（拒绝 ..、控制字符、空格、~^:?*[\\ 等）。 */
export function validateRefName(ref) {
    if (typeof ref !== 'string' || !ref || ref.length > 255) {
        return { ok: false, reason: 'INVALID_REF', message: '引用名非法' };
    }
    if (
        ref.includes('..') ||
        ref.startsWith('/') ||
        ref.endsWith('/') ||
        ref.includes('//') ||
        ref.endsWith('.lock') ||
        /[\u0000-\u0020\u007f~^:?*[\\]/.test(ref)
    ) {
        return { ok: false, reason: 'INVALID_REF', message: '引用名包含非法字符或结构' };
    }
    return { ok: true };
}

/** 校验变更文件列表（字符串或 {path|filename} 对象）。 */
export function validateChangedFiles(files) {
    const errors = [];
    if (!Array.isArray(files)) {
        errors.push({ code: 'INVALID_FILES', path: 'files', message: '文件列表必须是数组' });
        return errors;
    }
    if (files.length > MAX_FILES_PER_PAYLOAD) {
        errors.push({ code: 'TOO_MANY_FILES', path: 'files', message: '文件数量超过上限' });
        return errors;
    }
    files.forEach((item, index) => {
        const filePath = typeof item === 'string' ? item : item?.path ?? item?.filename;
        const result = validateRepoPath(filePath);
        if (!result.ok) {
            errors.push({
                code: result.reason,
                path: `files[${index}]`,
                message: `${result.message}：${String(item)}`
            });
        }
    });
    return errors;
}

/**
 * 校验 GitHub Webhook 事件与 payload：
 * - 事件名合法；payload 无原型污染键/超深/超大字符串；
 * - PR 标题/正文/分支引用/文件列表（若携带）合法。
 */
export function validateWebhookEvent(event, payload) {
    const errors = [];
    if (typeof event !== 'string' || !/^[a-z][a-z0-9_]{0,63}$/.test(event)) {
        errors.push({ code: 'INVALID_EVENT', path: 'event', message: 'X-GitHub-Event 缺失或非法' });
    }
    if (!isPlainObject(payload)) {
        errors.push({ code: 'INVALID_PAYLOAD', path: '$', message: 'payload 必须是 JSON 对象' });
        return { ok: false, errors };
    }
    errors.push(...inspectPayload(payload));

    const pr = isPlainObject(payload.pull_request) ? payload.pull_request : null;
    if (pr) {
        if (pr.title !== undefined && (typeof pr.title !== 'string' || pr.title.length > 512)) {
            errors.push({ code: 'INVALID_FIELD', path: 'pull_request.title', message: 'PR 标题过长或类型错误' });
        }
        if (pr.body !== undefined && pr.body !== null && (typeof pr.body !== 'string' || pr.body.length > 65000)) {
            errors.push({ code: 'INVALID_FIELD', path: 'pull_request.body', message: 'PR 正文过长或类型错误' });
        }
        for (const field of ['head', 'base']) {
            const ref = pr[field]?.ref;
            if (ref !== undefined) {
                const result = validateRefName(ref);
                if (!result.ok) {
                    errors.push({ code: result.reason, path: `pull_request.${field}.ref`, message: result.message });
                }
            }
        }
    }
    const files = payload.files ?? pr?.files ?? payload.pull_request?.files;
    if (files !== undefined) {
        errors.push(...validateChangedFiles(files).map((error) => ({ ...error, path: `$ ${error.path}` })));
    }
    if (payload.ref !== undefined && typeof payload.ref === 'string' && !payload.ref.startsWith('refs/')) {
        // push 事件的 ref 不强制，但拒绝明显非法内容（由 inspectPayload 已拦截控制字符）。
    }
    return { ok: errors.length === 0, errors };
}

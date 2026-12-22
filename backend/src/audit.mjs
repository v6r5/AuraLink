import { createHash } from 'node:crypto';
import { appendFileSync, existsSync, mkdirSync, readFileSync } from 'node:fs';
import path from 'node:path';

const GENESIS_HASH = '0'.repeat(64);

export class AuditError extends Error {
    constructor(code, message) {
        super(message);
        this.name = 'AuditError';
        this.code = code;
    }
}

function canonicalize(value) {
    if (Array.isArray(value)) return value.map(canonicalize);
    if (value && typeof value === 'object') {
        const sorted = {};
        for (const key of Object.keys(value).sort()) {
            sorted[key] = canonicalize(value[key]);
        }
        return sorted;
    }
    return value;
}

export function hashAuditEntry(entry) {
    const payload = canonicalize({
        seq: entry.seq,
        at: entry.at,
        actor: entry.actor,
        action: entry.action,
        object: entry.object,
        detail: entry.detail ?? null,
        prevHash: entry.prevHash
    });
    return createHash('sha256').update(JSON.stringify(payload)).digest('hex');
}

function readEntries(filePath) {
    if (!existsSync(filePath)) return { entries: [], errors: [] };
    const raw = readFileSync(filePath, 'utf8');
    const lines = raw.split('\n').filter((line) => line.trim());
    const entries = [];
    const errors = [];
    lines.forEach((line, index) => {
        try {
            entries.push(JSON.parse(line));
        } catch {
            errors.push({ line: index + 1, message: '不是合法 JSON' });
            entries.push(null);
        }
    });
    return { entries, errors };
}

/** 校验追加式审计链：序号连续、prevHash 链接、hash 重算一致。 */
export function verifyAuditLog(filePath) {
    const { entries, errors: parseErrors } = readEntries(filePath);
    const errors = [...parseErrors];
    let prevHash = GENESIS_HASH;
    entries.forEach((entry, index) => {
        if (!entry) return;
        const line = index + 1;
        if (entry.seq !== index + 1) {
            errors.push({ line, message: `序号不连续：期望 ${index + 1}，实际 ${entry.seq}` });
        }
        if (entry.prevHash !== prevHash) {
            errors.push({ line, message: 'prevHash 与上一条不匹配（链断裂）' });
        }
        const expected = hashAuditEntry(entry);
        if (entry.hash !== expected) {
            errors.push({ line, message: 'hash 与内容不匹配（内容被篡改）' });
        }
        prevHash = entry.hash;
    });
    return { ok: errors.length === 0, count: entries.filter(Boolean).length, errors };
}

/**
 * 追加式哈希链审计日志（JSONL）。
 * 每条记录包含 seq/at/actor/action/object/detail/prevHash/hash；
 * 首条 prevHash 为 64 个 0，篡改任一字段都会使 verify() 失败。
 */
export function createAuditLog({
    filePath,
    clock = () => new Date(),
    logger = null
} = {}) {
    if (!filePath) throw new Error('createAuditLog 需要 filePath');

    function append({ actor = 'system', action, object = '', detail = null } = {}) {
        if (typeof action !== 'string' || !action.trim()) {
            throw new AuditError('AUDIT_INVALID', 'action 必须是非空字符串');
        }
        if (typeof actor !== 'string' || !actor.trim()) {
            throw new AuditError('AUDIT_INVALID', 'actor 必须是非空字符串');
        }
        const check = verifyAuditLog(filePath);
        if (!check.ok) {
            throw new AuditError('AUDIT_CORRUPT', `审计链校验失败：${check.errors[0]?.message || '未知错误'}`);
        }
        const { entries } = readEntries(filePath);
        const last = entries.length > 0 ? entries[entries.length - 1] : null;
        const entry = {
            seq: entries.length + 1,
            at: clock().toISOString(),
            actor: actor.trim(),
            action: action.trim(),
            object: typeof object === 'string' ? object : String(object ?? ''),
            detail: detail ?? null,
            prevHash: last ? last.hash : GENESIS_HASH
        };
        entry.hash = hashAuditEntry(entry);
        mkdirSync(path.dirname(filePath), { recursive: true });
        appendFileSync(filePath, `${JSON.stringify(entry)}\n`, 'utf8');
        if (logger && typeof logger.info === 'function') {
            logger.info('audit.appended', {
                traceId: detail && typeof detail === 'object' ? detail.traceId : undefined,
                seq: entry.seq,
                action: entry.action,
                actor: entry.actor
            });
        }
        return entry;
    }

    function list(limit = 200) {
        const { entries } = readEntries(filePath);
        return entries.filter(Boolean).slice(-limit);
    }

    return {
        filePath,
        append,
        list,
        verify: () => verifyAuditLog(filePath)
    };
}

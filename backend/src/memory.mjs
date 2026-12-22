import { appendFileSync, existsSync, mkdirSync, readFileSync } from 'node:fs';
import path from 'node:path';

/**
 * agent-memory 的追加式 JSONL 存储（M2 最小读写 + 指标埋点）。
 * 快照/校验/恢复/回滚在 M3 扩展；读取时跳过损坏行并告警，不静默伪造。
 */
export function createMemoryStore({
    filePath,
    metrics = null,
    clock = () => new Date(),
    logger = null
} = {}) {
    if (!filePath) throw new Error('createMemoryStore 需要 filePath');

    function append(entry) {
        if (!entry || typeof entry !== 'object' || Array.isArray(entry)) {
            throw new TypeError('memory 记录必须是对象');
        }
        const record = {
            id: typeof entry.id === 'string' && entry.id ? entry.id : `mem-${clock().getTime()}-${Math.random().toString(36).slice(2, 8)}`,
            ...entry,
            at: entry.at || clock().toISOString()
        };
        mkdirSync(path.dirname(filePath), { recursive: true });
        appendFileSync(filePath, `${JSON.stringify(record)}\n`, 'utf8');
        if (metrics) metrics.inc('memory_writes_total');
        logger?.info?.('memory.written', { id: record.id });
        return record;
    }

    function list({ limit = 100 } = {}) {
        if (!existsSync(filePath)) {
            if (metrics) metrics.inc('memory_reads_total');
            return [];
        }
        const raw = readFileSync(filePath, 'utf8');
        const entries = [];
        let lineNo = 0;
        for (const line of raw.split('\n')) {
            if (!line.trim()) continue;
            lineNo += 1;
            try {
                entries.push(JSON.parse(line));
            } catch {
                logger?.warn?.('memory.corrupt_line', { line: lineNo });
            }
        }
        if (metrics) metrics.inc('memory_reads_total');
        if (!Number.isInteger(limit) || limit <= 0) return [];
        return entries.slice(-limit);
    }

    function count() {
        return list({ limit: Number.MAX_SAFE_INTEGER }).length;
    }

    return { filePath, append, list, count };
}

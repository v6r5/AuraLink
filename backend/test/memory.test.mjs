import test from 'node:test';
import assert from 'node:assert/strict';
import { appendFileSync, mkdtempSync, rmSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { createMemoryStore } from '../src/memory.mjs';
import { createMetrics } from '../src/metrics.mjs';

test('agent-memory 追加/读取/计数并累加读写指标，损坏行被跳过不抛出', () => {
    const dir = mkdtempSync(path.join(os.tmpdir(), 'auralink-memory-test-'));
    try {
        const filePath = path.join(dir, 'index.jsonl');
        const metrics = createMetrics({ startedAt: 0, now: () => 0 });
        const warnings = [];
        const store = createMemoryStore({
            filePath,
            metrics,
            clock: () => new Date('2026-12-22T03:00:00.000Z'),
            logger: { warn: (event, fields) => warnings.push({ event, fields }) }
        });

        const first = store.append({ source_type: 'user_request', review_result: 'accept' });
        assert.match(first.id, /^mem-/);
        assert.equal(first.at, '2026-12-22T03:00:00.000Z');
        store.append({ id: 'mem-fixed', review_result: 'reject' });

        appendFileSync(filePath, 'not-json\n', 'utf8');
        const entries = store.list();
        assert.equal(entries.length, 2);
        assert.equal(entries[1].id, 'mem-fixed');
        assert.equal(warnings.length, 1);
        assert.equal(warnings[0].event, 'memory.corrupt_line');
        assert.equal(store.count(), 2);

        const snapshot = metrics.snapshot();
        assert.equal(snapshot.counters.memory_writes_total, 2);
        assert.equal(snapshot.counters.memory_reads_total, 2);
        assert.throws(() => store.append('bad'), TypeError);
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

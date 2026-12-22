import test from 'node:test';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { AuditError, createAuditLog, verifyAuditLog } from '../src/audit.mjs';

const HERE = path.dirname(fileURLToPath(import.meta.url));

function tempDir() {
    return mkdtempSync(path.join(os.tmpdir(), 'auralink-audit-test-'));
}

test('追加式审计链：序号/prevHash/hash 连续可校验', () => {
    const dir = tempDir();
    try {
        const filePath = path.join(dir, 'audit', 'audit.jsonl');
        let tick = 0;
        const log = createAuditLog({
            filePath,
            clock: () => new Date(Date.UTC(2026, 11, 22, 3, 0, tick++))
        });
        const first = log.append({ actor: 'alice', action: 'webhook.received', object: 'pull_request:opened' });
        const second = log.append({
            actor: 'bob',
            action: 'review.approve',
            object: 'pr#42',
            detail: { pr: 42, traceId: 'trace-12345678' }
        });
        const third = log.append({ action: 'config.changed', object: 'limits.maxAutoFiles' });

        assert.equal(first.seq, 1);
        assert.equal(first.prevHash, '0'.repeat(64));
        assert.equal(second.seq, 2);
        assert.equal(second.prevHash, first.hash);
        assert.equal(third.seq, 3);
        assert.equal(third.prevHash, second.hash);
        assert.equal(third.actor, 'system');
        assert.match(first.hash, /^[0-9a-f]{64}$/);

        const result = verifyAuditLog(filePath);
        assert.equal(result.ok, true);
        assert.equal(result.count, 3);
        assert.deepEqual(result.errors, []);
        assert.equal(log.list().length, 3);
        assert.equal(log.verify().ok, true);
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

test('篡改任一字段或删除中间行会被 verify 发现，且拒绝继续追加', () => {
    const dir = tempDir();
    try {
        const filePath = path.join(dir, 'audit.jsonl');
        const log = createAuditLog({ filePath });
        log.append({ actor: 'alice', action: 'a', object: 'x' });
        log.append({ actor: 'bob', action: 'b', object: 'y' });
        log.append({ actor: 'carol', action: 'c', object: 'z' });

        const original = readFileSync(filePath, 'utf8');
        writeFileSync(filePath, original.replace('"actor":"bob"', '"actor":"mallory"'), 'utf8');
        const tampered = verifyAuditLog(filePath);
        assert.equal(tampered.ok, false);
        assert.ok(tampered.errors.some((error) => error.message.includes('hash')));

        assert.throws(
            () => log.append({ actor: 'dave', action: 'd', object: 'w' }),
            (error) => error instanceof AuditError && error.code === 'AUDIT_CORRUPT'
        );

        // 删除中间一行：后续 prevHash 链断裂。
        const lines = original.trim().split('\n');
        writeFileSync(filePath, `${lines[0]}\n${lines[2]}\n`, 'utf8');
        const deleted = verifyAuditLog(filePath);
        assert.equal(deleted.ok, false);
        assert.ok(deleted.errors.some((error) => error.message.includes('序号') || error.message.includes('prevHash')));

        // 成功链路上追加失败（缺 action）给出 AUDIT_INVALID。
        writeFileSync(filePath, original, 'utf8');
        assert.throws(
            () => log.append({ actor: 'dave', action: '' }),
            (error) => error.code === 'AUDIT_INVALID'
        );
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

test('审计校验 CLI：正常返回 0，篡改返回非 0', () => {
    const dir = tempDir();
    try {
        const filePath = path.join(dir, 'audit.jsonl');
        const log = createAuditLog({ filePath });
        log.append({ actor: 'alice', action: 'a', object: 'x' });
        const cli = path.join(HERE, '..', 'src', 'audit-cli.mjs');
        const ok = execFileSync(process.execPath, [cli, 'verify', filePath], { encoding: 'utf8' });
        assert.equal(JSON.parse(ok).ok, true);

        writeFileSync(filePath, readFileSync(filePath, 'utf8').replace('"actor":"alice"', '"actor":"eve"'), 'utf8');
        let exitCode = 0;
        try {
            execFileSync(process.execPath, [cli, 'verify', filePath], { encoding: 'utf8' });
        } catch (error) {
            exitCode = error.status;
        }
        assert.notEqual(exitCode, 0);
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

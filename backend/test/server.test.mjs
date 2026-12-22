import test from 'node:test';
import assert from 'node:assert/strict';
import { createHmac } from 'node:crypto';
import { mkdtempSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { verifyAuditLog } from '../src/audit.mjs';
import { createDefaultConfig } from '../src/config.mjs';
import { createLogger, isValidTraceId } from '../src/log.mjs';
import { COUNTER_NAMES } from '../src/metrics.mjs';
import { startServer } from '../src/server.mjs';

function tempDir() {
    return mkdtempSync(path.join(os.tmpdir(), 'auralink-server-test-'));
}

function fixture({ withMemory = true, config = createDefaultConfig() } = {}) {
    const dir = tempDir();
    const configPath = path.join(dir, 'auralink-config.json');
    writeFileSync(configPath, `${JSON.stringify(config, null, 2)}\n`, 'utf8');
    if (withMemory) mkdirSync(path.join(dir, 'agent-memory'));
    return { dir, configPath };
}

function logCollector() {
    const chunks = [];
    return {
        chunks,
        write(chunk) {
            chunks.push(chunk);
        },
        entries() {
            return chunks
                .join('')
                .split('\n')
                .filter((line) => line.trim())
                .map((line) => JSON.parse(line));
        }
    };
}

test('GET /health：分项、traceId 回传、日志 JSON 行', async () => {
    const { dir, configPath } = fixture();
    const stream = logCollector();
    const server = await startServer({
        port: 0,
        configPath,
        dataDir: dir,
        env: {},
        githubEnv: {},
        logger: createLogger({ level: 'debug', stream })
    });
    try {
        const res = await fetch(`${server.url}/health`, {
            headers: { 'x-trace-id': 'trace-abcdef12' }
        });
        assert.equal(res.status, 200);
        assert.equal(res.headers.get('x-trace-id'), 'trace-abcdef12');
        const body = await res.json();
        assert.equal(body.traceId, 'trace-abcdef12');
        assert.equal(body.status, 'degraded');
        assert.deepEqual(Object.keys(body.checks).sort(), ['agent', 'config', 'github', 'memory']);
        assert.equal(body.checks.github.reason, 'NOT_CONFIGURED');
        assert.equal(body.checks.memory.status, 'ok');

        const entries = stream.entries();
        assert.ok(entries.length >= 2, '应包含 health.checked 与 http.request 日志');
        for (const entry of entries) {
            assert.ok(entry.ts);
            assert.ok(entry.level);
            assert.ok(entry.event);
            assert.equal(typeof entry.traceId, 'string');
        }
        const healthLog = entries.find((entry) => entry.event === 'health.checked');
        assert.equal(healthLog.traceId, 'trace-abcdef12');
        const requestLog = entries.find((entry) => entry.event === 'http.request');
        assert.equal(requestLog.traceId, 'trace-abcdef12');
        assert.equal(requestLog.path, '/health');
        assert.equal(requestLog.status, 200);
    } finally {
        await server.close();
        rmSync(dir, { recursive: true, force: true });
    }
});

test('非法 X-Trace-Id 重新生成并在响应头回传', async () => {
    const { dir, configPath } = fixture();
    const server = await startServer({
        port: 0,
        configPath,
        dataDir: dir,
        env: {},
        githubEnv: {},
        logger: createLogger({ level: 'error', stream: logCollector() })
    });
    try {
        const res = await fetch(`${server.url}/health`, { headers: { 'x-trace-id': 'bad' } });
        const header = res.headers.get('x-trace-id');
        assert.notEqual(header, 'bad');
        assert.equal(isValidTraceId(header), true);
        const body = await res.json();
        assert.equal(body.traceId, header);
    } finally {
        await server.close();
        rmSync(dir, { recursive: true, force: true });
    }
});

test('GET /metrics：约定键初值 0，inc 后可见', async () => {
    const { dir, configPath } = fixture();
    const server = await startServer({
        port: 0,
        configPath,
        dataDir: dir,
        env: {},
        githubEnv: {},
        logger: createLogger({ level: 'error', stream: logCollector() })
    });
    try {
        const first = await (await fetch(`${server.url}/metrics`)).json();
        for (const name of COUNTER_NAMES) {
            assert.equal(first.counters[name], 0);
        }
        assert.equal(typeof first.gauges.uptime_seconds, 'number');

        server.metrics.inc('tasks_total', 2);
        server.metrics.inc('pr_created_total');
        const second = await (await fetch(`${server.url}/metrics`)).json();
        assert.equal(second.counters.tasks_total, 2);
        assert.equal(second.counters.pr_created_total, 1);
    } finally {
        await server.close();
        rmSync(dir, { recursive: true, force: true });
    }
});

test('未知路径 404、非法方法 405，响应头含 X-Trace-Id', async () => {
    const { dir, configPath } = fixture();
    const server = await startServer({
        port: 0,
        configPath,
        dataDir: dir,
        env: {},
        githubEnv: {},
        logger: createLogger({ level: 'error', stream: logCollector() })
    });
    try {
        const notFound = await fetch(`${server.url}/no-such-path`);
        assert.equal(notFound.status, 404);
        assert.ok(notFound.headers.get('x-trace-id'));
        const notFoundBody = await notFound.json();
        assert.equal(notFoundBody.error.code, 'NOT_FOUND');

        const wrongMethod = await fetch(`${server.url}/health`, { method: 'POST' });
        assert.equal(wrongMethod.status, 405);
        assert.equal(wrongMethod.headers.get('allow'), 'GET');
        assert.equal((await wrongMethod.json()).error.code, 'METHOD_NOT_ALLOWED');

        const wrongMetricsMethod = await fetch(`${server.url}/metrics`, { method: 'DELETE' });
        assert.equal(wrongMetricsMethod.status, 405);
    } finally {
        await server.close();
        rmSync(dir, { recursive: true, force: true });
    }
});

test('memory 不可用 → /health 返回 503；非法配置启动失败', async () => {
    const { dir, configPath } = fixture({ withMemory: false });
    const server = await startServer({
        port: 0,
        configPath,
        dataDir: dir,
        env: {},
        githubEnv: {},
        logger: createLogger({ level: 'error', stream: logCollector() })
    });
    try {
        const res = await fetch(`${server.url}/health`);
        assert.equal(res.status, 503);
        const body = await res.json();
        assert.equal(body.status, 'fail');
        assert.equal(body.checks.memory.status, 'fail');
    } finally {
        await server.close();
        rmSync(dir, { recursive: true, force: true });
    }

    const bad = tempDir();
    try {
        const badConfigPath = path.join(bad, 'auralink-config.json');
        const config = createDefaultConfig();
        config.token = 'leak';
        writeFileSync(badConfigPath, JSON.stringify(config), 'utf8');
        await assert.rejects(
            () =>
                startServer({
                    port: 0,
                    configPath: badConfigPath,
                    dataDir: bad,
                    env: {},
                    logger: createLogger({ level: 'error', stream: logCollector() })
                }),
            (error) => error.code === 'CONFIG_SECRET_FIELD'
        );
    } finally {
        rmSync(bad, { recursive: true, force: true });
    }
});

test('POST /github/webhook：HMAC 验签、恶意 payload 拒绝、写哈希链审计', async () => {
    const { dir, configPath } = fixture();
    const stream = logCollector();
    const secret = 'whsec_test';
    const server = await startServer({
        port: 0,
        configPath,
        dataDir: dir,
        env: { GITHUB_WEBHOOK_SECRET: secret },
        githubEnv: {},
        logger: createLogger({ level: 'debug', stream })
    });
    const sign = (body) => `sha256=${createHmac('sha256', secret).update(body).digest('hex')}`;
    const send = (raw, { event = 'pull_request', signature = sign(raw), delivery = 'del-1', traceId = 'trace-webhook-01' } = {}) =>
        fetch(`${server.url}/github/webhook`, {
            method: 'POST',
            headers: {
                'content-type': 'application/json',
                'x-github-event': event,
                'x-github-delivery': delivery,
                ...(signature ? { 'x-hub-signature-256': signature } : {}),
                'x-trace-id': traceId
            },
            body: raw
        });
    try {
        const payload = {
            action: 'opened',
            pull_request: {
                number: 7,
                title: 'feat: demo',
                body: 'hello',
                head: { ref: 'auto/ai-fix-1' },
                base: { ref: 'main' }
            },
            repository: { full_name: 'v6r5/AuraLink' },
            sender: { login: 'alice' }
        };
        const raw = JSON.stringify(payload);
        const ok = await send(raw);
        assert.equal(ok.status, 202);
        assert.equal(ok.headers.get('x-trace-id'), 'trace-webhook-01');
        const body = await ok.json();
        assert.equal(body.accepted, true);
        assert.equal(body.event, 'pull_request');
        assert.equal(body.action, 'opened');
        assert.equal(body.repo, 'v6r5/AuraLink');
        assert.equal(body.prNumber, 7);

        const auditPath = path.join(dir, 'audit', 'audit.jsonl');
        const verified = verifyAuditLog(auditPath);
        assert.equal(verified.ok, true);
        assert.equal(verified.count, 1);
        const entry = JSON.parse(readFileSync(auditPath, 'utf8').trim());
        assert.equal(entry.action, 'webhook.received');
        assert.equal(entry.actor, 'alice');
        assert.equal(entry.detail.traceId, 'trace-webhook-01');

        const webhookLog = stream.entries().find((item) => item.event === 'webhook.received');
        assert.equal(webhookLog.traceId, 'trace-webhook-01');
        assert.equal(webhookLog.repo, 'v6r5/AuraLink');

        const badSig = await send(raw, { signature: `sha256=${'0'.repeat(64)}` });
        assert.equal(badSig.status, 401);
        assert.equal((await badSig.json()).error.code, 'INVALID_SIGNATURE');

        const missingSig = await send(raw, { signature: null });
        assert.equal(missingSig.status, 401);

        const evilRaw = JSON.stringify({ ...payload, files: [{ filename: '../../etc/passwd' }] });
        const evil = await send(evilRaw, { traceId: 'trace-webhook-02' });
        assert.equal(evil.status, 400);
        const evilBody = await evil.json();
        assert.equal(evilBody.error.code, 'VALIDATION_FAILED');
        assert.equal(evilBody.error.details.reason, 'PATH_TRAVERSAL');

        const badEvent = await send(raw, { event: 'Bad-Event' });
        assert.equal(badEvent.status, 400);
        assert.equal((await badEvent.json()).error.details.reason, 'INVALID_EVENT');

        // 只有合法事件入审计，被拒请求不写
        assert.equal(verifyAuditLog(auditPath).count, 1);

        const get = await fetch(`${server.url}/github/webhook`);
        assert.equal(get.status, 405);
        assert.equal(get.headers.get('allow'), 'POST');
    } finally {
        await server.close();
        rmSync(dir, { recursive: true, force: true });
    }
});

test('POST /github/webhook 未配置密钥 → 503 WEBHOOK_NOT_CONFIGURED', async () => {
    const { dir, configPath } = fixture();
    const server = await startServer({
        port: 0,
        configPath,
        dataDir: dir,
        env: {},
        githubEnv: {},
        logger: createLogger({ level: 'error', stream: logCollector() })
    });
    try {
        const res = await fetch(`${server.url}/github/webhook`, {
            method: 'POST',
            headers: { 'content-type': 'application/json', 'x-github-event': 'pull_request' },
            body: '{}'
        });
        assert.equal(res.status, 503);
        const body = await res.json();
        assert.equal(body.error.details.reason, 'WEBHOOK_NOT_CONFIGURED');
    } finally {
        await server.close();
        rmSync(dir, { recursive: true, force: true });
    }
});

test('/health 的 github 项使用注入的连通性检查结果', async () => {
    const { dir, configPath } = fixture();
    const server = await startServer({
        port: 0,
        configPath,
        dataDir: dir,
        env: {},
        githubEnv: {},
        githubClient: { checkConnectivity: async () => ({ status: 'ok', detail: 'mocked connectivity' }) },
        logger: createLogger({ level: 'error', stream: logCollector() })
    });
    try {
        const res = await fetch(`${server.url}/health`);
        assert.equal(res.status, 200);
        const body = await res.json();
        assert.equal(body.status, 'ok');
        assert.equal(body.checks.github.status, 'ok');
        assert.equal(body.checks.github.detail, 'mocked connectivity');
    } finally {
        await server.close();
        rmSync(dir, { recursive: true, force: true });
    }
});

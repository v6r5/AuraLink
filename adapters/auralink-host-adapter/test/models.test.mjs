import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';

const TOKEN = 'read-token-0123456789';
const auth = (extra = {}) => ({
    Authorization: `Bearer ${TOKEN}`,
    'X-Contract-Version': '1.0',
    ...extra
});

async function start(handler) {
    const server = http.createServer(handler);
    await new Promise((r) => server.listen(0, '127.0.0.1', r));
    const { port } = server.address();
    return {
        base: `http://127.0.0.1:${port}/host-adapter/v1`,
        close: () => new Promise((r) => server.close(r))
    };
}

const makeHandler = (services = {}) =>
    createAdapterHandler({
        hostId: 'host-m',
        hostName: 'Models Host',
        dshVersion: '0.3.0-rc.4',
        adapterVersion: '1.0.0',
        tokens: [{ token: TOKEN, scope: 'write' }],
        services
    });

test('未注入 provider：三个新端点 503 NO_PROVIDER，能力表标不可用', async () => {
    const s = await start(makeHandler({}));
    try {
        for (const p of ['/providers', '/models', '/usage']) {
            const res = await fetch(s.base + p, { headers: auth() });
            assert.equal(res.status, 503, p);
            const body = await res.json();
            assert.equal(body.error.code, 'CAPABILITY_UNAVAILABLE');
            assert.equal(body.error.details.reason, 'NO_PROVIDER');
        }
        const meta = await (await fetch(s.base + '/meta', { headers: auth() })).json();
        for (const k of ['providers', 'models', 'usage', 'model-selection']) {
            assert.equal(meta.data.capabilities[k].status, 'unavailable', k);
        }
    } finally { await s.close(); }
});

test('注入后：/providers 与 /models 返回归一化 items，能力表 ready', async () => {
    const s = await start(makeHandler({
        providersProvider: { get: async () => [{ name: 'openai', status: 'ok', kind: 'api' }, { status: 'x' }] },
        modelsProvider: { get: async () => ({ items: [{ id: 'm1', name: 'M1', free: true, reasoningLevels: ['low', 'high'] }] }) }
    }));
    try {
        const p = await (await fetch(s.base + '/providers', { headers: auth() })).json();
        assert.equal(p.data.items.length, 1);
        assert.deepEqual(p.data.items[0], { name: 'openai', status: 'ok', kind: 'api' });
        const m = await (await fetch(s.base + '/models', { headers: auth() })).json();
        assert.equal(m.data.items[0].id, 'm1');
        assert.equal(m.data.items[0].free, true);
        assert.deepEqual(m.data.items[0].reasoningLevels, ['low', 'high']);
        const meta = await (await fetch(s.base + '/meta', { headers: auth() })).json();
        assert.equal(meta.data.capabilities.providers.status, 'ready');
        assert.equal(meta.data.capabilities.models.status, 'ready');
    } finally { await s.close(); }
});

test('注入后：/usage 只回宿主给到的字段，不全给就判非法', async () => {
    const good = await start(makeHandler({ usageProvider: { get: async () => ({ used: 12, unit: 'call' }) } }));
    try {
        const u = await (await fetch(good.base + '/usage', { headers: auth() })).json();
        assert.equal(u.data.used, 12);
        assert.equal(u.data.unit, 'call');
        assert.equal(u.data.quota, undefined);
    } finally { await good.close(); }
    const empty = await start(makeHandler({ usageProvider: { get: async () => ({}) } }));
    try {
        const res = await fetch(empty.base + '/usage', { headers: auth() });
        assert.equal(res.status, 502);
    } finally { await empty.close(); }
});

test('model-selection：GET 缺 scope → 400 SCOPE_NOT_DECLARED', async () => {
    const s = await start(makeHandler({
        modelSelectionProvider: { get: async () => ({ scope: 's', modelId: 'm' }), put: async () => ({}) }
    }));
    try {
        const res = await fetch(s.base + '/model-selection', { headers: auth() });
        assert.equal(res.status, 400);
        const body = await res.json();
        assert.equal(body.error.details.reason, 'SCOPE_NOT_DECLARED');
    } finally { await s.close(); }
});

test('model-selection：PUT 缺幂等键/expectedVersion 被拦，正常写入可重放', async () => {
    let calls = 0;
    const s = await start(makeHandler({
        modelSelectionProvider: {
            get: async () => ({ scope: 'chat', modelId: 'm1', version: 1 }),
            put: async (input) => { calls += 1; return { scope: input.scope, modelId: input.modelId, version: 2 }; }
        }
    }));
    try {
        const noKey = await fetch(s.base + '/model-selection', {
            method: 'PUT', headers: auth(), body: JSON.stringify({ scope: 'chat', modelId: 'm1', expectedVersion: 1 })
        });
        assert.equal(noKey.status, 400);
        assert.equal((await noKey.json()).error.details.reason, 'IDEMPOTENCY_KEY_REQUIRED');

        const noVersion = await fetch(s.base + '/model-selection', {
            method: 'PUT', headers: auth({ 'Idempotency-Key': 'k-1' }),
            body: JSON.stringify({ scope: 'chat', modelId: 'm1' })
        });
        assert.equal(noVersion.status, 400);
        assert.equal((await noVersion.json()).error.details.reason, 'EXPECTED_VERSION_REQUIRED');

        const okBody = JSON.stringify({ scope: 'chat', modelId: 'm1', expectedVersion: 1 });
        const ok = await fetch(s.base + '/model-selection', {
            method: 'PUT', headers: auth({ 'Idempotency-Key': 'k-2' }), body: okBody
        });
        assert.equal(ok.status, 200);
        assert.equal((await ok.json()).data.version, 2);
        assert.equal(calls, 1);

        const replay = await fetch(s.base + '/model-selection', {
            method: 'PUT', headers: auth({ 'Idempotency-Key': 'k-2' }), body: okBody
        });
        assert.equal(replay.status, 200);
        assert.equal(replay.headers.get('idempotency-replayed'), 'true');
        assert.equal(calls, 1, '重放不应再次调用 provider');
    } finally { await s.close(); }
});

test('model-selection：provider 报 VERSION_CONFLICT → 409 CONFLICT', async () => {
    const s = await start(makeHandler({
        modelSelectionProvider: {
            get: async () => ({ scope: 'chat' }),
            put: async () => { const e = new Error('conflict'); e.code = 'VERSION_CONFLICT'; throw e; }
        }
    }));
    try {
        const res = await fetch(s.base + '/model-selection', {
            method: 'PUT', headers: auth({ 'Idempotency-Key': 'k-9' }),
            body: JSON.stringify({ scope: 'chat', modelId: 'm', expectedVersion: 1 })
        });
        assert.equal(res.status, 409);
        const body = await res.json();
        assert.equal(body.error.code, 'CONFLICT');
        assert.equal(body.error.details.reason, 'VERSION_CONFLICT');
    } finally { await s.close(); }
});

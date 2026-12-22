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
        hostId: 'host-ap',
        hostName: 'Agents Projects Host',
        dshVersion: '0.3.0-rc.4',
        adapterVersion: '1.0.0',
        tokens: [{ token: TOKEN, scope: 'write' }],
        services
    });

test('未注入 provider：/agents 与 /projects 503 NO_PROVIDER，能力表 unavailable', async () => {
    const s = await start(makeHandler({}));
    try {
        for (const p of ['/agents', '/projects']) {
            const res = await fetch(s.base + p, { headers: auth() });
            assert.equal(res.status, 503, p);
            const body = await res.json();
            assert.equal(body.error.code, 'CAPABILITY_UNAVAILABLE');
            assert.equal(body.error.details.reason, 'NO_PROVIDER');
        }
        const meta = await (await fetch(s.base + '/meta', { headers: auth() })).json();
        for (const k of ['agents', 'projects']) {
            assert.equal(meta.data.capabilities[k].status, 'unavailable', k);
        }
    } finally { await s.close(); }
});

test('注入后：/agents 归一化 items（丢弃无 id），能力表 ready', async () => {
    const s = await start(makeHandler({
        agentsProvider: { get: async () => ({ items: [
            { id: 'a1', name: '小蓝', status: 'busy', model: 'm1', currentTaskId: 't1' },
            { name: 'no-id' },
            { agentId: 'a2' }
        ] }) }
    }));
    try {
        const res = await fetch(s.base + '/agents', { headers: auth() });
        assert.equal(res.status, 200);
        const body = await res.json();
        assert.equal(body.data.items.length, 2);
        assert.deepEqual(body.data.items[0], { id: 'a1', name: '小蓝', status: 'busy', model: 'm1', currentTaskId: 't1' });
        const meta = await (await fetch(s.base + '/meta', { headers: auth() })).json();
        assert.equal(meta.data.capabilities.agents.status, 'ready');
    } finally { await s.close(); }
});

test('注入后：/projects 归一化 items；provider 全空判非法 502', async () => {
    const good = await start(makeHandler({
        projectsProvider: { get: async () => ({ items: [{ id: 'p1', name: '工作台', status: 'active', updatedAt: '2026-12-22T00:00:00Z' }] }) }
    }));
    try {
        const res = await fetch(good.base + '/projects', { headers: auth() });
        assert.equal(res.status, 200);
        const body = await res.json();
        assert.equal(body.data.items[0].id, 'p1');
        assert.equal(body.data.items[0].name, '工作台');
    } finally { await good.close(); }

    const empty = await start(makeHandler({ projectsProvider: { get: async () => ({}) } }));
    try {
        const res = await fetch(empty.base + '/projects', { headers: auth() });
        assert.equal(res.status, 502);
    } finally { await empty.close(); }
});

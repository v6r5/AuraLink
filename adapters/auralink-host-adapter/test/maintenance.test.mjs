import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';

const TOKEN = 'read-token-0123456789';
const auth = (extra = {}) => ({ Authorization: `Bearer ${TOKEN}`, 'X-Contract-Version': '1.0', ...extra });

async function start(handler) {
    const server = http.createServer(handler);
    await new Promise((r) => server.listen(0, '127.0.0.1', r));
    const { port } = server.address();
    return { base: `http://127.0.0.1:${port}/host-adapter/v1`, close: () => new Promise((r) => server.close(r)) };
}

const makeHandler = (services = {}) =>
    createAdapterHandler({
        hostId: 'host-mt', hostName: 'Maintenance Host', dshVersion: '0.3.0-rc.4', adapterVersion: '1.0.0',
        tokens: [{ token: TOKEN, scope: 'write' }], services
    });

test('未注入 maintenanceProvider：/maintenance 503 NO_PROVIDER，能力 unavailable', async () => {
    const s = await start(makeHandler({}));
    try {
        const res = await fetch(s.base + '/maintenance', { headers: auth() });
        assert.equal(res.status, 503);
        assert.equal((await res.json()).error.details.reason, 'NO_PROVIDER');
        const meta = await (await fetch(s.base + '/meta', { headers: auth() })).json();
        assert.equal(meta.data.capabilities.maintenance.status, 'unavailable');
    } finally { await s.close(); }
});

test('注入后：/maintenance 归一化 health/services/backups，能力 ready', async () => {
    const s = await start(makeHandler({
        maintenanceProvider: { get: async () => ({
            health: 'ok',
            services: [{ name: 'web', status: 'up', detail: '3080' }, { name: 'db' }],
            maintenance: { backups: [{ id: 'b1' }, { id: 'b2' }] }
        }) }
    }));
    try {
        const res = await fetch(s.base + '/maintenance', { headers: auth() });
        assert.equal(res.status, 200);
        const d = (await res.json()).data;
        assert.equal(d.health, 'ok');
        assert.equal(d.services.length, 2);
        assert.deepEqual(d.services[0], { name: 'web', status: 'up', detail: '3080' });
        assert.equal(d.backups, 2);
        const meta = await (await fetch(s.base + '/meta', { headers: auth() })).json();
        assert.equal(meta.data.capabilities.maintenance.status, 'ready');
    } finally { await s.close(); }
});

test('注入后：provider 返回空对象判非法 502', async () => {
    const s = await start(makeHandler({ maintenanceProvider: { get: async () => ({}) } }));
    try {
        const res = await fetch(s.base + '/maintenance', { headers: auth() });
        assert.equal(res.status, 502);
    } finally { await s.close(); }
});

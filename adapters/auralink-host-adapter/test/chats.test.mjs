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
        hostId: 'host-chat', hostName: 'Chat Host', dshVersion: '0.3.0-rc.4', adapterVersion: '1.0.0',
        tokens: [{ token: TOKEN, scope: 'write' }], services
    });

test('未注入 chatsProvider：/chats 503 NO_PROVIDER，能力 unavailable', async () => {
    const s = await start(makeHandler({}));
    try {
        const res = await fetch(s.base + '/chats', { headers: auth() });
        assert.equal(res.status, 503);
        assert.equal((await res.json()).error.details.reason, 'NO_PROVIDER');
        const meta = await (await fetch(s.base + '/meta', { headers: auth() })).json();
        assert.equal(meta.data.capabilities.chats.status, 'unavailable');
    } finally { await s.close(); }
});

test('注入后：/chats 归一化 items（丢弃无 id），能力 ready', async () => {
    const s = await start(makeHandler({
        chatsProvider: { get: async () => ({ items: [
            { id: 'c1', title: '任务讨论', lastMessage: '好', unread: 2, taskId: 't1' },
            { title: 'no-id' }
        ] }) }
    }));
    try {
        const res = await fetch(s.base + '/chats', { headers: auth() });
        assert.equal(res.status, 200);
        const d = (await res.json()).data;
        assert.equal(d.items.length, 1);
        assert.deepEqual(d.items[0], { id: 'c1', title: '任务讨论', lastMessage: '好', unread: 2, taskId: 't1' });
        const meta = await (await fetch(s.base + '/meta', { headers: auth() })).json();
        assert.equal(meta.data.capabilities.chats.status, 'ready');
    } finally { await s.close(); }
});

test('注入后：provider 返回空对象判非法 502', async () => {
    const s = await start(makeHandler({ chatsProvider: { get: async () => ({}) } }));
    try {
        const res = await fetch(s.base + '/chats', { headers: auth() });
        assert.equal(res.status, 502);
    } finally { await s.close(); }
});

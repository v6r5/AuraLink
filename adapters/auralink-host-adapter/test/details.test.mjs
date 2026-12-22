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
        hostId: 'host-detail',
        hostName: 'Detail Host',
        dshVersion: '0.3.0-rc.4',
        adapterVersion: '1.0.0',
        tokens: [{ token: TOKEN, scope: 'read' }],
        services
    });

// v0.24 W1：知识库文档列表
test('文档列表：无知识库提供方 → 503 NO_PROVIDER，能力 documents unavailable', async () => {
    const s = await start(makeHandler({}));
    try {
        const res = await fetch(s.base + '/knowledge-bases/kb1/documents', { headers: auth() });
        assert.equal(res.status, 503);
        const body = await res.json();
        assert.equal(body.error.code, 'CAPABILITY_UNAVAILABLE');
        assert.equal(body.error.details.reason, 'NO_PROVIDER');
        const meta = await (await fetch(s.base + '/meta', { headers: auth() })).json();
        assert.equal(meta.data.capabilities.documents.status, 'unavailable');
    } finally { await s.close(); }
});

test('文档列表：provider 缺 listDocuments → 503 NO_PROVIDER', async () => {
    const s = await start(makeHandler({ knowledgeProvider: { get: async () => ({ id: 'kb1' }) } }));
    try {
        const res = await fetch(s.base + '/knowledge-bases/kb1/documents', { headers: auth() });
        assert.equal(res.status, 503);
        assert.equal((await res.json()).error.details.reason, 'NO_PROVIDER');
        const meta = await (await fetch(s.base + '/meta', { headers: auth() })).json();
        assert.equal(meta.data.capabilities.documents.status, 'unavailable');
    } finally { await s.close(); }
});

test('文档列表：归一化丢弃无 id 行，能力 documents ready', async () => {
    const s = await start(makeHandler({
        knowledgeProvider: {
            get: async () => ({ id: 'kb1' }),
            listDocuments: async () => ({ items: [
                { id: 'd1', name: 'a.pdf', size: 10, status: 'ready' },
                { name: 'no-id' },
                { documentId: 'd2', title: 'b.md' }
            ] })
        }
    }));
    try {
        const res = await fetch(s.base + '/knowledge-bases/kb1/documents', { headers: auth() });
        assert.equal(res.status, 200);
        const body = await res.json();
        assert.equal(body.data.items.length, 2);
        assert.deepEqual(body.data.items[0], { id: 'd1', name: 'a.pdf', size: 10, status: 'ready' });
        assert.deepEqual(body.data.items[1], { id: 'd2', name: 'b.md' });
        const meta = await (await fetch(s.base + '/meta', { headers: auth() })).json();
        assert.equal(meta.data.capabilities.documents.status, 'ready');
    } finally { await s.close(); }
});

test('文档列表：空列表合法（200 items:[]），NOT_FOUND → 404', async () => {
    const empty = await start(makeHandler({ knowledgeProvider: { get: async () => ({}), listDocuments: async () => ({ items: [] }) } }));
    try {
        const res = await fetch(empty.base + '/knowledge-bases/kb1/documents', { headers: auth() });
        assert.equal(res.status, 200);
        assert.deepEqual((await res.json()).data.items, []);
    } finally { await empty.close(); }

    const nf = await start(makeHandler({ knowledgeProvider: { get: async () => ({}), listDocuments: async () => { const e = new Error('x'); e.code = 'NOT_FOUND'; throw e; } } }));
    try {
        const res = await fetch(nf.base + '/knowledge-bases/kb-missing/documents', { headers: auth() });
        assert.equal(res.status, 404);
        assert.equal((await res.json()).error.code, 'NOT_FOUND');
    } finally { await nf.close(); }
});

// v0.24 W1：项目详情
test('项目详情：无 provider → 503；200 归一化；空 → 404；NOT_FOUND → 404', async () => {
    const nop = await start(makeHandler({}));
    try {
        const res = await fetch(nop.base + '/projects/p1', { headers: auth() });
        assert.equal(res.status, 503);
        assert.equal((await res.json()).error.details.reason, 'NO_PROVIDER');
    } finally { await nop.close(); }

    const s = await start(makeHandler({ projectProvider: { get: async (id) => {
        if (id === 'missing') { const e = new Error('x'); e.code = 'NOT_FOUND'; throw e; }
        if (id === 'empty') return {};
        return { id, name: '工作台', status: 'active', description: '主项目' };
    } } }));
    try {
        const ok = await fetch(s.base + '/projects/p1', { headers: auth() });
        assert.equal(ok.status, 200);
        assert.deepEqual((await ok.json()).data, { id: 'p1', name: '工作台', status: 'active', description: '主项目' });
        const empty = await fetch(s.base + '/projects/empty', { headers: auth() });
        assert.equal(empty.status, 404);
        const nf = await fetch(s.base + '/projects/missing', { headers: auth() });
        assert.equal(nf.status, 404);
        assert.equal((await nf.json()).error.code, 'NOT_FOUND');
    } finally { await s.close(); }
});

// v0.24 W1：智能体详情
test('智能体详情：无 provider → 503；200 归一化；空 → 404；NOT_FOUND → 404', async () => {
    const nop = await start(makeHandler({}));
    try {
        const res = await fetch(nop.base + '/agents/a1', { headers: auth() });
        assert.equal(res.status, 503);
        assert.equal((await res.json()).error.details.reason, 'NO_PROVIDER');
    } finally { await nop.close(); }

    const s = await start(makeHandler({ agentProvider: { get: async (id) => {
        if (id === 'missing') { const e = new Error('x'); e.code = 'NOT_FOUND'; throw e; }
        if (id === 'empty') return {};
        return { id, name: '小蓝', status: 'busy', model: 'm1', currentTaskId: 't1' };
    } } }));
    try {
        const ok = await fetch(s.base + '/agents/a1', { headers: auth() });
        assert.equal(ok.status, 200);
        assert.deepEqual((await ok.json()).data, { id: 'a1', name: '小蓝', status: 'busy', model: 'm1', currentTaskId: 't1' });
        const empty = await fetch(s.base + '/agents/empty', { headers: auth() });
        assert.equal(empty.status, 404);
        const nf = await fetch(s.base + '/agents/missing', { headers: auth() });
        assert.equal(nf.status, 404);
        assert.equal((await nf.json()).error.code, 'NOT_FOUND');
    } finally { await s.close(); }
});

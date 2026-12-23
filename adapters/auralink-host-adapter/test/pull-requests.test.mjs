import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';

const TOKEN = 'write-token-0123456789';
const auth = (e = {}) => ({ Authorization: 'Bearer ' + TOKEN, 'X-Contract-Version': '1.3', ...e });
async function start(h) {
  const s = http.createServer(h);
  await new Promise((r) => s.listen(0, '127.0.0.1', r));
  const { port } = s.address();
  return { base: 'http://127.0.0.1:' + port + '/host-adapter/v1', close: () => new Promise((r) => s.close(r)) };
}
const make = (services = {}) => createAdapterHandler({ hostId: 'h', hostName: 'H', dshVersion: 'x', adapterVersion: '1.0.0', tokens: [{ token: TOKEN, scope: 'write' }], services });

test('/meta 把 pull-requests 标为 unavailable + NO_PROVIDER（无 provider 时不伪造可用）', async () => {
  const s = await start(make({}));
  try {
    const r = await fetch(s.base + '/meta', { headers: auth() });
    assert.equal(r.status, 200);
    const meta = await r.json();
    const cap = meta.data.capabilities['pull-requests'];
    assert.equal(cap.status, 'unavailable');
    assert.ok(cap.reasons.includes('NO_PROVIDER'));
  } finally { await s.close(); }
});

test('无 provider：GET /pull-requests 503 NO_PROVIDER', async () => {
  const s = await start(make({}));
  try {
    const r = await fetch(s.base + '/pull-requests', { headers: auth() });
    assert.equal(r.status, 503);
    const d = await r.json();
    assert.equal(d.error.code, 'CAPABILITY_UNAVAILABLE');
    assert.equal(d.error.details.reason, 'NO_PROVIDER');
  } finally { await s.close(); }
});

test('无 provider：PR 子路径同样 503，不是 404', async () => {
  const s = await start(make({}));
  try {
    for (const p of ['/pull-requests/pr-1', '/pull-requests/pr-1/diff', '/pull-requests/pr-1/comments']) {
      const r = await fetch(s.base + p, { headers: auth() });
      assert.equal(r.status, 503, p);
      assert.equal((await r.json()).error.details.reason, 'NO_PROVIDER', p);
    }
  } finally { await s.close(); }
});

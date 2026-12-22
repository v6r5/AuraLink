import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const here = path.dirname(fileURLToPath(import.meta.url));
const draft = JSON.parse(readFileSync(path.join(here, '..', 'host-adapter-contract.v1.1-draft.json'), 'utf8'));
const base = JSON.parse(readFileSync(path.join(here, '..', 'host-adapter-contract.v1.json'), 'utf8'));

test('v1.1 草约：版本/状态', () => {
  assert.equal(draft.version, '1.1');
  assert.equal(draft.contract, 'host-adapter');
});

test('v1.1 草约：只增不改（既有 47 端点与 22 能力键全部保留）', () => {
  const basePaths = new Set(base.endpoints.map(e => e.method + ' ' + e.path));
  const draftPaths = new Set(draft.endpoints.map(e => e.method + ' ' + e.path));
  for (const p of basePaths) assert.ok(draftPaths.has(p), '缺少既有端点 ' + p);
  for (const k of Object.keys(base.capabilities)) assert.ok(draft.capabilities[k], '缺少既有能力键 ' + k);
  assert.equal(draft.endpoints.length, base.endpoints.length + 10);
});

test('v1.1 草约：新增 10 端点齐全', () => {
  const need = ['GET /chats','GET /notifications','GET /knowledge-bases','GET /knowledge-bases/{id}',
    'GET /feedback/tickets','GET /feedback/tickets/{id}','POST /feedback/tickets',
    'POST /feedback/tickets/{id}/comments','POST /feedback/attachments','POST /diagnostics/export'];
  const have = new Set(draft.endpoints.map(e => e.method + ' ' + e.path));
  for (const p of need) assert.ok(have.has(p), '缺少新端点 ' + p);
});

test('v1.1 草约：新增能力键 chats/notifications/knowledge/feedback/diagnostics；写端点标 writable+幂等', () => {
  for (const k of ['chats','notifications','knowledge','feedback','diagnostics']) assert.ok(draft.capabilities[k], '缺少能力键 ' + k);
  const w = draft.endpoints.find(e => e.method === 'GET' && e.path === '/chats'); assert.equal(w.writable, false);
  const c = draft.endpoints.find(e => e.method === 'POST' && e.path === '/feedback/tickets'); assert.equal(c.writable, true); assert.equal(c.idempotencyKeyRequired, true);
});

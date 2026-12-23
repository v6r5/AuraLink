import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import {
  contractSpec as spec, findEndpoint, validateEnvelope, validateErrorEnvelope,
  validateCapabilityTable, validateBlockAvailability
} from '../lib/validate-envelope.mjs';
import * as fx from '../fixtures/fake-responses.mjs';
import { startMockHost } from '../lib/mock-host.mjs';

const BASELINE_CODES = ['VERSION_UNSUPPORTED', 'VALIDATION_FAILED', 'UNAUTHENTICATED', 'FORBIDDEN', 'RATE_LIMITED', 'INTERNAL'];
const ALL_DETAIL_REASONS = new Set([...Object.keys(spec.capabilityDetailReasons), ...spec.capabilityReasonCodes]);

function epCapSpec(ep){
  const cap = spec.capabilities[ep.capability];
  return ep.subcapability ? cap.subcapabilities[ep.subcapability] : cap;
}

// ============ 一、契约规格结构 ============
test('契约元数据：v1.0 冻结、路径前缀、版本锁规则', () => {
  assert.equal(spec.contract, 'host-adapter');
  assert.equal(spec.version, '1.3');
  assert.equal(spec.status, 'frozen');
  assert.equal(spec.pathPrefix, '/host-adapter/v1');
  assert.equal(spec.versionLock.appMajor, 1);
  assert.equal(spec.versionLock.contractMajor, 1);
  assert.equal(spec.versionLock.adapterPluginMajor, 1);
  assert.ok(spec.versionLock.allowedAdapterChanges.includes('minor-additive'));
  assert.ok(spec.versionLock.rule.includes('APP 1.x'));
  assert.ok(spec.versionLock.breakingChange.includes('/host-adapter/v2'));
  assert.ok(spec.versionLock.rollbackPolicy.includes('随 APP 发版'));
  assert.ok(new RegExp(spec.versionLock.adapterPluginVersionPattern).test('1.0.0'));
  assert.ok(new RegExp(spec.versionLock.adapterPluginVersionPattern).test('1.7.3'));
  assert.ok(!new RegExp(spec.versionLock.adapterPluginVersionPattern).test('2.0.0'));
});

test('错误码与原因码完整', () => {
  for(const code of ['UNAUTHENTICATED','FORBIDDEN','NOT_FOUND','VALIDATION_FAILED','UNSUPPORTED_FIELD','VERSION_UNSUPPORTED','CONFLICT','CAPABILITY_UNAVAILABLE','UPSTREAM_UNAVAILABLE','RATE_LIMITED','INTERNAL']){
    assert.ok(spec.errorCodes[code], '缺少错误码 ' + code);
    assert.equal(typeof spec.errorCodes[code].http, 'number');
    assert.equal(typeof spec.errorCodes[code].retryable, 'boolean');
  }
  assert.deepEqual([...spec.capabilityReasonCodes].sort(), ['AUTH_REQUIRED','BLOCKED','NOT_INSTALLED','NO_PROVIDER','UNSUPPORTED','UPSTREAM_ERROR']);
  for(const r of ['IDEMPOTENCY_KEY_REQUIRED','EXPECTED_VERSION_REQUIRED','VERSION_CONFLICT','IDEMPOTENCY_KEY_REUSED','EXTERNAL_CONFIRM_REQUIRED']){
    assert.ok(spec.capabilityDetailReasons[r], '缺少细分原因 ' + r);
  }
});

test('能力键与流程编排子能力完整，blocks 恒不可用', () => {
  const required = ['inbox','tasks','dispatch','dag','approvals','models','model-selection','providers','memory','projects','agents','usage','web-search','learning','writing','library','files','maintenance','persona','emotion','events','vibecoding','chats','notifications','knowledge','feedback','diagnostics','notification-settings','memory-write','pull-requests'];
  for(const key of required) assert.ok(spec.capabilities[key], '缺少能力键 ' + key);
  assert.equal(Object.keys(spec.capabilities).length, required.length);
  const sub = spec.capabilities.vibecoding.subcapabilities;
  for(const s of ['workflow.templates','workflow.projects','workflow.dispatch','workflow.gates','workflow.artifacts','workflow.events','blocks']){
    assert.ok(sub[s], '缺少子能力 ' + s);
  }
  assert.equal(sub.blocks.alwaysUnavailable, true);
  assert.equal(sub.blocks.writable, false);
});

test('端点清单：id 唯一、方法合法、能力引用有效、数量为 47', () => {
  assert.equal(spec.endpoints.length, 69);
  const ids = new Set();
  for(const ep of spec.endpoints){
    assert.ok(!ids.has(ep.id), '重复端点 id ' + ep.id);
    ids.add(ep.id);
    assert.ok(['GET','POST','PUT'].includes(ep.method), ep.id + ' 方法非法');
    assert.ok(ep.path.startsWith('/'), ep.id + ' 路径必须以 / 开头');
    if(ep.system){
      assert.equal(ep.capability, null, ep.id + ' 系统端点 capability 必须为 null');
    } else {
      assert.ok(ep.capability && spec.capabilities[ep.capability], ep.id + ' 引用了未知能力');
      if(ep.subcapability) assert.ok(spec.capabilities[ep.capability].subcapabilities[ep.subcapability], ep.id + ' 引用了未知子能力');
    }
  }
  for(const must of [
    'GET /meta','GET /health','GET /operations/{operationId}','GET /inbox','GET /tasks','GET /tasks/{taskId}',
    'POST /tasks/{taskId}/actions','GET /agents','GET /projects','POST /dispatch','GET /tasks/{taskId}/dag',
    'POST /tasks/{taskId}/dag/validate','PUT /tasks/{taskId}/dag','GET /approvals','GET /approvals/{approvalId}',
    'POST /approvals/{approvalId}/decision','GET /pull-requests','GET /pull-requests/{prId}',
    'GET /pull-requests/{prId}/diff','GET /pull-requests/{prId}/comments','POST /pull-requests/{prId}/comments',
    'GET /providers','GET /models','GET /model-selection','PUT /model-selection',
    'GET /memory','GET /usage','GET /persona','GET /emotion','GET /web/status','GET /learning/proposals',
    'GET /writing/templates','GET /writing/artifacts','GET /writing/artifacts/{artifactId}','GET /library/items',
    'GET /library/items/{itemId}','GET /files/list','GET /files/content','GET /files/raw','GET /maintenance',
    'GET /maintenance/backups','GET /events','GET /vibecoding/workflow/templates','POST /vibecoding/workflow/projects',
    'GET /vibecoding/workflow/projects','GET /vibecoding/workflow/projects/{projectId}',
    'POST /vibecoding/workflow/projects/{projectId}/actions',
    'POST /vibecoding/workflow/projects/{projectId}/steps/{stepId}/actions',
    'POST /vibecoding/workflow/projects/{projectId}/steps/{stepId}/gate',
    'GET /vibecoding/workflow/projects/{projectId}/artifacts','GET /vibecoding/workflow/artifacts/{artifactId}',
    'GET /vibecoding/workflow/events'
  ]){
    assert.ok(spec.endpoints.some((e) => e.method + ' ' + e.path === must), '缺少端点 ' + must);
  }
});

test('每个端点都有失败态与降级态定义，且错误码/原因码已登记', () => {
  for(const ep of spec.endpoints){
    const baseCodes = ep.failureStates.filter((f) => f.baseline).map((f) => f.code);
    for(const code of BASELINE_CODES) assert.ok(baseCodes.includes(code), ep.id + ' 缺少基线失败态 ' + code);
    assert.ok(ep.failureStates.length > BASELINE_CODES.length - 1, ep.id + ' 失败态不足');
    assert.ok(ep.degradation.length >= 1, ep.id + ' 缺少降级态定义');
    for(const f of ep.failureStates){
      assert.ok(spec.errorCodes[f.code], ep.id + ' 使用未知错误码 ' + f.code);
      assert.equal(f.http, spec.errorCodes[f.code].http, ep.id + ' ' + f.code + ' 的 HTTP 状态与错误码表不符');
      assert.ok(typeof f.when === 'string' && f.when.length > 0, ep.id + ' 失败态缺少 when');
      if(f.reason) assert.ok(ALL_DETAIL_REASONS.has(f.reason), ep.id + ' 使用未登记原因 ' + f.reason);
    }
    if(ep.capability){
      assert.ok(ep.degradation.some((d) => d.includes('503') && d.includes('CAPABILITY_UNAVAILABLE')), ep.id + ' 缺少 503 能力不可用降级');
    }
  }
});

test('写端点均要求写作用域与幂等键，且能力可写性一致', () => {
  const writes = spec.endpoints.filter((e) => e.writable);
  assert.ok(writes.length >= 9, '写端点数量异常');
  for(const ep of writes){
    assert.equal(ep.authScope, 'write', ep.id);
    assert.equal(ep.idempotencyKeyRequired, true, ep.id + ' 写端点必须要求幂等键');
    assert.ok(['POST','PUT'].includes(ep.method), ep.id + ' 写端点必须是 POST/PUT');
    assert.equal(epCapSpec(ep).writable, true, ep.id + ' 所在能力/子能力未声明可写');
  }
  for(const ep of spec.endpoints){
    if(!ep.writable){
      assert.equal(ep.authScope, 'read', ep.id);
      assert.equal(ep.idempotencyKeyRequired, false, ep.id + ' 只读端点不应要求幂等键');
    }
    if(ep.expectedVersionRequired) assert.ok(ep.writable, ep.id + ' 只读端点不能要求 expectedVersion');
  }
  // 创建型写端点不需要 expectedVersion；其余变更已有对象的写端点必须要求
  const creation = ['dispatch','vibecoding-projects-create','feedback-ticket-create','feedback-ticket-comment','feedback-attachment-upload','diagnostics-export','memory-import'];
  for(const ep of writes){
    if(creation.includes(ep.id)) assert.equal(ep.expectedVersionRequired, false, ep.id);
    else assert.equal(ep.expectedVersionRequired, true, ep.id);
  }
  // 能力级一致性
  for(const [key, def] of Object.entries(spec.capabilities)){
    const eps = spec.endpoints.filter((e) => e.capability === key);
    if(key !== 'vibecoding') assert.ok(eps.length >= 1, key + ' 没有任何端点');
    if(!def.writable){
      assert.ok(eps.every((e) => !e.writable), key + ' 声明不可写却存在写端点');
    }
  }
});

// ============ 二、校验器与合法/违规假数据 ============
test('合法假响应通过外壳校验', () => {
  const cases = [
    ['meta', fx.metaReady],
    ['health', fx.healthOk],
    ['inbox', fx.inboxPartial],
    ['tasks', fx.tasksLiveEmpty],
    ['task-get', fx.taskDetailPartial],
    ['dispatch', fx.dispatchSuccess],
    ['operations-get', fx.operationsSucceeded],
    ['vibecoding-templates', fx.vibecodingTemplates],
    ['vibecoding-project-get', fx.vibecodingProject]
  ];
  for(const [epId, fixture] of cases){
    const r = validateEnvelope(spec, epId, fixture);
    assert.equal(r.ok, true, epId + ' 应合法: ' + r.errors.join('; '));
  }
});

test('/meta 能力表合法，approvals 不可用、blocks 恒不可用', () => {
  const r = validateCapabilityTable(spec, fx.metaReady.data.capabilities);
  assert.equal(r.ok, true, r.errors.join('; '));
  assert.equal(fx.metaReady.data.capabilities.approvals.status, 'unavailable');
  assert.ok(fx.metaReady.data.capabilities.approvals.reasons.includes('NO_PROVIDER'));
  const v = fx.metaReady.data.capabilities.vibecoding;
  assert.equal(v.subcapabilities.blocks.status, 'unavailable');
  assert.ok(v.subcapabilities['workflow.projects'].writable);
});

test('块级可用性校验：partial 场景里缺失类别为 unavailable 且 items=null', () => {
  const approval = fx.inboxPartial.data.categories.find((c) => c.key === 'approval');
  assert.equal(validateBlockAvailability(spec, approval.availability).length, 0);
  assert.equal(approval.availability.status, 'unavailable');
  assert.equal(approval.items, null);
  const r = validateEnvelope(spec, 'inbox', fx.inboxPartial);
  assert.equal(r.ok, true, r.errors.join('; '));
  assert.equal(fx.inboxPartial.availability.status, 'partial');
});

test('空列表仅在 ready 时合法；unavailable/partial/ready 规则校对', () => {
  assert.equal(fx.tasksLiveEmpty.availability.status, 'ready');
  assert.deepEqual(fx.tasksLiveEmpty.data.items, []);
  assert.equal(validateEnvelope(spec, 'tasks', fx.tasksLiveEmpty).ok, true);
});

test('违规假响应被校验器拒绝', () => {
  const invalid = [
    ['inbox', 'unavailableWithData'],
    ['inbox', 'partialNoReasons'],
    ['inbox', 'readyNullData'],
    ['inbox', 'unknownStatus'],
    ['inbox', 'missingHost'],
    ['inbox', 'badSchemaVersion'],
    ['inbox', 'badTimestamp'],
    ['inbox', 'unknownReason']
  ];
  for(const [epId, name] of invalid){
    const r = validateEnvelope(spec, epId, fx.invalidFixtures[name]);
    assert.equal(r.ok, false, name + ' 应校验失败');
    assert.ok(r.errors.length > 0);
  }
});

test('违规能力表被拒绝（blocks 必须恒不可用、只读能力不可 writable）', () => {
  const bad1 = fx.fakeCapabilityTable();
  bad1.vibecoding.subcapabilities.blocks.status = 'ready';
  assert.equal(validateCapabilityTable(spec, bad1).ok, false);

  const bad2 = fx.fakeCapabilityTable();
  bad2.providers.writable = true;
  assert.equal(validateCapabilityTable(spec, bad2).ok, false);

  const bad3 = fx.fakeCapabilityTable();
  bad3.approvals.reasons = [];
  assert.equal(validateCapabilityTable(spec, bad3).ok, false);

  const bad4 = fx.fakeCapabilityTable();
  delete bad4.tasks;
  assert.equal(validateCapabilityTable(spec, bad4).ok, false);
});

test('错误响应校验：合法错误样例通过，违规样例拒绝', () => {
  const good = [
    [503, fx.approvalsUnavailableError],
    [400, fx.versionUnsupportedError],
    [404, fx.notFoundError],
    [409, fx.conflictError],
    [400, fx.unsupportedFieldError]
  ];
  for(const [status, payload] of good){
    const r = validateErrorEnvelope(spec, status, payload);
    assert.equal(r.ok, true, payload.error.code + ' 应合法: ' + r.errors.join('; '));
  }
  assert.equal(validateErrorEnvelope(spec, 503, fx.invalidErrorFixtures.unknownCode).ok, false);
  assert.equal(validateErrorEnvelope(spec, 404, fx.invalidErrorFixtures.withData).ok, false);
  assert.equal(validateErrorEnvelope(spec, 404, fx.invalidErrorFixtures.missingMessage).ok, false);
  assert.equal(validateErrorEnvelope(spec, 400, fx.approvalsUnavailableError).ok, false, 'HTTP 状态错配应失败');
  const caplessReason = fx.errorRes('CAPABILITY_UNAVAILABLE', 'x', { reason: 'VERSION_CONFLICT' });
  assert.equal(validateErrorEnvelope(spec, 503, caplessReason).ok, false, 'CAPABILITY_UNAVAILABLE 必须用能力原因码');
  const unknownReason = fx.errorRes('CONFLICT', 'x', { reason: 'NOT_A_KNOWN_REASON' });
  assert.equal(validateErrorEnvelope(spec, 409, unknownReason).ok, false);
});

// ============ 三、假宿主 HTTP 契约测试（只跑假数据，不连真宿主） ============
let host;
before(async () => { host = await startMockHost(); });
after(async () => { await host.close(); });

async function api(method, path, opts = {}){
  const headers = {};
  if(opts.token !== null) headers.authorization = 'Bearer ' + (opts.token ?? host.readToken);
  if(opts.version !== null) headers['x-contract-version'] = opts.version ?? '1.0';
  if(opts.idempotencyKey) headers['idempotency-key'] = opts.idempotencyKey;
  for(const [k, v] of Object.entries(opts.headers || {})) headers[k] = v;
  let body;
  if(opts.body !== undefined){
    headers['content-type'] = 'application/json';
    body = typeof opts.body === 'string' ? opts.body : JSON.stringify(opts.body);
  }
  const res = await fetch(host.baseUrl + path, { method, headers, body });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* 非 JSON 响应由测试断言暴露 */ }
  return { status: res.status, headers: res.headers, json, text };
}

test('假宿主：/meta 与 /health 合法，响应头带 X-Contract-Version', async () => {
  const meta = await api('GET', '/meta');
  assert.equal(meta.status, 200);
  assert.equal(meta.headers.get('x-contract-version'), '1.3');
  assert.equal(validateEnvelope(spec, 'meta', meta.json).ok, true);
  assert.equal(validateCapabilityTable(spec, meta.json.data.capabilities).ok, true);
  const health = await api('GET', '/health');
  assert.equal(health.status, 200);
  assert.equal(validateEnvelope(spec, 'health', health.json).ok, true);
});

test('假宿主：/inbox 部分降级、/tasks 真空列表、任务详情与 404', async () => {
  const inbox = await api('GET', '/inbox');
  assert.equal(inbox.status, 200);
  assert.equal(inbox.json.availability.status, 'partial');
  assert.equal(validateEnvelope(spec, 'inbox', inbox.json).ok, true);

  const tasks = await api('GET', '/tasks');
  assert.equal(tasks.status, 200);
  assert.equal(tasks.json.availability.status, 'ready');
  assert.deepEqual(tasks.json.data.items, []);
  assert.equal(validateEnvelope(spec, 'tasks', tasks.json).ok, true);

  const detail = await api('GET', '/tasks/t1');
  assert.equal(detail.status, 200);
  assert.equal(validateEnvelope(spec, 'task-get', detail.json).ok, true);
  assert.equal(detail.json.availability.status, 'partial');

  const missing = await api('GET', '/tasks/t_missing');
  assert.equal(missing.status, 404);
  assert.equal(missing.json.error.code, 'NOT_FOUND');
  assert.equal(validateErrorEnvelope(spec, 404, missing.json).ok, true);
});

test('假宿主：能力不可用返回 503 CAPABILITY_UNAVAILABLE（不伪造空数据）', async () => {
  const approvals = await api('GET', '/approvals');
  assert.equal(approvals.status, 503);
  assert.equal(approvals.json.error.code, 'CAPABILITY_UNAVAILABLE');
  assert.equal(approvals.json.error.details.reason, 'NO_PROVIDER');
  assert.equal('data' in approvals.json, false);
  assert.equal(validateErrorEnvelope(spec, 503, approvals.json).ok, true);
});

test('假宿主：鉴权 401、缺版本头 400、版本主版本不匹配 400 VERSION_UNSUPPORTED', async () => {
  const noToken = await api('GET', '/meta', { token: null });
  assert.equal(noToken.status, 401);
  assert.equal(noToken.json.error.code, 'UNAUTHENTICATED');
  assert.equal(validateErrorEnvelope(spec, 401, noToken.json).ok, true);

  const badToken = await api('GET', '/meta', { token: 'nope' });
  assert.equal(badToken.status, 401);

  const noVersion = await api('GET', '/meta', { version: null });
  assert.equal(noVersion.status, 400);
  assert.equal(noVersion.json.error.code, 'VALIDATION_FAILED');
  assert.equal(validateErrorEnvelope(spec, 400, noVersion.json).ok, true);

  const wrongMajor = await api('GET', '/meta', { version: '2.0' });
  assert.equal(wrongMajor.status, 400);
  assert.equal(wrongMajor.json.error.code, 'VERSION_UNSUPPORTED');
  assert.equal(validateErrorEnvelope(spec, 400, wrongMajor.json).ok, true);

  const minorAdditive = await api('GET', '/meta', { version: '1.9' });
  assert.equal(minorAdditive.status, 200, '同 major 更高 minor 仍应可通信');
});

test('假宿主：未接线端点 404 NOT_FOUND', async () => {
  const r = await api('GET', '/not-wired');
  assert.equal(r.status, 404);
  assert.equal(r.json.error.code, 'NOT_FOUND');
  assert.equal(validateErrorEnvelope(spec, 404, r.json).ok, true);
});

test('假宿主：POST /dispatch 写作用域、幂等重放、复用冲突、字段边界', async () => {
  const body = { goal: '写一份周报', projectId: 'p_ledger' };

  const readOnly = await api('POST', '/dispatch', { token: host.readToken, idempotencyKey: 'd-read', body });
  assert.equal(readOnly.status, 403);
  assert.equal(readOnly.json.error.code, 'FORBIDDEN');
  assert.equal(validateErrorEnvelope(spec, 403, readOnly.json).ok, true);

  const noKey = await api('POST', '/dispatch', { token: host.writeToken, body });
  assert.equal(noKey.status, 400);
  assert.equal(noKey.json.error.code, 'VALIDATION_FAILED');
  assert.equal(noKey.json.error.details.reason, 'IDEMPOTENCY_KEY_REQUIRED');
  assert.equal(validateErrorEnvelope(spec, 400, noKey.json).ok, true);

  const unsupported = await api('POST', '/dispatch', { token: host.writeToken, idempotencyKey: 'd-badfield', body: { goal: 'x', collaboration: 'group' } });
  assert.equal(unsupported.status, 400);
  assert.equal(unsupported.json.error.code, 'UNSUPPORTED_FIELD');
  assert.equal(unsupported.json.error.details.field, 'collaboration');
  assert.equal(validateErrorEnvelope(spec, 400, unsupported.json).ok, true);

  const noGoal = await api('POST', '/dispatch', { token: host.writeToken, idempotencyKey: 'd-nogoal', body: {} });
  assert.equal(noGoal.status, 400);
  assert.equal(noGoal.json.error.code, 'VALIDATION_FAILED');

  const first = await api('POST', '/dispatch', { token: host.writeToken, idempotencyKey: 'd-1', body });
  assert.equal(first.status, 201);
  assert.equal(validateEnvelope(spec, 'dispatch', first.json).ok, true);
  assert.ok(first.json.data.operationId);
  assert.equal(first.headers.get('idempotency-replayed'), null);

  const replay = await api('POST', '/dispatch', { token: host.writeToken, idempotencyKey: 'd-1', body });
  assert.equal(replay.status, 201);
  assert.equal(replay.headers.get('idempotency-replayed'), 'true');
  assert.deepEqual(replay.json, first.json, '重放必须返回首次响应');
  assert.equal(validateEnvelope(spec, 'dispatch', replay.json).ok, true);

  const reuse = await api('POST', '/dispatch', { token: host.writeToken, idempotencyKey: 'd-1', body: { goal: '另一件事' } });
  assert.equal(reuse.status, 409);
  assert.equal(reuse.json.error.code, 'CONFLICT');
  assert.equal(reuse.json.error.details.reason, 'IDEMPOTENCY_KEY_REUSED');
  assert.equal(validateErrorEnvelope(spec, 409, reuse.json).ok, true);
});

test('假宿主：POST /tasks/{id}/actions 版本冲突与重放', async () => {
  const body = { action: 'pause', expectedVersion: 7 };
  const first = await api('POST', '/tasks/t1/actions', { token: host.writeToken, idempotencyKey: 'a-1', body });
  assert.equal(first.status, 200);
  assert.equal(first.json.data.taskId, 't1');
  assert.equal(first.json.data.status, 'paused');
  assert.equal(first.json.data.taskVersion, 8);
  assert.equal(validateEnvelope(spec, 'task-action', first.json).ok, true);

  const replay = await api('POST', '/tasks/t1/actions', { token: host.writeToken, idempotencyKey: 'a-1', body });
  assert.equal(replay.status, 200);
  assert.equal(replay.headers.get('idempotency-replayed'), 'true');
  assert.deepEqual(replay.json, first.json);

  const noVersion = await api('POST', '/tasks/t1/actions', { token: host.writeToken, idempotencyKey: 'a-2', body: { action: 'pause' } });
  assert.equal(noVersion.status, 400);
  assert.equal(noVersion.json.error.details.reason, 'EXPECTED_VERSION_REQUIRED');

  const stale = await api('POST', '/tasks/t1/actions', { token: host.writeToken, idempotencyKey: 'a-3', body: { action: 'pause', expectedVersion: 6 } });
  assert.equal(stale.status, 409);
  assert.equal(stale.json.error.code, 'CONFLICT');
  assert.equal(stale.json.error.details.reason, 'VERSION_CONFLICT');
  assert.equal(validateErrorEnvelope(spec, 409, stale.json).ok, true);

  const badAction = await api('POST', '/tasks/t1/actions', { token: host.writeToken, idempotencyKey: 'a-4', body: { action: 'delete', expectedVersion: 7 } });
  assert.equal(badAction.status, 400);
  assert.equal(badAction.json.error.code, 'VALIDATION_FAILED');

  const readOnly = await api('POST', '/tasks/t1/actions', { token: host.readToken, idempotencyKey: 'a-5', body });
  assert.equal(readOnly.status, 403);
  assert.equal(readOnly.json.error.code, 'FORBIDDEN');
});

test('假宿主：Vibecoding 模板响应符合外壳', async () => {
  const tpl = await api('GET', '/vibecoding/workflow/templates');
  assert.equal(tpl.status, 200);
  assert.equal(validateEnvelope(spec, 'vibecoding-templates', tpl.json).ok, true);
  assert.equal(tpl.json.data.templates[0].id, 'vibe-default@1');
});

test('假宿主：默认无审批 provider 保持 503，注入后才启用队列与决定', async () => {
  const off = await api('GET', '/approvals');
  assert.equal(off.status, 503);
  assert.equal(off.json.error.details.reason, 'NO_PROVIDER');
  const metaOff = await api('GET', '/meta');
  assert.equal(metaOff.json.data.capabilities.approvals.status, 'unavailable');
  assert.deepEqual(metaOff.json.data.capabilities.approvals.reasons, ['NO_PROVIDER']);

  const store = new Map([
    ['ap-1', { id: 'ap-1', title: '发布到生产', taskId: 't1', status: 'pending', version: 1, createdAt: '2026-12-22T00:00:00.000Z' }]
  ]);
  const approvals = {
    list: async () => [...store.values()],
    get: async (id) => store.get(id) ?? null,
    decide: async (id, { decision, reason, expectedVersion }) => {
      const current = store.get(id);
      if(!current){ const e = new Error('missing'); e.code = 'NOT_FOUND'; throw e; }
      if(current.status !== 'pending'){ const e = new Error('ended'); e.code = 'ACTION_NOT_ALLOWED'; throw e; }
      if(current.version !== expectedVersion){ const e = new Error('stale'); e.code = 'VERSION_CONFLICT'; e.currentVersion = current.version; throw e; }
      const next = { ...current, status: decision === 'approve' ? 'approved' : 'rejected', version: current.version + 1, decision, ...(reason ? { reason } : {}) };
      store.set(id, next);
      return next;
    }
  };
  const host2 = await startMockHost({ approvals });
  const call = (method, path, { token = host2.readToken, key, body } = {}) =>
    fetch(host2.baseUrl + path, {
      method,
      headers: {
        authorization: 'Bearer ' + token,
        'x-contract-version': '1.0',
        ...(key ? { 'idempotency-key': key } : {}),
        ...(body ? { 'content-type': 'application/json' } : {})
      },
      ...(body ? { body: JSON.stringify(body) } : {})
    });
  try {
    const meta = await (await call('GET', '/meta')).json();
    assert.equal(meta.data.capabilities.approvals.status, 'ready');
    assert.equal(meta.data.capabilities.approvals.writable, true);

    const list = await (await call('GET', '/approvals')).json();
    assert.equal(list.data.items.length, 1);
    assert.equal(list.data.items[0].title, '发布到生产');
    assert.equal(validateEnvelope(spec, 'approvals', list).ok, true);

    // 注入 approvals 后，收件箱的「待审批」分类不能仍报 NO_PROVIDER（否则两处自相矛盾）
    const inbox = await (await call('GET', '/inbox')).json();
    const approvalCategory = inbox.data.categories.find((c) => c.key === 'approval');
    assert.equal(approvalCategory.availability.status, 'ready');
    assert.equal(approvalCategory.items.length, 1);
    assert.equal(approvalCategory.items[0].id, 'ap-1');
    assert.ok(inbox.data.items.some((i) => i.category === 'approval' && i.id === 'approval:ap-1'));
    assert.equal(validateEnvelope(spec, 'inbox', inbox).ok, true);

    const missingKey = await call('POST', '/approvals/ap-1/decision', { token: host2.writeToken, body: { decision: 'approve', expectedVersion: 1 } });
    assert.equal(missingKey.status, 400);

    const conflict = await call('POST', '/approvals/ap-1/decision', {
      token: host2.writeToken, key: 'mock-ap-1', body: { decision: 'approve', expectedVersion: 0 }
    });
    assert.equal(conflict.status, 409);
    assert.equal((await conflict.json()).error.details.reason, 'VERSION_CONFLICT');

    const ok = await call('POST', '/approvals/ap-1/decision', {
      token: host2.writeToken, key: 'mock-ap-ok', body: { decision: 'approve', expectedVersion: 1 }
    });
    assert.equal(ok.status, 200);
    const okBody = await ok.json();
    assert.equal(okBody.data.status, 'approved');
    assert.equal(okBody.data.approvalVersion, 2);

    const replay = await call('POST', '/approvals/ap-1/decision', {
      token: host2.writeToken, key: 'mock-ap-ok', body: { decision: 'approve', expectedVersion: 1 }
    });
    assert.equal(replay.status, 200);
    assert.equal(replay.headers.get('idempotency-replayed'), 'true');
  } finally {
    await host2.close();
  }
});

test('假宿主：默认无只读 provider，/memory /persona /emotion 返回 503 NO_PROVIDER 且 meta unavailable', async () => {
  const meta = await api('GET', '/meta');
  assert.equal(validateEnvelope(spec, 'meta', meta.json).ok, true);
  assert.equal(validateCapabilityTable(spec, meta.json.data.capabilities).ok, true);
  for(const key of ['memory', 'persona', 'emotion']){
    assert.equal(meta.json.data.capabilities[key].status, 'unavailable', key + ' 应 unavailable');
    assert.equal(meta.json.data.capabilities[key].writable, false);
    assert.deepEqual(meta.json.data.capabilities[key].reasons, ['NO_PROVIDER']);
  }
  for(const path of ['/memory', '/persona', '/emotion']){
    const res = await api('GET', path);
    assert.equal(res.status, 503, path + ' 应 503');
    assert.equal(res.json.error.code, 'CAPABILITY_UNAVAILABLE');
    assert.equal(res.json.error.details.reason, 'NO_PROVIDER');
    assert.equal('data' in res.json, false);
    assert.equal(validateErrorEnvelope(spec, 503, res.json).ok, true);
  }
});

test('假宿主：注入 memory/persona/emotion 后三端点 200 且响应通过外壳校验，meta ready', async () => {
  const memory = {
    get: async () => ({
      summary: '演示记忆',
      secret: 'internal',
      items: [
        { id: 'm1', text: '第一条', kind: 'project', scope: 'global', at: '2026-12-21T00:00:00.000Z', tags: ['a', 'a', ''] },
        { content: '第二条', scope: 'pet:demo', tags: ['pet', 'interaction'] },
        { id: 'bad' }
      ]
    })
  };
  const persona = {
    get: async () => ({ name: '小蓝', displayName: '蓝鱼', summary: '小蓝鱼', traits: ['好奇', '好奇', '温和'], extra: 1 })
  };
  const emotion = {
    get: async () => ({ mood: 'calm', intensity: 0.6, updatedAt: '2026-12-21T00:00:00.000Z', reason: '演示数据', extra: 1 })
  };
  const host2 = await startMockHost({ memory, persona, emotion });
  const call = (method, path) =>
    fetch(host2.baseUrl + path, {
      method,
      headers: {
        authorization: 'Bearer ' + host2.readToken,
        'x-contract-version': '1.0'
      }
    });
  try {
    const metaRes = await call('GET', '/meta');
    const meta = await metaRes.json();
    for(const key of ['memory', 'persona', 'emotion']){
      assert.equal(meta.data.capabilities[key].status, 'ready');
      assert.equal(meta.data.capabilities[key].writable, false);
      assert.deepEqual(meta.data.capabilities[key].reasons, []);
    }
    assert.equal(validateEnvelope(spec, 'meta', meta).ok, true);

    const memoryRes = await call('GET', '/memory');
    assert.equal(memoryRes.status, 200);
    const memoryJson = await memoryRes.json();
    assert.equal(validateEnvelope(spec, 'memory', memoryJson).ok, true);
    assert.equal(memoryJson.data.summary, '演示记忆');
    assert.deepEqual(memoryJson.data.items, [
      { text: '第一条', id: 'm1', kind: 'project', at: '2026-12-21T00:00:00.000Z', tags: ['a'], scope: 'global' },
      { text: '第二条', tags: ['pet', 'interaction'], scope: 'pet:demo' }
    ]);
    assert.equal(JSON.stringify(memoryJson).includes('internal'), false);

    const personaRes = await call('GET', '/persona');
    assert.equal(personaRes.status, 200);
    const personaJson = await personaRes.json();
    assert.equal(validateEnvelope(spec, 'persona', personaJson).ok, true);
    assert.deepEqual(personaJson.data, { name: '小蓝', summary: '小蓝鱼', traits: ['好奇', '温和'] });

    const emotionRes = await call('GET', '/emotion');
    assert.equal(emotionRes.status, 200);
    const emotionJson = await emotionRes.json();
    assert.equal(validateEnvelope(spec, 'emotion', emotionJson).ok, true);
    assert.deepEqual(emotionJson.data, {
      mood: 'calm',
      intensity: 0.6,
      updatedAt: '2026-12-21T00:00:00.000Z',
      reason: '演示数据'
    });
  } finally {
    await host2.close();
  }
});

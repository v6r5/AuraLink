import http from 'node:http';
import {
  spec, base, errorRes, metaReady, healthOk, inboxPartial, tasksLiveEmpty,
  taskDetailPartial, operationsSucceeded, approvalsUnavailableError,
  versionUnsupportedError, notFoundError, conflictError, unsupportedFieldError,
  vibecodingTemplates
} from '../fixtures/fake-responses.mjs';

export const READ_TOKEN = 'fake-read-token';
export const WRITE_TOKEN = 'fake-write-token';
const PREFIX = '/host-adapter/v1';
const UNSUPPORTED_DISPATCH_FIELDS = ['collaboration', 'budget', 'approval'];

function send(res, status, payload, headers = {}){
  res.writeHead(status, {
    'content-type': 'application/json; charset=utf-8',
    'x-contract-version': spec.version,
    'cache-control': 'no-store',
    ...headers
  });
  res.end(JSON.stringify(payload));
}

function sendError(res, status, code, message, details){
  send(res, status, errorRes(code, message, details));
}

/** 能力不可用（未注入 provider）→ 503 CAPABILITY_UNAVAILABLE + details.reason。 */
function capabilityUnavailable(capability){
  const e = errorRes('CAPABILITY_UNAVAILABLE', '能力不可用：' + capability);
  e.details = { ...(e.details || {}), reason: 'NO_PROVIDER', capability };
  return e;
}

async function readJson(req){
  let raw = '';
  for await (const chunk of req) raw += chunk;
  if(!raw.trim()) return { body: null };
  try { return { body: JSON.parse(raw) }; }
  catch { return { error: true }; }
}

function bearer(req){
  const h = req.headers.authorization || '';
  const m = /^Bearer\s+(.+)$/.exec(h);
  return m ? m[1] : null;
}

function bodyHash(body){
  return JSON.stringify(body ?? null);
}

function idempotent(store, req, method, path, body){
  const key = req.headers['idempotency-key'];
  if(typeof key !== 'string' || !key.trim()){
    return { error: { status: 400, payload: errorRes('VALIDATION_FAILED', '写操作缺少 Idempotency-Key', { reason: 'IDEMPOTENCY_KEY_REQUIRED' }) } };
  }
  const mapKey = method + ' ' + path + '|' + key;
  const hit = store.get(mapKey);
  const hash = bodyHash(body);
  if(hit){
    if(hit.hash !== hash){
      return { error: { status: 409, payload: errorRes('CONFLICT', '幂等键复用于不同请求', { reason: 'IDEMPOTENCY_KEY_REUSED' }) } };
    }
    return { replay: true, status: hit.status, payload: hit.payload };
  }
  return { key: mapKey, hash };
}

function commit(store, ticket, status, payload){
  if(ticket && ticket.key) store.set(ticket.key, { hash: ticket.hash, status, payload });
}

/** 只保留契约定义的字段；provider 内部结构不外泄。 */
function normalizeApproval(raw){
  if(!raw || typeof raw !== 'object' || typeof raw.id !== 'string' || !raw.id) return null;
  const version = Number(raw.version);
  if(!Number.isInteger(version) || version < 0) return null;
  const approval = { id: raw.id, status: typeof raw.status === 'string' && raw.status ? raw.status : 'pending', version };
  for(const field of ['taskId', 'title', 'subject', 'requestedBy', 'summary']){
    if(typeof raw[field] === 'string' && raw[field]) approval[field] = raw[field];
  }
  if(typeof raw.createdAt === 'string' && raw.createdAt) approval.createdAt = raw.createdAt;
  if(typeof raw.decision === 'string' && raw.decision) approval.decision = raw.decision;
  if(typeof raw.reason === 'string' && raw.reason) approval.reason = raw.reason;
  return approval;
}

/** 注入了审批 provider 时，把 /meta 的 approvals 标为 ready+writable。 */
function metaWithApprovals(meta){
  const clone = JSON.parse(JSON.stringify(meta));
  const caps = clone?.data?.capabilities;
  if(caps?.approvals){
    caps.approvals = { ...caps.approvals, status: 'ready', writable: true, reasons: [] };
  }
  return clone;
}

/** 只读投影归一化：与适配层同一套规则，不把 provider 内部结构透给 App。 */
function nonEmptyString(value){
  return typeof value === 'string' && value.trim() !== '' ? value : undefined;
}

function firstNonEmptyString(...values){
  for(const value of values){
    const found = nonEmptyString(value);
    if(found !== undefined) return found;
  }
  return undefined;
}

function uniqueStrings(values){
  const out = [];
  for(const value of values){
    const found = nonEmptyString(value);
    if(found !== undefined && !out.includes(found)) out.push(found);
  }
  return out;
}

function isPlainObject(value){
  return Boolean(value) && typeof value === 'object' && !Array.isArray(value);
}

function iso(value){
  const time = typeof value === 'number' ? value : Date.parse(value);
  return Number.isFinite(time) ? new Date(time).toISOString() : undefined;
}

function normalizeMemoryItem(raw){
  if(!isPlainObject(raw)) return null;
  const text = firstNonEmptyString(raw.text, raw.content, raw.summary, raw.title);
  if(text === undefined) return null;
  const item = { text };
  const id = nonEmptyString(raw.id);
  if(id !== undefined) item.id = id;
  const kind = firstNonEmptyString(raw.kind, raw.type);
  if(kind !== undefined) item.kind = kind;
  const at = iso(raw.at) ?? iso(raw.createdAt) ?? iso(raw.updatedAt);
  if(at !== undefined) item.at = at;
  if(Array.isArray(raw.tags)){
    const tags = uniqueStrings(raw.tags);
    if(tags.length > 0) item.tags = tags;
  }
  const scope = nonEmptyString(raw.scope);
  if(scope !== undefined) item.scope = scope;
  return item;
}

function normalizeMemory(raw){
  if(!isPlainObject(raw)) return null;
  const hasSummary = typeof raw.summary === 'string';
  const hasItems = Array.isArray(raw.items);
  if(!hasSummary && !hasItems) return null;
  const memory = { summary: hasSummary ? raw.summary : '' };
  if(hasItems) memory.items = raw.items.map(normalizeMemoryItem).filter(Boolean);
  return memory;
}

function normalizePersona(raw){
  if(!isPlainObject(raw)) return null;
  const persona = {};
  const name = firstNonEmptyString(raw.name, raw.displayName, raw.title);
  if(name !== undefined) persona.name = name;
  const summary = firstNonEmptyString(raw.summary, raw.description, raw.persona);
  if(summary !== undefined) persona.summary = summary;
  if(Array.isArray(raw.traits)) persona.traits = uniqueStrings(raw.traits);
  return persona;
}

function normalizeEmotion(raw){
  if(!isPlainObject(raw)) return null;
  const mood = firstNonEmptyString(raw.mood, raw.emotion, raw.state);
  if(mood === undefined) return null;
  const emotion = { mood };
  if(typeof raw.intensity === 'number' && Number.isFinite(raw.intensity)) emotion.intensity = raw.intensity;
  const updatedAt = iso(raw.updatedAt) ?? iso(raw.at);
  if(updatedAt !== undefined) emotion.updatedAt = updatedAt;
  const reason = nonEmptyString(raw.reason);
  if(reason !== undefined) emotion.reason = reason;
  return emotion;
}

const READONLY_PROJECTIONS = [
  { path: '/memory', key: 'memory', label: '记忆', normalize: normalizeMemory },
  { path: '/persona', key: 'persona', label: '人格', normalize: normalizePersona },
  { path: '/emotion', key: 'emotion', label: '情绪', normalize: normalizeEmotion }
];

/** /meta：approvals 注入才 ready+writable；只读投影按注入情况标注 ready / unavailable+NO_PROVIDER。 */
function metaWithProviders(meta, providers){
  const clone = providers.approvals ? metaWithApprovals(meta) : JSON.parse(JSON.stringify(meta));
  const caps = clone?.data?.capabilities;
  for(const { key } of READONLY_PROJECTIONS){
    if(!caps?.[key]) continue;
    caps[key] = providers[key]
      ? { ...caps[key], status: 'ready', writable: false, reasons: [] }
      : { ...caps[key], status: 'unavailable', writable: false, reasons: ['NO_PROVIDER'] };
  }
  return clone;
}

export async function startMockHost({ port = 0, approvals = null, memory = null, persona = null, emotion = null, pullRequests = null } = {}){
  const providers = { approvals, memory, persona, emotion, pullRequests };
  const idempotency = new Map();
  const server = http.createServer(async (req, res) => {
    try {
      const url = new URL(req.url, 'http://127.0.0.1');
      if(!url.pathname.startsWith(PREFIX + '/') && url.pathname !== PREFIX){
        return sendError(res, 404, 'NOT_FOUND', '未知适配层路径');
      }
      const path = url.pathname.slice(PREFIX.length) || '/';
      const method = req.method || 'GET';

      // 鉴权：固定测试 token，仅用于假宿主
      const token = bearer(req);
      if(token !== READ_TOKEN && token !== WRITE_TOKEN){
        return sendError(res, 401, 'UNAUTHENTICATED', '缺少或无效的 Bearer token');
      }
      const canWrite = token === WRITE_TOKEN;
      const requireWrite = () => {
        if(canWrite) return true;
        sendError(res, 403, 'FORBIDDEN', '写操作需要写作用域 token');
        return false;
      };

      // 版本协商
      const ver = req.headers['x-contract-version'];
      if(typeof ver !== 'string' || !/^\d+\.\d+$/.test(ver)){
        return sendError(res, 400, 'VALIDATION_FAILED', '缺少或格式错误的 X-Contract-Version');
      }
      if(ver.split('.')[0] !== '1'){
        return send(res, 400, versionUnsupportedError);
      }

      // ---- 系统端点 ----
      if(method === 'GET' && path === '/meta') return send(res, 200, metaWithProviders(metaReady, providers));
      if(method === 'GET' && path === '/health') return send(res, 200, healthOk);
      if(method === 'GET' && path.startsWith('/operations/')){
        if(path === '/operations/op_dispatch_1') return send(res, 200, operationsSucceeded);
        return send(res, 404, notFoundError);
      }

      // ---- PR 审核（v1.3 只读三端点 + 评论写入；无 merge/close/approve） ----
      const prMatch = /^\/pull-requests\/([^/]+)(\/diff|\/comments)?$/.exec(path);
      if(method === 'GET' && path === '/pull-requests'){
        if(!pullRequests) return send(res, 503, capabilityUnavailable('pull-requests'));
        const items = await pullRequests.list();
        return send(res, 200, base({ items: items || [], nextCursor: null }));
      }
      if(method === 'GET' && prMatch && !prMatch[2]){
        if(!pullRequests) return send(res, 503, capabilityUnavailable('pull-requests'));
        const one = await pullRequests.get(decodeURIComponent(prMatch[1]));
        if(!one) return send(res, 404, notFoundError);
        return send(res, 200, base({ summary: one.summary ?? null, files: one.files ?? null, checks: one.checks ?? null }));
      }
      if(method === 'GET' && prMatch && prMatch[2] === '/diff'){
        if(!pullRequests) return send(res, 503, capabilityUnavailable('pull-requests'));
        const files = await pullRequests.diff(decodeURIComponent(prMatch[1]));
        if(files == null) return send(res, 404, notFoundError);
        return send(res, 200, base({ files, nextCursor: null }));
      }
      if(method === 'GET' && prMatch && prMatch[2] === '/comments'){
        if(!pullRequests) return send(res, 503, capabilityUnavailable('pull-requests'));
        const items = await pullRequests.comments(decodeURIComponent(prMatch[1]));
        if(items == null) return send(res, 404, notFoundError);
        return send(res, 200, base({ items, nextCursor: null }));
      }
      if(method === 'POST' && prMatch && prMatch[2] === '/comments'){
        if(!pullRequests) return send(res, 503, capabilityUnavailable('pull-requests'));
        if(!requireWrite()) return;
        const parsed = await readJson(req);
        if(parsed.error) return sendError(res, 400, 'VALIDATION_FAILED', '请求体不是合法 JSON');
        const body = parsed.body || {};
        if(typeof body.body !== 'string' || !body.body.trim()){
          return sendError(res, 400, 'VALIDATION_FAILED', 'body.body 必填');
        }
        if(body.expectedVersion === undefined){
          return sendError(res, 400, 'VALIDATION_FAILED', 'expectedVersion 必填', { reason: 'EXPECTED_VERSION_REQUIRED' });
        }
        const created = await pullRequests.comment(decodeURIComponent(prMatch[1]), body);
        if(!created) return send(res, 404, notFoundError);
        return send(res, 200, base({ commentId: created.commentId, version: created.version }));
      }

      // ---- 收件箱 / 任务 / 审批 ----
      // 收件箱：注入了审批 provider 时，「待审批」分类必须有真实条目（否则 /inbox 与 /approvals 自相矛盾）。
      if(method === 'GET' && path === '/inbox'){
        if(!approvals) return send(res, 200, inboxPartial);
        const list = (await approvals.list() || []).map(normalizeApproval).filter(Boolean);
        const payload = JSON.parse(JSON.stringify(inboxPartial));
        const approvalCategory = payload.data.categories.find((c) => c.key === 'approval');
        if(approvalCategory){
          approvalCategory.availability = { status: 'ready', reasons: [], source: 'approvals', checkedAt: new Date().toISOString() };
          approvalCategory.items = list.map((a) => ({ id: a.id, title: a.title || a.id }));
        }
        payload.data.items = (payload.data.items || []).concat(
          list.map((a) => ({
            id: 'approval:' + a.id,
            category: 'approval',
            title: a.title || a.id,
            source: a.requestedBy || 'agent',
            at: a.createdAt || new Date().toISOString(),
            taskId: a.taskId,
            actionHints: ['open-approval']
          }))
        );
        if(payload.availability) payload.availability = { ...payload.availability, status: 'ready', reasons: [] };
        return send(res, 200, payload);
      }
      if(method === 'GET' && path === '/tasks') return send(res, 200, tasksLiveEmpty);
      if(method === 'GET' && path.startsWith('/tasks/')){
        if(path === '/tasks/t_missing') return send(res, 404, notFoundError);
        return send(res, 200, taskDetailPartial);
      }
      // ---- 审批：默认无 provider（保持 503 NO_PROVIDER），注入后走 provider ----
      const approvalMatch = /^\/approvals\/([^/]+)(\/decision)?$/.exec(path);
      if(method === 'GET' && path === '/approvals'){
        if(!approvals) return send(res, 503, approvalsUnavailableError);
        const items = await approvals.list();
        return send(res, 200, base({ items: (items || []).map(normalizeApproval).filter(Boolean) }));
      }
      if(method === 'GET' && approvalMatch && !approvalMatch[2]){
        if(!approvals) return send(res, 503, approvalsUnavailableError);
        const one = await approvals.get(decodeURIComponent(approvalMatch[1]));
        if(!one) return send(res, 404, notFoundError);
        const approval = normalizeApproval(one);
        if(!approval) return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '审批提供方返回的数据缺 id/version');
        return send(res, 200, base({ approval }));
      }
      if(method === 'POST' && approvalMatch && approvalMatch[2]){
        if(!approvals) return send(res, 503, approvalsUnavailableError);
        if(!requireWrite()) return;
        const approvalId = decodeURIComponent(approvalMatch[1]);
        const parsed = await readJson(req);
        if(parsed.error) return sendError(res, 400, 'VALIDATION_FAILED', '请求体不是合法 JSON');
        const body = parsed.body || {};
        if(!['approve', 'reject'].includes(body.decision)){
          return sendError(res, 400, 'VALIDATION_FAILED', 'decision 必须是 approve|reject');
        }
        if(body.expectedVersion === undefined){
          return sendError(res, 400, 'VALIDATION_FAILED', '缺少 expectedVersion', { reason: 'EXPECTED_VERSION_REQUIRED' });
        }
        if(body.decision === 'reject' && !String(body.reason || '').trim()){
          return sendError(res, 400, 'VALIDATION_FAILED', '拒绝必须填写理由', { reason: 'REASON_REQUIRED' });
        }
        const ticket = idempotent(idempotency, req, method, path, body);
        if(ticket.error) return send(res, ticket.error.status, ticket.error.payload);
        if(ticket.replay) return send(res, ticket.status, ticket.payload, { 'idempotency-replayed': 'true' });
        let decided;
        try {
          decided = await approvals.decide(approvalId, {
            decision: body.decision,
            reason: body.reason,
            expectedVersion: body.expectedVersion
          });
        } catch (error) {
          if(error?.code === 'VERSION_CONFLICT'){
            return sendError(res, 409, 'CONFLICT', '审批已变化，请刷新后重试', { reason: 'VERSION_CONFLICT', currentVersion: error.currentVersion });
          }
          if(error?.code === 'ACTION_NOT_ALLOWED'){
            return sendError(res, 409, 'CONFLICT', '审批已结束，不能再做决定', { reason: 'ACTION_NOT_ALLOWED' });
          }
          if(error?.code === 'NOT_FOUND') return send(res, 404, notFoundError);
          return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '审批决定未被受理');
        }
        const payload = base({ approvalId, decision: body.decision, status: decided.status, approvalVersion: decided.version });
        commit(idempotency, ticket, 200, payload);
        return send(res, 200, payload);
      }

      // ---- 只读投影：默认无 provider（503 NO_PROVIDER），注入后走 provider ----
      if(method === 'GET'){
        const projection = READONLY_PROJECTIONS.find((p) => p.path === path);
        if(projection){
          const provider = providers[projection.key];
          if(!provider){
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', `${projection.label}提供方未注入`, { reason: 'NO_PROVIDER' });
          }
          let raw;
          try {
            raw = await provider.get();
          } catch (error) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', `读取${projection.label}失败`, {
              reason: error?.code || 'UPSTREAM_ERROR'
            });
          }
          const normalized = projection.normalize(raw);
          if(!normalized){
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', `${projection.label}提供方返回的数据不合法`);
          }
          return send(res, 200, base(normalized));
        }
      }

      // ---- 任务动作（写：幂等 + expectedVersion） ----
      if(method === 'POST' && /^\/tasks\/[^/]+\/actions$/.test(path)){
        if(!requireWrite()) return;
        const parsed = await readJson(req);
        if(parsed.error) return sendError(res, 400, 'VALIDATION_FAILED', '请求体不是合法 JSON');
        const body = parsed.body || {};
        if(!['pause', 'resume', 'stop'].includes(body.action)){
          return sendError(res, 400, 'VALIDATION_FAILED', 'action 必须是 pause|resume|stop');
        }
        if(body.expectedVersion === undefined){
          return sendError(res, 400, 'VALIDATION_FAILED', '改变任务缺少 expectedVersion', { reason: 'EXPECTED_VERSION_REQUIRED' });
        }
        const ticket = idempotent(idempotency, req, method, path, body);
        if(ticket.error) return send(res, ticket.error.status, ticket.error.payload);
        if(ticket.replay) return send(res, ticket.status, ticket.payload, { 'idempotency-replayed': 'true' });
        if(body.expectedVersion !== 7){
          return sendError(res, 409, 'CONFLICT', '任务版本已变化', { reason: 'VERSION_CONFLICT' });
        }
        const taskId = path.split('/')[2];
        const payload = base({ taskId, action: body.action, status: body.action === 'pause' ? 'paused' : body.action === 'resume' ? 'running' : 'stopped', taskVersion: 8 });
        commit(idempotency, ticket, 200, payload);
        return send(res, 200, payload);
      }

      // ---- 派活（写：幂等 + 字段边界） ----
      if(method === 'POST' && path === '/dispatch'){
        if(!requireWrite()) return;
        const parsed = await readJson(req);
        if(parsed.error) return sendError(res, 400, 'VALIDATION_FAILED', '请求体不是合法 JSON');
        const body = parsed.body || {};
        const badField = UNSUPPORTED_DISPATCH_FIELDS.find((f) => f in body);
        if(badField){
          return send(res, 400, { ...unsupportedFieldError, error: { ...unsupportedFieldError.error, details: { field: badField } } });
        }
        if(typeof body.goal !== 'string' || !body.goal.trim()){
          return sendError(res, 400, 'VALIDATION_FAILED', 'goal 必填');
        }
        const ticket = idempotent(idempotency, req, method, path, body);
        if(ticket.error) return send(res, ticket.error.status, ticket.error.payload);
        if(ticket.replay) return send(res, ticket.status, ticket.payload, { 'idempotency-replayed': 'true' });
        const payload = base({ taskId: 't_new_1', operationId: 'op_dispatch_1' });
        commit(idempotency, ticket, 201, payload);
        return send(res, 201, payload);
      }

      // ---- 流程编排样例（只实现只读模板） ----
      if(method === 'GET' && path === '/vibecoding/workflow/templates'){
        return send(res, 200, vibecodingTemplates);
      }

      return sendError(res, 404, 'NOT_FOUND', '端点不存在: ' + method + ' ' + path);
    } catch (err) {
      sendError(res, 500, 'INTERNAL', 'mock host 内部错误: ' + (err && err.message ? err.message : String(err)));
    }
  });

  await new Promise((resolve) => server.listen(port, '127.0.0.1', resolve));
  const addr = server.address();
  return {
    server,
    baseUrl: 'http://127.0.0.1:' + addr.port + PREFIX,
    readToken: READ_TOKEN,
    writeToken: WRITE_TOKEN,
    close: () => new Promise((resolve, reject) => server.close((err) => (err ? reject(err) : resolve())))
  };
}

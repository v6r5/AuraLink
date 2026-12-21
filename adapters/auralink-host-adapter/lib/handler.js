import { createHash, randomUUID } from 'node:crypto';
import { readFileSync } from 'node:fs';

const spec = JSON.parse(
    readFileSync(new URL('../contract/host-adapter-contract.v1.json', import.meta.url), 'utf8')
);

const PREFIX = spec.pathPrefix; // /host-adapter/v1
const SCHEMA_VERSION = spec.version; // 1.0
const CONTRACT_MAJOR = String(SCHEMA_VERSION).split('.')[0];

function escapeRegex(text) {
    return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/** 把契约里的 /tasks/{taskId}/actions 转成匹配正则。 */
function compileEndpoint(endpoint) {
    const pattern = escapeRegex(endpoint.path).replace(/\\\{[^/]+\\\}/g, '[^/]+');
    return {
        method: endpoint.method,
        regex: new RegExp(`^${pattern}$`),
        capability: endpoint.capability || null,
        writable: Boolean(endpoint.writable)
    };
}

const ENDPOINTS = spec.endpoints.map(compileEndpoint);
const CAPABILITY_DEFS = spec.capabilities;
const ERROR_DEFS = spec.errorCodes;

/** 幂等窗口（契约 writeSemantics.replayWindowHours = 24）。 */
const IDEMPOTENCY_WINDOW_MS = 24 * 60 * 60 * 1000;
const IDEMPOTENCY_MAX_ENTRIES = 500;
const MAX_BODY_BYTES = 64 * 1024;
const MAX_GOAL_CHARS = 2000;

const DISPATCH_FIELDS = new Set(['goal', 'cwd', 'agentPreset', 'title']);
const TASK_ACTION_FIELDS = new Set(['action', 'expectedVersion']);
const TASK_ACTIONS = new Set(['pause', 'resume', 'stop']);
const TASK_MESSAGE_FIELDS = new Set(['text', 'mode']);
const MAX_MESSAGE_CHARS = 4000;

/** 稳定指纹：同一组字段无论键序都得到同一 sha256。 */
function fingerprintOf(value) {
    const canonical = (input) => {
        if (Array.isArray(input)) return input.map(canonical);
        if (input && typeof input === 'object') {
            const sorted = {};
            for (const key of Object.keys(input).sort()) sorted[key] = canonical(input[key]);
            return sorted;
        }
        return input;
    };
    return createHash('sha256').update(JSON.stringify(canonical(value))).digest('hex');
}

/** 读出请求体 JSON；空体视为 {}，非对象或超量视为非法。 */
async function readJsonBody(req) {
    const chunks = [];
    let size = 0;
    for await (const chunk of req) {
        size += chunk.length;
        if (size > MAX_BODY_BYTES) {
            const error = new Error('请求体过大');
            error.code = 'TOO_LARGE';
            throw error;
        }
        chunks.push(chunk);
    }
    const text = Buffer.concat(chunks).toString('utf8').trim();
    if (!text) return {};
    let parsed;
    try {
        parsed = JSON.parse(text);
    } catch {
        const error = new Error('请求体不是合法 JSON');
        error.code = 'INVALID_JSON';
        throw error;
    }
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
        const error = new Error('请求体必须是 JSON 对象');
        error.code = 'INVALID_JSON';
        throw error;
    }
    return parsed;
}

function send(res, status, payload, headers = {}) {
    const body = JSON.stringify(payload);
    res.writeHead(status, {
        'content-type': 'application/json; charset=utf-8',
        'cache-control': 'no-store',
        'x-contract-version': SCHEMA_VERSION,
        ...headers
    });
    res.end(body);
}

function bearer(req) {
    const header = req.headers.authorization || '';
    const match = /^Bearer\s+(.+)$/.exec(header);
    return match ? match[1].trim() : null;
}

function normalizeTokens(tokens) {
    const map = new Map();
    if (!Array.isArray(tokens)) return map;
    for (const entry of tokens) {
        if (!entry || typeof entry.token !== 'string') continue;
        const token = entry.token.trim();
        // 太短视为未配置，避免弱口令被当成合法凭证。
        if (token.length < 8) continue;
        map.set(token, entry.scope === 'write' ? 'write' : 'read');
    }
    return map;
}

function capabilityTable(checkedAt, supported, writable = new Set()) {
    const build = (defs) => {
        const table = {};
        for (const [key, def] of Object.entries(defs)) {
            const ready = supported.has(key);
            const entry = {
                status: ready ? 'ready' : 'unavailable',
                writable: ready && writable.has(key),
                source: 'auralink-host-adapter',
                reasons: ready ? [] : ['UNSUPPORTED'],
                checkedAt
            };
            if (def.subcapabilities) {
                entry.subcapabilities = build(def.subcapabilities);
            }
            table[key] = entry;
        }
        return table;
    };
    return build(CAPABILITY_DEFS);
}

/**
 * 创建适配层 HTTP 处理器（Node http 的 (req, res) 形态，也接受 webServer 的 peer 参数）。
 * 只实现 GET /meta 与 GET /health；其余契约端点一律 503 CAPABILITY_UNAVAILABLE + UNSUPPORTED。
 */
export function createAdapterHandler(options = {}) {
    const hostId = options.hostId || 'dsh-local';
    const hostKind = options.hostKind || 'phone';
    const hostName = options.hostName || 'DSH 本机宿主';
    const dshVersion = options.dshVersion || 'unknown';
    const adapterVersion = options.adapterVersion || '0.0.0';
    const tokenScopes = normalizeTokens(options.tokens);
    const services = options.services || {};
    const sessionQuery =
        services.sessionQuery && typeof services.sessionQuery.listSessions === 'function'
            ? services.sessionQuery
            : null;
    // 派活/取消需要写宿主：create + prompt 建立会话，cancel 中止当前回合。
    const sessionController =
        services.sessionController &&
        typeof services.sessionController.create === 'function' &&
        typeof services.sessionController.prompt === 'function'
            ? services.sessionController
            : null;
    const supported = new Set();
    const writable = new Set();
    if (sessionQuery) supported.add('tasks');
    if (sessionController) {
        supported.add('dispatch');
        writable.add('dispatch');
        // 任务动作（停止 = 取消当前回合）是 tasks 能力的写侧。
        writable.add('tasks');
    }
    const getDependencies =
        typeof options.getDependencies === 'function'
            ? options.getDependencies
            : () => [{ name: 'dsh', status: 'ok' }];

    const now = () => new Date().toISOString();

    const envelope = (data, availability) => ({
        hostId,
        schemaVersion: SCHEMA_VERSION,
        generatedAt: now(),
        availability,
        data
    });

    const errorEnvelope = (code, message, details) => {
        const def = ERROR_DEFS[code] || { retryable: false };
        const error = { code, message, retryable: Boolean(def.retryable) };
        if (details) error.details = details;
        return {
            hostId,
            schemaVersion: SCHEMA_VERSION,
            generatedAt: now(),
            error
        };
    };

    const sendError = (res, status, code, message, details) =>
        send(res, status, errorEnvelope(code, message, details));

    const availability = (status, reasons, source) => ({
        status,
        reasons,
        source,
        checkedAt: now()
    });

    const iso = (value) => {
        const time = typeof value === 'number' ? value : Date.parse(value);
        return Number.isFinite(time) ? new Date(time).toISOString() : undefined;
    };

    const basename = (path) => {
        if (typeof path !== 'string' || !path) return '';
        const parts = path.replace(/\\/g, '/').split('/').filter(Boolean);
        return parts[parts.length - 1] || path;
    };

    const extractText = (content) => {
        if (typeof content === 'string') return content;
        if (!Array.isArray(content)) return '';
        return content
            .map((block) => (block && block.type === 'text' && typeof block.text === 'string' ? block.text : ''))
            .filter(Boolean)
            .join('\n')
            .trim();
    };

    const sessionStatus = (record) => (record.live ? 'live' : 'persisted');

    const readTitles = async (ids) => {
        const titles = new Map();
        if (ids.length === 0 || typeof sessionQuery.readTitleSnapshots !== 'function') return titles;
        try {
            const results = await sessionQuery.readTitleSnapshots(ids);
            for (const result of results || []) {
                if (result && result.status === 'fulfilled' && result.value && result.value.title) {
                    const id = result.sessionId || result.value.session?.id;
                    if (id) titles.set(id, result.value.title);
                }
            }
        } catch {
            // 标题只是锦上添花；失败时回退到 cwd / id。
        }
        return titles;
    };

    const handleTasks = async (res, url) => {
        const query = url.searchParams;
        if (query.has('agentId')) {
            return sendError(res, 400, 'VALIDATION_FAILED', 'agentId 过滤暂不支持');
        }
        let limit = 50;
        const limitRaw = query.get('limit');
        if (limitRaw !== null) {
            if (!/^\d+$/.test(limitRaw) || Number(limitRaw) < 1) {
                return sendError(res, 400, 'VALIDATION_FAILED', 'limit 必须是正整数');
            }
            limit = Math.min(Number(limitRaw), 100);
        }
        let offset = 0;
        const cursor = query.get('cursor');
        if (cursor !== null) {
            const match = /^offset:(\d+)$/.exec(cursor);
            if (!match) {
                return sendError(res, 400, 'VALIDATION_FAILED', '游标非法或已过期', { reason: 'INVALID_CURSOR' });
            }
            offset = Number(match[1]);
        }
        const statusFilter = query.get('status');
        const projectFilter = query.get('projectId');

        const records = await sessionQuery.listSessions();
        const filtered = (records || []).filter(
            (record) =>
                (!projectFilter || record.header?.cwd === projectFilter) &&
                (!statusFilter || sessionStatus(record) === statusFilter)
        );
        const page = filtered.slice(offset, offset + limit);
        const titles = await readTitles(page.map((record) => record.header.id));
        const items = page.map((record) => {
            const id = record.header.id;
            const titleSnapshot = titles.get(id);
            const item = {
                id,
                title: titleSnapshot?.title || basename(record.header.cwd) || id,
                status: sessionStatus(record)
            };
            if (record.header.cwd) item.projectId = record.header.cwd;
            const updatedAt = iso(titleSnapshot?.updatedAt ?? record.header.createdAt);
            if (updatedAt) item.updatedAt = updatedAt;
            return item;
        });
        const nextCursor =
            offset + page.length < filtered.length ? `offset:${offset + page.length}` : null;
        return send(
            res,
            200,
            envelope(
                { items, nextCursor },
                availability('ready', [], 'sessionQuery')
            )
        );
    };

    const handleTaskDetail = async (res, taskId) => {
        const records = await sessionQuery.listSessions();
        const record = (records || []).find((candidate) => candidate.header?.id === taskId);
        if (!record) {
            return sendError(res, 404, 'NOT_FOUND', '任务（会话）不存在');
        }
        const titles = await readTitles([taskId]);
        const titleSnapshot = titles.get(taskId);
        const title = titleSnapshot?.title || basename(record.header.cwd) || taskId;
        const status = sessionStatus(record);

        let messages;
        let surfaceFailed = false;
        try {
            if (typeof sessionQuery.readSurface === 'function') {
                const surface = await sessionQuery.readSurface(taskId);
                const events = Array.isArray(surface?.events) ? surface.events : [];
                const items = events
                    .filter((event) => event.type === 'user/message' || event.type === 'assistant/message')
                    .slice(-50)
                    .map((event) => {
                        const message = event.data?.message || event.data;
                        const text = extractText(message?.content);
                        const role = event.type === 'user/message' ? 'user' : 'assistant';
                        return {
                            id: `${role}:${event.seq}`,
                            title: (text || '（空消息）').slice(0, 200),
                            subtitle: [role, iso(event.time)].filter(Boolean).join(' · ')
                        };
                    });
                messages = { availability: availability('ready', [], 'sessionQuery'), items };
            } else {
                surfaceFailed = true;
                messages = { availability: availability('unavailable', ['UNSUPPORTED'], 'sessionQuery'), items: null };
            }
        } catch {
            surfaceFailed = true;
            messages = { availability: availability('unavailable', ['UPSTREAM_ERROR'], 'sessionQuery'), items: null };
        }

        const unsupported = {
            availability: availability('unavailable', ['UNSUPPORTED'], 'sessionQuery'),
            items: null
        };
        const reasons = ['UNSUPPORTED'];
        if (surfaceFailed) reasons.push('UPSTREAM_ERROR');
        return send(
            res,
            200,
            envelope(
                {
                    overview: {
                        availability: availability('ready', [], 'sessionQuery'),
                        title,
                        status
                    },
                    messages,
                    subtasks: unsupported,
                    outputs: unsupported
                },
                availability('partial', reasons, 'sessionQuery')
            )
        );
    };

    // ---------- 写路径：幂等回执（进程内，24h 窗口） ----------
    const idempotent = new Map();

    const remember = (key, fingerprint, status, payload) => {
        const nowMs = Date.now();
        if (idempotent.size >= IDEMPOTENCY_MAX_ENTRIES) {
            for (const [existingKey, entry] of idempotent) {
                if (nowMs - entry.at > IDEMPOTENCY_WINDOW_MS) idempotent.delete(existingKey);
            }
            if (idempotent.size >= IDEMPOTENCY_MAX_ENTRIES) {
                idempotent.delete(idempotent.keys().next().value);
            }
        }
        idempotent.set(key, { fingerprint, at: nowMs, status, payload });
    };

    /** 命中回执 → 已回应并返回 true；同键异体 → 409；否则返回 false 继续执行。 */
    const replay = (res, key, fingerprint) => {
        const entry = idempotent.get(key);
        if (!entry) return false;
        if (Date.now() - entry.at > IDEMPOTENCY_WINDOW_MS) {
            idempotent.delete(key);
            return false;
        }
        if (entry.fingerprint !== fingerprint) {
            sendError(res, 409, 'CONFLICT', '幂等键被复用于不同请求', { reason: 'IDEMPOTENCY_KEY_REUSED' });
            return true;
        }
        send(res, entry.status, entry.payload, { 'idempotency-replayed': 'true' });
        return true;
    };

    const requireIdempotency = (req, res) => {
        const raw = req.headers['idempotency-key'];
        const key = Array.isArray(raw) ? raw[0] : raw;
        if (typeof key !== 'string' || !key.trim()) {
            sendError(res, 400, 'VALIDATION_FAILED', '缺少 Idempotency-Key 请求头', {
                reason: 'IDEMPOTENCY_KEY_REQUIRED'
            });
            return null;
        }
        return key.trim();
    };

    const rejectScope = (res, scope) => {
        if (scope === 'write') return false;
        sendError(res, 403, 'FORBIDDEN', '写操作需要 write 作用域的 token');
        return true;
    };

    const handleDispatch = async (req, res, scope) => {
        if (rejectScope(res, scope)) return;
        if (!sessionController) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主未接入会话控制器，无法派活', {
                reason: 'UNSUPPORTED'
            });
        }
        const key = requireIdempotency(req, res);
        if (!key) return;

        let body;
        try {
            body = await readJsonBody(req);
        } catch (error) {
            return sendError(res, 400, 'VALIDATION_FAILED', error.message, {
                reason: error.code === 'TOO_LARGE' ? 'BODY_TOO_LARGE' : 'INVALID_BODY'
            });
        }
        const unknown = Object.keys(body).find((field) => !DISPATCH_FIELDS.has(field));
        if (unknown) {
            return sendError(res, 400, 'UNSUPPORTED_FIELD', `宿主未受理字段：${unknown}`, { field: unknown });
        }
        const goal = typeof body.goal === 'string' ? body.goal.trim() : '';
        if (!goal) {
            return sendError(res, 400, 'VALIDATION_FAILED', 'goal 必填', { reason: 'GOAL_REQUIRED' });
        }
        if (goal.length > MAX_GOAL_CHARS) {
            return sendError(res, 400, 'VALIDATION_FAILED', `goal 超过 ${MAX_GOAL_CHARS} 字`, {
                reason: 'GOAL_TOO_LONG'
            });
        }

        const cwd = typeof body.cwd === 'string' && body.cwd ? body.cwd : null;
        const agentPreset = typeof body.agentPreset === 'string' && body.agentPreset ? body.agentPreset : null;
        const title = typeof body.title === 'string' && body.title.trim() ? body.title.trim() : null;
        const fingerprint = fingerprintOf({ endpoint: 'POST /dispatch', goal, cwd, agentPreset, title });
        if (replay(res, key, fingerprint)) return;

        let created;
        try {
            created = await sessionController.create({
                ...(cwd ? { cwd } : {}),
                ...(agentPreset ? { agentPreset } : {})
            });
        } catch (error) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '创建任务（会话）失败', {
                reason: error?.code || 'UPSTREAM_ERROR'
            });
        }
        const taskId = created?.sessionId;
        if (!taskId) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '宿主未返回会话标识');
        }

        try {
            await sessionController.prompt({
                requestId: `app-dispatch-${randomUUID()}`,
                sessionId: taskId,
                mode: 'queue',
                content: [{ type: 'text', text: goal }]
            });
        } catch (error) {
            // 会话已建但提示词未被受理：如实报失败且不落幂等回执，避免重试被"成功"掩盖。
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '任务已建但提示词未被受理，请查任务详情', {
                reason: error?.code || 'UPSTREAM_ERROR',
                taskId
            });
        }

        if (title && typeof sessionController.rename === 'function') {
            try {
                await sessionController.rename({ sessionId: taskId, title });
            } catch {
                // 标题只是锦上添花。
            }
        }

        const payload = envelope({ taskId }, availability('ready', [], 'sessionController'));
        remember(key, fingerprint, 201, payload);
        return send(res, 201, payload);
    };

    /**
     * 契约 minor 扩展：`POST /tasks/{id}/messages` —— 在既有会话里追加一条消息。
     * v1 契约未定义该端点；未接 sessionController 的宿主仍返回 503。
     */
    const handleTaskMessage = async (req, res, scope, taskId) => {
        if (rejectScope(res, scope)) return;
        if (!sessionController) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主未接入会话控制器，无法追加消息', {
                reason: 'UNSUPPORTED'
            });
        }
        const key = requireIdempotency(req, res);
        if (!key) return;

        let body;
        try {
            body = await readJsonBody(req);
        } catch (error) {
            return sendError(res, 400, 'VALIDATION_FAILED', error.message, {
                reason: error.code === 'TOO_LARGE' ? 'BODY_TOO_LARGE' : 'INVALID_BODY'
            });
        }
        const unknown = Object.keys(body).find((field) => !TASK_MESSAGE_FIELDS.has(field));
        if (unknown) {
            return sendError(res, 400, 'UNSUPPORTED_FIELD', `宿主未受理字段：${unknown}`, { field: unknown });
        }
        const text = typeof body.text === 'string' ? body.text.trim() : '';
        if (!text) {
            return sendError(res, 400, 'VALIDATION_FAILED', 'text 必填', { reason: 'MESSAGE_REQUIRED' });
        }
        if (text.length > MAX_MESSAGE_CHARS) {
            return sendError(res, 400, 'VALIDATION_FAILED', `text 超过 ${MAX_MESSAGE_CHARS} 字`, {
                reason: 'MESSAGE_TOO_LONG'
            });
        }
        if (sessionQuery) {
            const records = await sessionQuery.listSessions();
            if (!(records || []).some((record) => record.header?.id === taskId)) {
                return sendError(res, 404, 'NOT_FOUND', '任务（会话）不存在');
            }
        }

        const fingerprint = fingerprintOf({ endpoint: 'POST /tasks/messages', taskId, text });
        if (replay(res, key, fingerprint)) return;

        try {
            await sessionController.prompt({
                requestId: `app-chat-${randomUUID()}`,
                sessionId: taskId,
                mode: body.mode === 'steer' ? 'steer' : 'queue',
                content: [{ type: 'text', text }]
            });
        } catch (error) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '消息未被受理', {
                reason: error?.code || 'UPSTREAM_ERROR',
                taskId
            });
        }

        const payload = envelope({ taskId, accepted: true }, availability('ready', [], 'sessionController'));
        remember(key, fingerprint, 200, payload);
        return send(res, 200, payload);
    };

    const handleTaskAction = async (req, res, scope, taskId) => {
        if (rejectScope(res, scope)) return;
        if (!sessionController) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主未接入会话控制器，无法执行任务动作', {
                reason: 'UNSUPPORTED'
            });
        }
        const key = requireIdempotency(req, res);
        if (!key) return;

        let body;
        try {
            body = await readJsonBody(req);
        } catch (error) {
            return sendError(res, 400, 'VALIDATION_FAILED', error.message, {
                reason: error.code === 'TOO_LARGE' ? 'BODY_TOO_LARGE' : 'INVALID_BODY'
            });
        }
        const unknown = Object.keys(body).find((field) => !TASK_ACTION_FIELDS.has(field));
        if (unknown) {
            return sendError(res, 400, 'UNSUPPORTED_FIELD', `宿主未受理字段：${unknown}`, { field: unknown });
        }
        const action = body.action;
        if (!TASK_ACTIONS.has(action)) {
            return sendError(res, 400, 'VALIDATION_FAILED', 'action 必须是 pause|resume|stop', {
                reason: 'INVALID_ACTION'
            });
        }
        const expectedVersion = body.expectedVersion;
        if (!Number.isInteger(expectedVersion) || expectedVersion < 0) {
            return sendError(res, 400, 'VALIDATION_FAILED', '缺少或非法的 expectedVersion', {
                reason: 'EXPECTED_VERSION_REQUIRED'
            });
        }
        if (sessionQuery) {
            const records = await sessionQuery.listSessions();
            if (!(records || []).some((record) => record.header?.id === taskId)) {
                return sendError(res, 404, 'NOT_FOUND', '任务（会话）不存在');
            }
        }

        const fingerprint = fingerprintOf({ endpoint: 'POST /tasks/actions', taskId, action, expectedVersion });
        if (replay(res, key, fingerprint)) return;

        let state;
        try {
            state =
                typeof sessionController.state === 'function'
                    ? await sessionController.state({ sessionId: taskId })
                    : undefined;
        } catch {
            state = undefined;
        }
        const currentVersion = typeof state?.cursor === 'number' ? state.cursor : 0;
        if (expectedVersion !== 0 && expectedVersion !== currentVersion) {
            return sendError(res, 409, 'CONFLICT', '任务已变化，请刷新后重试', {
                reason: 'VERSION_CONFLICT',
                currentVersion
            });
        }
        if (action !== 'stop') {
            // DSH 会话没有"暂停/恢复回合"的宿主能力：如实降级，不伪造成功。
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', `宿主无 ${action} 能力（当前仅支持 stop）`, {
                reason: 'UNSUPPORTED'
            });
        }
        try {
            await sessionController.cancel({ sessionId: taskId });
        } catch (error) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '取消回合失败', {
                reason: error?.code || 'UPSTREAM_ERROR'
            });
        }

        const payload = envelope(
            { taskId, action: 'stop', status: 'stopped', taskVersion: currentVersion },
            availability('ready', [], 'sessionController')
        );
        remember(key, fingerprint, 200, payload);
        return send(res, 200, payload);
    };

    return async function adapterHandler(req, res) {
        try {
            const url = new URL(req.url || '/', 'http://localhost');
            const pathname = url.pathname;

            if (pathname !== PREFIX && !pathname.startsWith(PREFIX + '/')) {
                return sendError(res, 404, 'NOT_FOUND', '未知适配层路径');
            }
            const path = pathname.slice(PREFIX.length) || '/';
            const method = req.method || 'GET';

            // 1) 设备 token 鉴权
            const token = bearer(req);
            const scope = token ? tokenScopes.get(token) : undefined;
            if (!token || !scope) {
                return sendError(res, 401, 'UNAUTHENTICATED', '缺少或无效的 Bearer 设备 token');
            }

            // 2) 版本协商
            const versionHeader = req.headers['x-contract-version'];
            if (typeof versionHeader !== 'string' || !/^\d+\.\d+$/.test(versionHeader)) {
                return sendError(res, 400, 'VALIDATION_FAILED', '缺少或格式错误的 X-Contract-Version');
            }
            if (versionHeader.split('.')[0] !== CONTRACT_MAJOR) {
                return sendError(res, 400, 'VERSION_UNSUPPORTED', 'X-Contract-Version 主版本不匹配');
            }

            // 3) 系统端点（当前唯一实现）
            if (method === 'GET' && path === '/meta') {
                const checkedAt = now();
                return send(
                    res,
                    200,
                    envelope(
                        {
                            hostId,
                            hostKind,
                            hostName,
                            dshVersion,
                            adapterVersion,
                            contract: { major: Number(CONTRACT_MAJOR), minor: Number(SCHEMA_VERSION.split('.')[1]) },
                            capabilities: capabilityTable(checkedAt, supported, writable)
                        },
                        {
                            status: 'ready',
                            reasons: [],
                            source: 'auralink-host-adapter',
                            checkedAt
                        }
                    )
                );
            }

            if (method === 'GET' && path === '/health') {
                const checkedAt = now();
                let dependencies;
                let status = 'ok';
                try {
                    dependencies = getDependencies();
                    if (!Array.isArray(dependencies)) dependencies = [];
                    if (dependencies.some((dep) => dep.status !== 'ok')) status = 'degraded';
                } catch {
                    dependencies = [];
                    status = 'degraded';
                }
                const degraded = status !== 'ok';
                return send(
                    res,
                    200,
                    envelope(
                        { status, dependencies },
                        degraded
                            ? { status: 'partial', reasons: ['UPSTREAM_ERROR'], source: 'auralink-host-adapter', checkedAt }
                            : { status: 'ready', reasons: [], source: 'auralink-host-adapter', checkedAt }
                    )
                );
            }

            // 4) 写路径（v0.3）：派活与任务动作
            if (method === 'POST' && path === '/dispatch') {
                return handleDispatch(req, res, scope);
            }
            if (method === 'POST' && /^\/tasks\/[^/]+\/messages$/.test(path)) {
                let taskId;
                try {
                    taskId = decodeURIComponent(path.slice('/tasks/'.length, -'/messages'.length));
                } catch {
                    return sendError(res, 400, 'VALIDATION_FAILED', 'taskId 编码非法');
                }
                return handleTaskMessage(req, res, scope, taskId);
            }
            if (method === 'POST' && /^\/tasks\/[^/]+\/actions$/.test(path)) {
                let taskId;
                try {
                    taskId = decodeURIComponent(path.slice('/tasks/'.length, -'/actions'.length));
                } catch {
                    return sendError(res, 400, 'VALIDATION_FAILED', 'taskId 编码非法');
                }
                return handleTaskAction(req, res, scope, taskId);
            }

            // 5) 已知但未实现的契约端点：鉴权作用域 → 503 + 原因码
            if (supported.has('tasks') && method === 'GET' && path === '/tasks') {
                return handleTasks(res, url);
            }
            if (supported.has('tasks') && method === 'GET' && /^\/tasks\/[^/]+$/.test(path)) {
                let taskId;
                try {
                    taskId = decodeURIComponent(path.slice('/tasks/'.length));
                } catch {
                    return sendError(res, 400, 'VALIDATION_FAILED', 'taskId 编码非法');
                }
                return handleTaskDetail(res, taskId);
            }

            const matched = ENDPOINTS.find((e) => e.method === method && e.regex.test(path));
            if (matched) {
                if (matched.writable && scope !== 'write') {
                    return sendError(res, 403, 'FORBIDDEN', '写操作需要 write 作用域的 token');
                }
                return sendError(
                    res,
                    503,
                    'CAPABILITY_UNAVAILABLE',
                    `适配层 v0.1 尚未实现端点 ${method} ${path}`,
                    { reason: 'UNSUPPORTED' }
                );
            }

            return sendError(res, 404, 'NOT_FOUND', `端点不存在: ${method} ${path}`);
        } catch (error) {
            return sendError(
                res,
                500,
                'INTERNAL',
                '适配层内部错误',
                undefined
            );
        }
    };
}

export const contract = {
    version: SCHEMA_VERSION,
    prefix: PREFIX,
    capabilityKeys: Object.keys(CAPABILITY_DEFS)
};

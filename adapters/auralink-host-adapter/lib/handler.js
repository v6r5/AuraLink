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
/** v0.11.2 模型选择 PUT 的受字段白名单（契约 body{scope,modelId,reasoningLevel,expectedVersion}）。 */
const MODEL_SELECTION_FIELDS = new Set(['scope', 'modelId', 'reasoningLevel', 'expectedVersion']);
/** v1.2 通知设置 PUT 受字段白名单（契约 body{categories,dnd,sound,vibration,lockscreen,expectedVersion}）。 */
const NOTIFICATION_SETTINGS_FIELDS = new Set(['categories', 'dnd', 'sound', 'vibration', 'lockscreen', 'expectedVersion']);
/** v1.2 记忆写 PUT 受字段白名单。 */
const MEMORY_PUT_FIELDS = new Set(['content', 'type', 'tags', 'expectedVersion']);
/** v1.2 记忆导入受字段白名单（契约 body{records,scope}）。 */
const MEMORY_IMPORT_FIELDS = new Set(['records', 'scope']);
/** v1.2 记忆合并 / 策略写 受字段白名单。 */
const MEMORY_MERGE_FIELDS = new Set(['absorbIds', 'expectedVersion']);
const MEMORY_POLICIES_FIELDS = new Set(['policies', 'expectedVersion']);
const TASK_ACTION_FIELDS = new Set(['action', 'expectedVersion']);
const TASK_ACTIONS = new Set(['pause', 'resume', 'stop']);
const TASK_MESSAGE_FIELDS = new Set(['text', 'mode']);
const MAX_MESSAGE_CHARS = 4000;

const APPROVAL_DECISION_FIELDS = new Set(['decision', 'reason', 'expectedVersion']);
const APPROVAL_DECISIONS = new Set(['approve', 'reject']);
const MAX_REASON_CHARS = 1000;

/** /events 内存事件流上限（超出后最早的事件被淘汰，游标落到淘汰区即 gap）。 */
const EVENT_LOG_MAX = 500;
const EVENT_LIMIT_DEFAULT = 50;
const EVENT_LIMIT_MAX = 100;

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

function capabilityTable(checkedAt, supported, writable = new Set(), unavailableReasons = new Map()) {
    const build = (defs) => {
        const table = {};
        for (const [key, def] of Object.entries(defs)) {
            const ready = supported.has(key);
            const entry = {
                status: ready ? 'ready' : 'unavailable',
                writable: ready && writable.has(key),
                source: 'auralink-host-adapter',
                reasons: ready ? [] : [unavailableReasons.get(key) || 'UNSUPPORTED'],
                checkedAt
            };
            if (def.subcapabilities) {
                entry.subcapabilities = build(def.subcapabilities);
            }
            table[key] = entry;
        }
        return table;
    };
    const table = build(CAPABILITY_DEFS);
    // 适配层先行能力（契约 v1.1 待收编）：契约 CAPABILITY_DEFS 未含的键恒发出，缺 provider 时 unavailable+NO_PROVIDER。
    for (const key of ['chats', 'feedback', 'notifications', 'knowledge', 'documents', 'plugins', 'backup', 'security']) {
        if (table[key]) continue;
        const ready = supported.has(key);
        table[key] = {
            status: ready ? 'ready' : 'unavailable',
            writable: ready && writable.has(key),
            source: 'auralink-host-adapter',
            reasons: ready ? [] : [unavailableReasons.get(key) || 'NO_PROVIDER'],
            checkedAt,
            adapterFirst: true
        };
    }
    return table;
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
    const requestLogger = typeof options.logger === 'function' ? options.logger : null;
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
    // 审批提供方由宿主注入；未注入时能力恒 unavailable + NO_PROVIDER（不画假队列）。
    const approvalProvider =
        services.approvalProvider &&
        typeof services.approvalProvider.list === 'function' &&
        typeof services.approvalProvider.get === 'function' &&
        typeof services.approvalProvider.decide === 'function'
            ? services.approvalProvider
            : null;
    // 只读投影提供方：约定只需有 get()；类型不符视为未注入。
    const pickReadonlyProvider = (provider) =>
        provider && typeof provider.get === 'function' ? provider : null;
    const memoryProvider = pickReadonlyProvider(services.memoryProvider);
    const personaProvider = pickReadonlyProvider(services.personaProvider);
    const emotionProvider = pickReadonlyProvider(services.emotionProvider);
    // v0.11.2：模型与用量只读投影；model-selection 需要 get + put 才算注入。
    const providersProvider = pickReadonlyProvider(services.providersProvider);
    const modelsProvider = pickReadonlyProvider(services.modelsProvider);
    const usageProvider = pickReadonlyProvider(services.usageProvider);
    // v0.13：智能体 / 项目只读投影
    const agentsProvider = pickReadonlyProvider(services.agentsProvider);
    const projectsProvider = pickReadonlyProvider(services.projectsProvider);
    // v0.13：只读监控面板
    const maintenanceProvider = pickReadonlyProvider(services.maintenanceProvider);
    // v0.15：对话只读（适配层先行，待契约 v1.1 收编）
    const chatsProvider = pickReadonlyProvider(services.chatsProvider);
    // v0.17：反馈/工单只读（适配层先行，待契约 v1.1 收编）
    const feedbackProvider = pickReadonlyProvider(services.feedbackProvider);
    // v0.18：通知只读（适配层先行）
    const notificationsProvider = pickReadonlyProvider(services.notificationsProvider);
    // v0.19：知识库只读（适配层先行）
    const knowledgeProvider = pickReadonlyProvider(services.knowledgeProvider);
    // v0.20：插件只读（适配层先行）
    const pluginsProvider = pickReadonlyProvider(services.pluginsProvider);
    // v0.21：备份只读（适配层先行）
    const backupProvider = pickReadonlyProvider(services.backupProvider);
    // v0.22：安全只读（适配层先行）
    const securityProvider = pickReadonlyProvider(services.securityProvider);
    // v0.27：资料库只读（契约已有 /library/items，直接连线）
    const libraryProvider = pickReadonlyProvider(services.libraryProvider);
    // v1.2 通知设置：GET 读 / PUT 写（需 get + put）
    // v1.2 记忆写入（PUT /memories/{id}）
    const memoryImportProvider =
        services.memoryImportProvider && typeof services.memoryImportProvider.import === 'function'
            ? services.memoryImportProvider
            : null;
    // v1.4 dsh-api 转发（非契约路由；缺 provider 显式 503）
    const dshApiProvider = services.dshApiProvider && typeof services.dshApiProvider.call === 'function'
        ? services.dshApiProvider
        : null;
    const memoryWriteProvider =
        services.memoryWriteProvider && typeof services.memoryWriteProvider.put === 'function'
            ? services.memoryWriteProvider
            : null;
    const memoryMergeProvider =
        services.memoryMergeProvider && typeof services.memoryMergeProvider.merge === 'function'
            ? services.memoryMergeProvider
            : null;
    const memoryPoliciesProvider =
        services.memoryPoliciesProvider &&
        typeof services.memoryPoliciesProvider.get === 'function' &&
        typeof services.memoryPoliciesProvider.put === 'function'
            ? services.memoryPoliciesProvider
            : null;
    const notificationSettingsProvider =
        services.notificationSettingsProvider &&
        typeof services.notificationSettingsProvider.get === 'function' &&
        typeof services.notificationSettingsProvider.put === 'function'
            ? services.notificationSettingsProvider
            : null;
    // v1.3 PR 审核（只读 + 评论）：宿主提供 pullRequestsProvider 才声明可用；
    // 缺 provider 时能力标 NO_PROVIDER，端点为 503，不伪造数据。
    const pullRequestsProvider =
        services.pullRequestsProvider &&
        typeof services.pullRequestsProvider.list === 'function' &&
        typeof services.pullRequestsProvider.get === 'function' &&
        typeof services.pullRequestsProvider.diff === 'function' &&
        typeof services.pullRequestsProvider.comments === 'function'
            ? services.pullRequestsProvider
            : null;
    // v0.24：详情只读（项目 / 智能体）与知识库文档列表（适配层先行）
    const projectProvider = pickReadonlyProvider(services.projectProvider);
    const agentProvider = pickReadonlyProvider(services.agentProvider);
    const feedbackCreateProvider = services.feedbackProvider && typeof services.feedbackProvider.create === 'function' ? services.feedbackProvider : null;
    // v0.17 附件上传 / 诊断导出（adapter-first）
    const feedbackAttachProvider = services.feedbackProvider && typeof services.feedbackProvider.attach === 'function' ? services.feedbackProvider : null;
    const feedbackCommentProvider = services.feedbackProvider && typeof services.feedbackProvider.addComment === 'function' ? services.feedbackProvider : null;
    const diagnosticsProvider = services.diagnosticsProvider && typeof services.diagnosticsProvider.export === 'function' ? services.diagnosticsProvider : null;
    // v0.13 files：宿主声明允许根（供 App 知道可列哪些根；无则空数组，不伪造）
    const filesProvider = services.filesProvider && typeof services.filesProvider.list === 'function'
        ? services.filesProvider
        : null;
    const filesRoots = (filesProvider && typeof filesProvider.roots === 'function' && Array.isArray(filesProvider.roots()))
        ? filesProvider.roots()
        : (Array.isArray(options.filesRoots) ? options.filesRoots : []);
    const modelSelectionProvider =
        services.modelSelectionProvider &&
        typeof services.modelSelectionProvider.get === 'function' &&
        typeof services.modelSelectionProvider.put === 'function'
            ? services.modelSelectionProvider
            : null;

    const supported = new Set();
    const writable = new Set();
    const unavailableReasons = new Map();
    if (sessionQuery) {
        supported.add('tasks');
        // 事件流由会话快照差分推导，因此与 tasks 同源可用。
        supported.add('events');
    }
    if (sessionController) {
        supported.add('dispatch');
        writable.add('dispatch');
        // 任务动作（停止 = 取消当前回合）是 tasks 能力的写侧。
        writable.add('tasks');
    }
    if (approvalProvider) {
        supported.add('approvals');
        writable.add('approvals');
    } else {
        unavailableReasons.set('approvals', 'NO_PROVIDER');
    }
    for (const [key, provider] of [
        ['memory', memoryProvider],
        ['persona', personaProvider],
        ['emotion', emotionProvider],
        ['providers', providersProvider],
        ['models', modelsProvider],
        ['usage', usageProvider],
        ['agents', agentsProvider],
        ['projects', projectsProvider],
        ['maintenance', maintenanceProvider]
        ,['chats', chatsProvider]
        ,['feedback', feedbackProvider]
        ,['notifications', notificationsProvider]
        ,['knowledge', knowledgeProvider]
        ,['plugins', pluginsProvider]
        ,['backup', backupProvider]
        ,['security', securityProvider]
        ,['library', libraryProvider]
    ]) {
        if (provider) {
            supported.add(key);
        } else {
            unavailableReasons.set(key, 'NO_PROVIDER');
        }
    }
    if (memoryImportProvider) {
        supported.add('memory-write');
        writable.add('memory-write');
    } else {
        unavailableReasons.set('memory-write', 'NO_PROVIDER');
    }
    if (memoryWriteProvider || memoryMergeProvider || memoryPoliciesProvider) {
        supported.add('memory-write');
        writable.add('memory-write');
    } else {
        unavailableReasons.set('memory-write', 'NO_PROVIDER');
    }
    if (notificationSettingsProvider) {
        supported.add('notification-settings');
        writable.add('notification-settings');
    } else {
        unavailableReasons.set('notification-settings', 'NO_PROVIDER');
    }
    // 契约 v1.3 的 PR 审核能力：本适配层尚无 git/PR 数据源，恒声明 NO_PROVIDER，
    // 不伪造可用（客户端据此置灰并显示原因）。
    if (pullRequestsProvider) {
        supported.add('pull-requests');
        writable.add('pull-requests');
    } else {
        unavailableReasons.set('pull-requests', 'NO_PROVIDER');
    }
    if (knowledgeProvider && typeof knowledgeProvider.listDocuments === 'function') {
        supported.add('documents');
    } else {
        unavailableReasons.set('documents', 'NO_PROVIDER');
    }
    if (modelSelectionProvider) {
        supported.add('model-selection');
        writable.add('model-selection');
    } else {
        unavailableReasons.set('model-selection', 'NO_PROVIDER');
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

    const FEEDBACK_FIELDS = new Set(['type', 'title', 'description', 'severity', 'steps']);
    const handleFeedbackCreate = async (req, res, scope) => {
        if (rejectScope(res, scope)) return;
        if (!feedbackCreateProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主未接入反馈提供方', { reason: 'NO_PROVIDER' });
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
        const unknown = Object.keys(body).find((field) => !FEEDBACK_FIELDS.has(field));
        if (unknown) {
            return sendError(res, 400, 'UNSUPPORTED_FIELD', `宿主未受理字段：${unknown}`, { field: unknown });
        }
        const type = typeof body.type === 'string' ? body.type.trim() : '';
        const title = typeof body.title === 'string' ? body.title.trim() : '';
        if (!type) return sendError(res, 400, 'VALIDATION_FAILED', 'type 必填', { reason: 'TYPE_REQUIRED' });
        if (!title) return sendError(res, 400, 'VALIDATION_FAILED', 'title 必填', { reason: 'TITLE_REQUIRED' });
        if (title.length > 200) return sendError(res, 400, 'VALIDATION_FAILED', 'title 超过 200 字', { reason: 'TITLE_TOO_LONG' });
        const description = typeof body.description === 'string' ? body.description.trim() : '';
        const severity = typeof body.severity === 'string' ? body.severity.trim() : undefined;
        const steps = typeof body.steps === 'string' ? body.steps.trim() : undefined;
        const fingerprint = fingerprintOf({ endpoint: 'POST /feedback/tickets', type, title, description, severity, steps });
        if (replay(res, key, fingerprint)) return;
        let created;
        try {
            created = await feedbackCreateProvider.create({ type, title, description, ...(severity ? { severity } : {}), ...(steps ? { steps } : {}) });
        } catch (error) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '创建反馈失败', { reason: (error && error.code) || 'UPSTREAM_ERROR' });
        }
        const id = created && firstNonEmptyString(created.id, created.ticketId);
        if (id === undefined) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '宿主未返回反馈单标识');
        }
        const status = nonEmptyString(created.status);
        const payload = envelope({ id, ...(status !== undefined ? { status } : {}) }, availability('ready', [], 'feedbackProvider'));
        remember(key, fingerprint, 201, payload);
        return send(res, 201, payload);
    };

    const normalizeFeedbackDetail = (raw) => {
        if (!isPlainObject(raw)) return null;
        const id = firstNonEmptyString(raw.id, raw.ticketId, raw.fbId);
        if (id === undefined) return null;
        const out = { id };
        for (const k of ['title', 'type', 'status', 'severity', 'description']) {
            const v = nonEmptyString(raw[k]);
            if (v !== undefined) out[k] = v;
        }
        const updatedAt = iso(raw.updatedAt ?? raw.at);
        if (updatedAt !== undefined) out.updatedAt = updatedAt;
        return out;
    };

    const handleFeedbackDetail = async (res, scope, id) => {
        if (scope !== 'read' && scope !== 'write') {
            return sendError(res, 403, 'FORBIDDEN', '作用域不足');
        }
        if (!feedbackProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有反馈提供方', { reason: 'NO_PROVIDER' });
        }
        let raw;
        try {
            raw = await feedbackProvider.get(id);
        } catch (error) {
            const code = error && error.code;
            if (code === 'NOT_FOUND') return sendError(res, 404, 'NOT_FOUND', '反馈单不存在');
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '读取反馈详情失败', { reason: code || 'UPSTREAM_ERROR' });
        }
        const normalized = normalizeFeedbackDetail(raw);
        if (!normalized) {
            return sendError(res, 404, 'NOT_FOUND', '反馈单不存在');
        }
        return send(res, 200, envelope(normalized, availability('ready', [], 'feedbackProvider')));
    };

    const normalizeKnowledgeDetail = (raw) => {
        if (!isPlainObject(raw)) return null;
        const id = firstNonEmptyString(raw.id, raw.kbId);
        if (id === undefined) return null;
        const out = { id };
        const name = nonEmptyString(raw.name);
        if (name !== undefined) out.name = name;
        const desc = nonEmptyString(raw.description);
        if (desc !== undefined) out.description = desc;
        if (typeof raw.documents === 'number') out.documents = raw.documents;
        if (typeof raw.chunks === 'number') out.chunks = raw.chunks;
        const updatedAt = iso(raw.updatedAt ?? raw.at);
        if (updatedAt !== undefined) out.updatedAt = updatedAt;
        return out;
    };

    const handleKnowledgeDetail = async (res, scope, id) => {
        if (scope !== 'read' && scope !== 'write') return sendError(res, 403, 'FORBIDDEN', '作用域不足');
        if (!knowledgeProvider) return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有知识库提供方', { reason: 'NO_PROVIDER' });
        let raw;
        try { raw = await knowledgeProvider.get(id); }
        catch (error) { const c = error && error.code; if (c === 'NOT_FOUND') return sendError(res, 404, 'NOT_FOUND', '知识库不存在'); return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '读取知识库详情失败', { reason: c || 'UPSTREAM_ERROR' }); }
        const normalized = normalizeKnowledgeDetail(raw);
        if (!normalized) return sendError(res, 404, 'NOT_FOUND', '知识库不存在');
        return send(res, 200, envelope(normalized, availability('ready', [], 'knowledgeProvider')));
    };

    // v0.24：知识库文档列表 / 项目详情 / 智能体详情（只读，适配层先行）
    const normalizeKnowledgeDocuments = (raw) => {
        const list = pickList(raw);
        if (!list) return null;
        const items = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const id = firstNonEmptyString(item.id, item.documentId, item.docId);
            if (id === undefined) continue;
            const one = { id };
            const name = firstNonEmptyString(item.name, item.title);
            if (name !== undefined) one.name = name;
            if (typeof item.size === 'number' && Number.isFinite(item.size)) one.size = item.size;
            const status = nonEmptyString(item.status);
            if (status !== undefined) one.status = status;
            items.push(one);
        }
        return { items };
    };

    const normalizeProjectDetail = (raw) => {
        if (!isPlainObject(raw)) return null;
        const id = firstNonEmptyString(raw.id, raw.projectId);
        if (id === undefined) return null;
        const one = { id };
        const name = nonEmptyString(raw.name);
        if (name !== undefined) one.name = name;
        const status = nonEmptyString(raw.status);
        if (status !== undefined) one.status = status;
        const description = nonEmptyString(raw.description);
        if (description !== undefined) one.description = description;
        return one;
    };

    const normalizeAgentDetail = (raw) => {
        if (!isPlainObject(raw)) return null;
        const id = firstNonEmptyString(raw.id, raw.agentId);
        if (id === undefined) return null;
        const one = { id };
        const name = nonEmptyString(raw.name);
        if (name !== undefined) one.name = name;
        const status = nonEmptyString(raw.status);
        if (status !== undefined) one.status = status;
        const model = firstNonEmptyString(raw.model, raw.modelId);
        if (model !== undefined) one.model = model;
        const currentTaskId = firstNonEmptyString(raw.currentTaskId, raw.taskId);
        if (currentTaskId !== undefined) one.currentTaskId = currentTaskId;
        return one;
    };

    const handleKnowledgeDocuments = async (res, scope, id) => {
        if (scope !== 'read' && scope !== 'write') return sendError(res, 403, 'FORBIDDEN', '作用域不足');
        if (!knowledgeProvider || typeof knowledgeProvider.listDocuments !== 'function') {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有知识库文档提供方', { reason: 'NO_PROVIDER' });
        }
        let raw;
        try { raw = await knowledgeProvider.listDocuments(id); }
        catch (error) { const c = error && error.code; if (c === 'NOT_FOUND') return sendError(res, 404, 'NOT_FOUND', '知识库不存在'); return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '读取知识库文档失败', { reason: c || 'UPSTREAM_ERROR' }); }
        const normalized = normalizeKnowledgeDocuments(raw);
        if (!normalized) return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '知识库文档提供方返回的数据不合法');
        return send(res, 200, envelope(normalized, availability('ready', [], 'knowledgeProvider')));
    };

    const handleProjectDetail = async (res, scope, id) => {
        if (scope !== 'read' && scope !== 'write') return sendError(res, 403, 'FORBIDDEN', '作用域不足');
        if (!projectProvider) return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有项目详情提供方', { reason: 'NO_PROVIDER' });
        let raw;
        try { raw = await projectProvider.get(id); }
        catch (error) { const c = error && error.code; if (c === 'NOT_FOUND') return sendError(res, 404, 'NOT_FOUND', '项目不存在'); return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '读取项目详情失败', { reason: c || 'UPSTREAM_ERROR' }); }
        const normalized = normalizeProjectDetail(raw);
        if (!normalized) return sendError(res, 404, 'NOT_FOUND', '项目不存在');
        return send(res, 200, envelope(normalized, availability('ready', [], 'projectProvider')));
    };

    const handleAgentDetail = async (res, scope, id) => {
        if (scope !== 'read' && scope !== 'write') return sendError(res, 403, 'FORBIDDEN', '作用域不足');
        if (!agentProvider) return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有智能体详情提供方', { reason: 'NO_PROVIDER' });
        let raw;
        try { raw = await agentProvider.get(id); }
        catch (error) { const c = error && error.code; if (c === 'NOT_FOUND') return sendError(res, 404, 'NOT_FOUND', '智能体不存在'); return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '读取智能体详情失败', { reason: c || 'UPSTREAM_ERROR' }); }
        const normalized = normalizeAgentDetail(raw);
        if (!normalized) return sendError(res, 404, 'NOT_FOUND', '智能体不存在');
        return send(res, 200, envelope(normalized, availability('ready', [], 'agentProvider')));
    };

    const handleFeedbackAttach = async (req, res, scope) => {
        if (rejectScope(res, scope)) return;
        if (!feedbackAttachProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主未接入反馈附件提供方', { reason: 'NO_PROVIDER' });
        }
        const key = requireIdempotency(req, res);
        if (!key) return;
        let body;
        try { body = await readJsonBody(req); }
        catch (error) { return sendError(res, 400, 'VALIDATION_FAILED', error.message, { reason: error.code === 'TOO_LARGE' ? 'BODY_TOO_LARGE' : 'INVALID_BODY' }); }
        const ticketId = typeof body.ticketId === 'string' ? body.ticketId.trim() : '';
        const fileName = typeof body.fileName === 'string' ? body.fileName.trim() : '';
        const size = typeof body.size === 'number' ? body.size : -1;
        const sha256 = typeof body.sha256 === 'string' ? body.sha256.trim() : '';
        if (!ticketId) return sendError(res, 400, 'VALIDATION_FAILED', 'ticketId 必填', { reason: 'TICKET_REQUIRED' });
        if (!fileName) return sendError(res, 400, 'VALIDATION_FAILED', 'fileName 必填', { reason: 'FILE_NAME_REQUIRED' });
        if (!(size > 0)) return sendError(res, 400, 'VALIDATION_FAILED', 'size 必须为正', { reason: 'SIZE_INVALID' });
        if (sha256.length !== 64) return sendError(res, 400, 'VALIDATION_FAILED', 'sha256 必须 64 位', { reason: 'SHA256_INVALID' });
        const fingerprint = fingerprintOf({ endpoint: 'POST /feedback/attachments', ticketId, fileName, size, sha256 });
        if (replay(res, key, fingerprint)) return;
        let created;
        try { created = await feedbackAttachProvider.attach({ ticketId, fileName, size, sha256 }); }
        catch (error) { return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '上传附件失败', { reason: (error && error.code) || 'UPSTREAM_ERROR' }); }
        const attachmentId = created && firstNonEmptyString(created.attachmentId, created.id);
        if (attachmentId === undefined) return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '宿主未返回附件标识');
        const payload = envelope({ attachmentId }, availability('ready', [], 'feedbackProvider'));
        remember(key, fingerprint, 201, payload);
        return send(res, 201, payload);
    };

    const handleFeedbackComment = async (req, res, scope, ticketId) => {
        if (rejectScope(res, scope)) return;
        if (!feedbackCommentProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主未接入反馈评论提供方', { reason: 'NO_PROVIDER' });
        }
        const key = requireIdempotency(req, res);
        if (!key) return;
        let body;
        try { body = await readJsonBody(req); }
        catch (error) { return sendError(res, 400, 'VALIDATION_FAILED', error.message, { reason: error.code === 'TOO_LARGE' ? 'BODY_TOO_LARGE' : 'INVALID_BODY' }); }
        const text = typeof body.text === 'string' ? body.text.trim() : '';
        if (!text) return sendError(res, 400, 'VALIDATION_FAILED', 'text 必填', { reason: 'TEXT_REQUIRED' });
        if (text.length > 2000) return sendError(res, 400, 'VALIDATION_FAILED', 'text 超过 2000 字', { reason: 'TEXT_TOO_LONG' });
        const fingerprint = fingerprintOf({ endpoint: 'POST /feedback/comments', ticketId, text });
        if (replay(res, key, fingerprint)) return;
        let created;
        try { created = await feedbackCommentProvider.addComment({ ticketId, text }); }
        catch (error) {
            const code = error && error.code;
            if (code === 'NOT_FOUND') return sendError(res, 404, 'NOT_FOUND', '反馈单不存在');
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '追加评论失败', { reason: code || 'UPSTREAM_ERROR' });
        }
        const commentId = created && firstNonEmptyString(created.commentId, created.id);
        if (commentId === undefined) return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '宿主未返回评论标识');
        const payload = envelope({ commentId }, availability('ready', [], 'feedbackProvider'));
        remember(key, fingerprint, 201, payload);
        return send(res, 201, payload);
    };

    const handleDiagnosticsExport = async (req, res, scope) => {
        if (rejectScope(res, scope)) return;
        if (!diagnosticsProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主未接入诊断导出提供方', { reason: 'NO_PROVIDER' });
        }
        const key = requireIdempotency(req, res);
        if (!key) return;
        let body;
        try { body = await readJsonBody(req); }
        catch (error) { return sendError(res, 400, 'VALIDATION_FAILED', error.message, { reason: error.code === 'TOO_LARGE' ? 'BODY_TOO_LARGE' : 'INVALID_BODY' }); }
        const expScope = typeof body.scope === 'string' ? body.scope.trim() : '';
        if (!expScope) return sendError(res, 400, 'VALIDATION_FAILED', 'scope 必填', { reason: 'SCOPE_REQUIRED' });
        const fingerprint = fingerprintOf({ endpoint: 'POST /diagnostics/export', scope: expScope });
        if (replay(res, key, fingerprint)) return;
        let created;
        try { created = await diagnosticsProvider.export({ scope: expScope }); }
        catch (error) { return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '导出诊断失败', { reason: (error && error.code) || 'UPSTREAM_ERROR' }); }
        const exportId = created && firstNonEmptyString(created.exportId, created.id);
        if (exportId === undefined) return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '宿主未返回导出标识');
        const status = nonEmptyString(created.status);
        const payload = envelope({ exportId, ...(status !== undefined ? { status } : {}) }, availability('ready', [], 'diagnosticsProvider'));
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

    // ---------- 事件流：会话快照差分（GET /events） ----------
    const eventLog = [];
    let eventSeq = 0;
    let eventDroppedThrough = 0;
    let eventBaseline = null;

    const recordEvent = (type, payload) => {
        eventSeq += 1;
        eventLog.push({ id: `ev-${eventSeq}`, seq: eventSeq, type, at: now(), payload });
        while (eventLog.length > EVENT_LOG_MAX) {
            const dropped = eventLog.shift();
            eventDroppedThrough = dropped.seq;
        }
    };

    /**
     * 把当前会话列表与上一次快照对比，产出 created/updated/removed 事件。
     * 首次调用只建基线：存量任务不当作「新事件」刷屏（客户端本来先从 /tasks 取全量）。
     */
    const syncEvents = async () => {
        const records = await sessionQuery.listSessions();
        const next = new Map();
        for (const record of records || []) {
            const id = record?.header?.id;
            if (typeof id === 'string' && id) next.set(id, sessionStatus(record));
        }
        if (eventBaseline === null) {
            eventBaseline = next;
            return;
        }
        for (const [id, status] of next) {
            const previous = eventBaseline.get(id);
            if (previous === undefined) {
                recordEvent('task.created', { taskId: id, status });
            } else if (previous !== status) {
                recordEvent('task.updated', { taskId: id, status, previousStatus: previous });
            }
        }
        for (const id of eventBaseline.keys()) {
            if (!next.has(id)) recordEvent('task.removed', { taskId: id });
        }
        eventBaseline = next;
    };

    const handleEvents = async (res, url) => {
        if (!sessionQuery) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主未接入会话查询，无法提供事件流', {
                reason: 'UNSUPPORTED'
            });
        }
        const query = url.searchParams;
        let limit = EVENT_LIMIT_DEFAULT;
        const limitRaw = query.get('limit');
        if (limitRaw !== null) {
            if (!/^\d+$/.test(limitRaw) || Number(limitRaw) < 1) {
                return sendError(res, 400, 'VALIDATION_FAILED', 'limit 必须是正整数', { reason: 'INVALID_LIMIT' });
            }
            limit = Math.min(Number(limitRaw), EVENT_LIMIT_MAX);
        }
        const cursorRaw = query.get('cursor');
        let from = 0;
        if (cursorRaw !== null) {
            const match = /^ev:(\d+)$/.exec(cursorRaw);
            if (!match) {
                return sendError(res, 400, 'VALIDATION_FAILED', '游标非法或已过期', { reason: 'INVALID_CURSOR' });
            }
            from = Number(match[1]);
        }
        try {
            await syncEvents();
        } catch (error) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '读取宿主会话失败', {
                reason: error?.code || 'UPSTREAM_ERROR'
            });
        }

        let gap = false;
        if (cursorRaw === null) {
            // 首次调用：基线刚建立，没有增量可给。
            from = eventSeq;
        } else if (from < eventDroppedThrough || from > eventSeq) {
            // 游标落在已淘汰区间，或适配层重启后 seq 归零：都按断档处理，让客户端全量重取。
            gap = true;
            from = eventDroppedThrough;
        }
        const pending = eventLog.filter((event) => event.seq > from).slice(0, limit);
        const lastSeq = pending.length > 0 ? pending[pending.length - 1].seq : Math.max(from, eventDroppedThrough);
        const events = pending.map(({ seq, ...rest }) => rest);
        return send(
            res,
            200,
            envelope({ events, nextCursor: `ev:${lastSeq}`, gap }, availability('ready', [], 'sessionQuery'))
        );
    };

    // ---------- 审批队列与决定（GET/POST /approvals*） ----------
    const noProvider = (res) =>
        sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有审批提供方', { reason: 'NO_PROVIDER' });

    /** 只保留契约里确实定义过的字段，避免把宿主内部结构透给 App。 */
    const normalizeApproval = (raw) => {
        if (!raw || typeof raw !== 'object') return null;
        if (typeof raw.id !== 'string' || !raw.id) return null;
        const version = Number(raw.version);
        if (!Number.isInteger(version) || version < 0) return null;
        const approval = {
            id: raw.id,
            status: typeof raw.status === 'string' && raw.status ? raw.status : 'pending',
            version
        };
        for (const field of ['taskId', 'title', 'subject', 'requestedBy', 'summary']) {
            if (typeof raw[field] === 'string' && raw[field]) approval[field] = raw[field];
        }
        for (const field of ['createdAt', 'updatedAt', 'expiresAt']) {
            const value = iso(raw[field]);
            if (value) approval[field] = value;
        }
        if (typeof raw.decision === 'string' && raw.decision) approval.decision = raw.decision;
        if (typeof raw.reason === 'string' && raw.reason) approval.reason = raw.reason;
        return approval;
    };

    const handleApprovals = async (res) => {
        if (!approvalProvider) return noProvider(res);
        let items;
        try {
            items = await approvalProvider.list();
        } catch (error) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '读取审批队列失败', {
                reason: error?.code || 'UPSTREAM_ERROR'
            });
        }
        const normalized = (Array.isArray(items) ? items : []).map(normalizeApproval).filter(Boolean);
        return send(res, 200, envelope({ items: normalized }, availability('ready', [], 'approvalProvider')));
    };

    const handleApprovalDetail = async (res, approvalId) => {
        if (!approvalProvider) return noProvider(res);
        let raw;
        try {
            raw = await approvalProvider.get(approvalId);
        } catch (error) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '读取审批失败', {
                reason: error?.code || 'UPSTREAM_ERROR'
            });
        }
        if (!raw) return sendError(res, 404, 'NOT_FOUND', '审批不存在');
        const approval = normalizeApproval(raw);
        if (!approval) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '审批提供方返回的数据缺 id/version');
        }
        return send(res, 200, envelope({ approval }, availability('ready', [], 'approvalProvider')));
    };

    const handleApprovalDecision = async (req, res, scope, approvalId) => {
        if (rejectScope(res, scope)) return;
        if (!approvalProvider) return noProvider(res);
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
        const unknown = Object.keys(body).find((field) => !APPROVAL_DECISION_FIELDS.has(field));
        if (unknown) {
            return sendError(res, 400, 'UNSUPPORTED_FIELD', `宿主未受理字段：${unknown}`, { field: unknown });
        }
        const decision = body.decision;
        if (!APPROVAL_DECISIONS.has(decision)) {
            return sendError(res, 400, 'VALIDATION_FAILED', 'decision 必须是 approve|reject', {
                reason: 'INVALID_DECISION'
            });
        }
        const expectedVersion = body.expectedVersion;
        if (!Number.isInteger(expectedVersion) || expectedVersion < 0) {
            return sendError(res, 400, 'VALIDATION_FAILED', '缺少或非法的 expectedVersion', {
                reason: 'EXPECTED_VERSION_REQUIRED'
            });
        }
        const reason = typeof body.reason === 'string' ? body.reason.trim() : '';
        if (decision === 'reject' && !reason) {
            return sendError(res, 400, 'VALIDATION_FAILED', 'reject 必须填写 reason', { reason: 'REASON_REQUIRED' });
        }
        if (reason.length > MAX_REASON_CHARS) {
            return sendError(res, 400, 'VALIDATION_FAILED', `reason 超过 ${MAX_REASON_CHARS} 字`, {
                reason: 'REASON_TOO_LONG'
            });
        }

        const fingerprint = fingerprintOf({
            endpoint: 'POST /approvals/decision',
            approvalId,
            decision,
            reason,
            expectedVersion
        });
        if (replay(res, key, fingerprint)) return;

        let current;
        try {
            current = await approvalProvider.get(approvalId);
        } catch (error) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '读取审批失败', {
                reason: error?.code || 'UPSTREAM_ERROR'
            });
        }
        if (!current) return sendError(res, 404, 'NOT_FOUND', '审批不存在');
        const approval = normalizeApproval(current);
        if (!approval) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '审批提供方返回的数据缺 id/version');
        }
        if (approval.version !== expectedVersion) {
            return sendError(res, 409, 'CONFLICT', '审批已变化，请刷新后重试', {
                reason: 'VERSION_CONFLICT',
                currentVersion: approval.version
            });
        }
        if (approval.status !== 'pending') {
            return sendError(res, 409, 'CONFLICT', '审批已结束，不能再做决定', {
                reason: 'ACTION_NOT_ALLOWED',
                status: approval.status
            });
        }

        let decided;
        try {
            decided = await approvalProvider.decide(approvalId, {
                decision,
                expectedVersion,
                ...(reason ? { reason } : {})
            });
        } catch (error) {
            if (error?.code === 'VERSION_CONFLICT') {
                return sendError(res, 409, 'CONFLICT', '审批已变化，请刷新后重试', {
                    reason: 'VERSION_CONFLICT',
                    currentVersion: error.currentVersion
                });
            }
            if (error?.code === 'ACTION_NOT_ALLOWED') {
                return sendError(res, 409, 'CONFLICT', '审批已结束，不能再做决定', { reason: 'ACTION_NOT_ALLOWED' });
            }
            if (error?.code === 'NOT_FOUND') {
                return sendError(res, 404, 'NOT_FOUND', '审批不存在');
            }
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '审批决定未被受理', {
                reason: error?.code || 'UPSTREAM_ERROR'
            });
        }
        const updated = normalizeApproval(decided);
        if (!updated) {
            // 宿主没回可信状态就不写回执，让客户端重试/刷新而不是显示假成功。
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '审批提供方未返回可用的审批状态');
        }
        const payload = envelope(
            { approvalId, decision, status: updated.status, approvalVersion: updated.version },
            availability('ready', [], 'approvalProvider')
        );
        remember(key, fingerprint, 200, payload);
        return send(res, 200, payload);
    };

    // ---------- 只读投影：记忆 / 人格 / 情绪（GET /memory /persona /emotion） ----------
    const nonEmptyString = (value) =>
        typeof value === 'string' && value.trim() !== '' ? value : undefined;

    const firstNonEmptyString = (...values) => {
        for (const value of values) {
            const found = nonEmptyString(value);
            if (found !== undefined) return found;
        }
        return undefined;
    };

    const uniqueStrings = (values) => {
        const out = [];
        for (const value of values) {
            const found = nonEmptyString(value);
            if (found !== undefined && !out.includes(found)) out.push(found);
        }
        return out;
    };

    const isPlainObject = (value) =>
        Boolean(value) && typeof value === 'object' && !Array.isArray(value);

    const normalizeMemoryItem = (raw) => {
        if (!isPlainObject(raw)) return null;
        const text = firstNonEmptyString(raw.text, raw.content, raw.summary, raw.title);
        if (text === undefined) return null;
        const item = { text };
        const id = nonEmptyString(raw.id);
        if (id !== undefined) item.id = id;
        const kind = firstNonEmptyString(raw.kind, raw.type);
        if (kind !== undefined) item.kind = kind;
        const at = iso(raw.at) ?? iso(raw.createdAt) ?? iso(raw.updatedAt);
        if (at !== undefined) item.at = at;
        if (Array.isArray(raw.tags)) {
            const tags = uniqueStrings(raw.tags);
            if (tags.length > 0) item.tags = tags;
        }
        const scope = nonEmptyString(raw.scope);
        if (scope !== undefined) item.scope = scope;
        return item;
    };

    const normalizeMemory = (raw) => {
        if (!isPlainObject(raw)) return null;
        const hasSummary = typeof raw.summary === 'string';
        const hasItems = Array.isArray(raw.items);
        if (!hasSummary && !hasItems) return null;
        const memory = { summary: hasSummary ? raw.summary : '' };
        if (hasItems) {
            memory.items = raw.items.map(normalizeMemoryItem).filter(Boolean);
        }
        return memory;
    };

    const normalizePersona = (raw) => {
        if (!isPlainObject(raw)) return null;
        const persona = {};
        const name = firstNonEmptyString(raw.name, raw.displayName, raw.title);
        if (name !== undefined) persona.name = name;
        const summary = firstNonEmptyString(raw.summary, raw.description, raw.persona);
        if (summary !== undefined) persona.summary = summary;
        if (Array.isArray(raw.traits)) persona.traits = uniqueStrings(raw.traits);
        return persona;
    };

    const normalizeEmotion = (raw) => {
        if (!isPlainObject(raw)) return null;
        const mood = firstNonEmptyString(raw.mood, raw.emotion, raw.state);
        if (mood === undefined) return null;
        const emotion = { mood };
        if (typeof raw.intensity === 'number' && Number.isFinite(raw.intensity)) {
            emotion.intensity = raw.intensity;
        }
        const updatedAt = iso(raw.updatedAt) ?? iso(raw.at);
        if (updatedAt !== undefined) emotion.updatedAt = updatedAt;
        const reason = nonEmptyString(raw.reason);
        if (reason !== undefined) emotion.reason = reason;
        return emotion;
    };

    // v0.11.2 归一化：只保留契约字段，缺必填即判非法（不伪造）。
    const pickList = (raw) => (Array.isArray(raw) ? raw : Array.isArray(raw && raw.items) ? raw.items : null);

    const normalizeProviders = (raw) => {
        const list = pickList(raw);
        if (!list) return null;
        const items = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const name = nonEmptyString(item.name);
            if (name === undefined) continue;
            const one = { name };
            const status = nonEmptyString(item.status);
            if (status !== undefined) one.status = status;
            const kind = nonEmptyString(item.kind);
            if (kind !== undefined) one.kind = kind;
            const detail = nonEmptyString(item.detail);
            if (detail !== undefined) one.detail = detail;
            items.push(one);
        }
        return items.length > 0 ? { items } : null;
    };

    const normalizeModels = (raw) => {
        const list = pickList(raw);
        if (!list) return null;
        const items = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const id = firstNonEmptyString(item.id, item.modelId, item.name);
            if (id === undefined) continue;
            const one = { id };
            const name = nonEmptyString(item.name);
            if (name !== undefined) one.name = name;
            if (typeof item.available === 'boolean') one.available = item.available;
            if (typeof item.free === 'boolean') one.free = item.free;
            if (Array.isArray(item.reasoningLevels)) one.reasoningLevels = uniqueStrings(item.reasoningLevels);
            const risk = nonEmptyString(item.risk);
            if (risk !== undefined) one.risk = risk;
            items.push(one);
        }
        return items.length > 0 ? { items } : null;
    };

    const normalizeUsage = (raw) => {
        if (!isPlainObject(raw)) return null;
        const usage = {};
        const source = nonEmptyString(raw.source);
        if (source !== undefined) usage.source = source;
        const period = nonEmptyString(raw.period);
        if (period !== undefined) usage.period = period;
        if (typeof raw.used === 'number' && Number.isFinite(raw.used)) usage.used = raw.used;
        if (typeof raw.quota === 'number' && Number.isFinite(raw.quota)) usage.quota = raw.quota;
        const unit = nonEmptyString(raw.unit);
        if (unit !== undefined) usage.unit = unit;
        const updatedAt = iso(raw.updatedAt) ?? iso(raw.at);
        if (updatedAt !== undefined) usage.updatedAt = updatedAt;
        // 全是 null 说明宿主什么都没给：判非法，不当成"用了 0"。
        return Object.keys(usage).length > 0 ? usage : null;
    };

    const normalizeAgents = (raw) => {
        const list = pickList(raw);
        if (!list) return null;
        const items = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const id = firstNonEmptyString(item.id, item.agentId);
            if (id === undefined) continue;
            const one = { id };
            const name = nonEmptyString(item.name);
            if (name !== undefined) one.name = name;
            const status = nonEmptyString(item.status);
            if (status !== undefined) one.status = status;
            const model = firstNonEmptyString(item.model, item.modelId);
            if (model !== undefined) one.model = model;
            const currentTaskId = firstNonEmptyString(item.currentTaskId, item.taskId);
            if (currentTaskId !== undefined) one.currentTaskId = currentTaskId;
            items.push(one);
        }
        return items.length > 0 ? { items } : null;
    };

    const normalizeProjects = (raw) => {
        const list = pickList(raw);
        if (!list) return null;
        const items = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const id = firstNonEmptyString(item.id, item.projectId);
            if (id === undefined) continue;
            const one = { id };
            const name = nonEmptyString(item.name);
            if (name !== undefined) one.name = name;
            const status = nonEmptyString(item.status);
            if (status !== undefined) one.status = status;
            const updatedAt = iso(item.updatedAt);
            if (updatedAt !== undefined) one.updatedAt = updatedAt;
            items.push(one);
        }
        return items.length > 0 ? { items } : null;
    };

    const normalizeMaintenance = (raw) => {
        if (!isPlainObject(raw)) return null;
        const out = {};
        const health =
            nonEmptyString(raw.health) ??
            (isPlainObject(raw.health) ? nonEmptyString(raw.health.status) : undefined);
        if (health !== undefined) out.health = health;
        const svcRaw = Array.isArray(raw.services)
            ? raw.services
            : isPlainObject(raw.services)
                ? Object.entries(raw.services).map(([k, v]) =>
                    isPlainObject(v) ? { name: k, ...v } : { name: k, status: String(v) })
                : null;
        if (svcRaw) {
            const services = [];
            for (const s of svcRaw) {
                if (!isPlainObject(s)) continue;
                const name = firstNonEmptyString(s.name, s.id);
                if (name === undefined) continue;
                const one = { name };
                const status = nonEmptyString(s.status);
                if (status !== undefined) one.status = status;
                const detail = nonEmptyString(s.detail);
                if (detail !== undefined) one.detail = detail;
                services.push(one);
            }
            if (services.length > 0) out.services = services;
        }
        const maint = isPlainObject(raw.maintenance) ? raw.maintenance : null;
        let backups;
        if (maint && Array.isArray(maint.backups)) backups = maint.backups.length;
        else if (Array.isArray(raw.backups)) backups = raw.backups.length;
        else if (maint && typeof maint.backups === 'number') backups = maint.backups;
        if (backups !== undefined) out.backups = backups;
        const updatedAt = iso(raw.updatedAt ?? (maint ? maint.updatedAt : undefined));
        if (updatedAt !== undefined) out.updatedAt = updatedAt;
        return Object.keys(out).length > 0 ? out : null;
    };

    const normalizeChats = (raw) => {
        const list = pickList(raw);
        if (!list) return null;
        const items = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const id = firstNonEmptyString(item.id, item.chatId, item.sessionId);
            if (id === undefined) continue;
            const one = { id };
            const title = nonEmptyString(item.title);
            if (title !== undefined) one.title = title;
            const lastMessage = nonEmptyString(item.lastMessage);
            if (lastMessage !== undefined) one.lastMessage = lastMessage;
            const updatedAt = iso(item.updatedAt ?? item.at);
            if (updatedAt !== undefined) one.updatedAt = updatedAt;
            const unread = typeof item.unread === 'number' && Number.isFinite(item.unread) ? item.unread : undefined;
            if (unread !== undefined) one.unread = unread;
            const taskId = nonEmptyString(item.taskId);
            if (taskId !== undefined) one.taskId = taskId;
            items.push(one);
        }
        return items.length > 0 ? { items } : null;
    };

    const normalizeFeedbackTickets = (raw) => {
        const list = pickList(raw);
        if (!list) return null;
        const items = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const id = firstNonEmptyString(item.id, item.ticketId, item.fbId);
            if (id === undefined) continue;
            const one = { id };
            const title = nonEmptyString(item.title);
            if (title !== undefined) one.title = title;
            const type = nonEmptyString(item.type);
            if (type !== undefined) one.type = type;
            const status = nonEmptyString(item.status);
            if (status !== undefined) one.status = status;
            const severity = nonEmptyString(item.severity);
            if (severity !== undefined) one.severity = severity;
            const updatedAt = iso(item.updatedAt ?? item.at);
            if (updatedAt !== undefined) one.updatedAt = updatedAt;
            items.push(one);
        }
        return items.length > 0 ? { items } : null;
    };

    const normalizeNotifications = (raw) => {
        const list = pickList(raw);
        if (!list) return null;
        const items = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const id = firstNonEmptyString(item.id, item.notificationId);
            if (id === undefined) continue;
            const one = { id };
            const title = nonEmptyString(item.title);
            if (title !== undefined) one.title = title;
            const body = nonEmptyString(item.body);
            if (body !== undefined) one.body = body;
            if (typeof item.unread === 'boolean') one.unread = item.unread;
            const createdAt = iso(item.createdAt ?? item.at);
            if (createdAt !== undefined) one.createdAt = createdAt;
            items.push(one);
        }
        return items.length > 0 ? { items } : null;
    };

    const normalizeKnowledgeBases = (raw) => {
        const list = pickList(raw);
        if (!list) return null;
        const items = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const id = firstNonEmptyString(item.id, item.kbId);
            if (id === undefined) continue;
            const one = { id };
            const name = nonEmptyString(item.name);
            if (name !== undefined) one.name = name;
            if (typeof item.documents === 'number' && Number.isFinite(item.documents)) one.documents = item.documents;
            if (typeof item.chunks === 'number' && Number.isFinite(item.chunks)) one.chunks = item.chunks;
            const updatedAt = iso(item.updatedAt ?? item.at);
            if (updatedAt !== undefined) one.updatedAt = updatedAt;
            items.push(one);
        }
        return items.length > 0 ? { items } : null;
    };

    const normalizePlugins = (raw) => {
        const list = pickList(raw);
        if (!list) return null;
        const items = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const id = firstNonEmptyString(item.id, item.name);
            if (id === undefined) continue;
            const one = { id };
            const name = nonEmptyString(item.name);
            if (name !== undefined) one.name = name;
            const version = nonEmptyString(item.version);
            if (version !== undefined) one.version = version;
            const status = nonEmptyString(item.status);
            if (status !== undefined) one.status = status;
            if (typeof item.enabled === 'boolean') one.enabled = item.enabled;
            items.push(one);
        }
        return items.length > 0 ? { items } : null;
    };

    const normalizeBackups = (raw) => {
        const list = Array.isArray(raw) ? raw : pickList(raw);
        if (!list) return null;
        const items = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const id = firstNonEmptyString(item.id, item.backupId, item.name);
            if (id === undefined) continue;
            const one = { id };
            const createdAt = iso(item.createdAt ?? item.at);
            if (createdAt !== undefined) one.createdAt = createdAt;
            if (typeof item.size === 'number' && Number.isFinite(item.size)) one.size = item.size;
            const status = nonEmptyString(item.status);
            if (status !== undefined) one.status = status;
            items.push(one);
        }
        return items.length > 0 ? { items } : null;
    };

    const normalizeSecurityItems = (raw) => {
        const list = pickList(raw);
        if (!list) return null;
        const items = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const id = firstNonEmptyString(item.id, item.key, item.name);
            if (id === undefined) continue;
            const one = { id };
            const title = nonEmptyString(item.title) || nonEmptyString(item.name);
            if (title !== undefined) one.title = title;
            const status = nonEmptyString(item.status);
            if (status !== undefined) one.status = status;
            const severity = nonEmptyString(item.severity);
            if (severity !== undefined) one.severity = severity;
            items.push(one);
        }
        return items.length > 0 ? { items } : null;
    };

    const normalizeLibraryItems = (raw) => {
        const list = pickList(raw);
        if (!list) return null;
        const items = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const id = firstNonEmptyString(item.id, item.itemId, item.name);
            if (id === undefined) continue;
            const one = { id };
            const title = nonEmptyString(item.title) || nonEmptyString(item.name);
            if (title !== undefined) one.title = title;
            const type = nonEmptyString(item.type) || nonEmptyString(item.kind);
            if (type !== undefined) one.type = type;
            if (typeof item.size === 'number' && Number.isFinite(item.size)) one.size = item.size;
            items.push(one);
        }
        const out = { items };
        const next = nonEmptyString(raw.nextCursor);
        if (next !== undefined) out.nextCursor = next;
        return items.length > 0 ? out : null;
    };

    const readonlyRoutes = [
        {
            path: '/memory',
            key: 'memory',
            label: '记忆',
            provider: memoryProvider,
            normalize: normalizeMemory
        },
        {
            path: '/persona',
            key: 'persona',
            label: '人格',
            provider: personaProvider,
            normalize: normalizePersona
        },
        {
            path: '/emotion',
            key: 'emotion',
            label: '情绪',
            provider: emotionProvider,
            normalize: normalizeEmotion
        },
        {
            path: '/providers',
            key: 'providers',
            label: 'API 线路',
            provider: providersProvider,
            normalize: normalizeProviders
        },
        {
            path: '/models',
            key: 'models',
            label: '模型目录',
            provider: modelsProvider,
            normalize: normalizeModels
        },
        {
            path: '/usage',
            key: 'usage',
            label: '用量',
            provider: usageProvider,
            normalize: normalizeUsage
        },
        {
            path: '/agents',
            key: 'agents',
            label: '智能体',
            provider: agentsProvider,
            normalize: normalizeAgents
        },
        {
            path: '/projects',
            key: 'projects',
            label: '项目',
            provider: projectsProvider,
            normalize: normalizeProjects
        },
        {
            path: '/maintenance',
            key: 'maintenance',
            label: '运维',
            provider: maintenanceProvider,
            normalize: normalizeMaintenance
        },
        {
            path: '/chats',
            key: 'chats',
            label: '对话',
            provider: chatsProvider,
            normalize: normalizeChats
        },
        {
            path: '/feedback/tickets',
            key: 'feedback',
            label: '反馈',
            provider: feedbackProvider,
            normalize: normalizeFeedbackTickets
        },
        {
            path: '/notifications',
            key: 'notifications',
            label: '通知',
            provider: notificationsProvider,
            normalize: normalizeNotifications
        },
        {
            path: '/knowledge-bases',
            key: 'knowledge',
            label: '知识库',
            provider: knowledgeProvider,
            normalize: normalizeKnowledgeBases
        },
        {
            path: '/plugins',
            key: 'plugins',
            label: '插件',
            provider: pluginsProvider,
            normalize: normalizePlugins
        },
        {
            path: '/maintenance/backups',
            key: 'backup',
            label: '备份',
            provider: backupProvider,
            normalize: normalizeBackups
        },
        {
            path: '/security/summary',
            key: 'security',
            label: '安全',
            provider: securityProvider,
            normalize: normalizeSecurityItems
        },
        {
            path: '/library/items',
            key: 'library',
            label: '资料库',
            provider: libraryProvider,
            normalize: normalizeLibraryItems
        }
    ];

    const normalizeFiles = (raw) => {
        if (!isPlainObject(raw)) return null;
        const list = Array.isArray(raw.entries) ? raw.entries : null;
        if (!list) return null;
        const entries = [];
        for (const item of list) {
            if (!isPlainObject(item)) continue;
            const name = firstNonEmptyString(item.name, item.path);
            if (name === undefined) continue;
            const one = { name };
            const p = nonEmptyString(item.path);
            if (p !== undefined) one.path = p;
            const type = nonEmptyString(item.type);
            if (type !== undefined) one.type = type;
            if (typeof item.size === 'number' && Number.isFinite(item.size)) one.size = item.size;
            const modifiedAt = iso(item.modifiedAt ?? item.updatedAt);
            if (modifiedAt !== undefined) one.modifiedAt = modifiedAt;
            entries.push(one);
        }
        const out = { entries };
        const nextCursor = nonEmptyString(raw.nextCursor);
        if (nextCursor !== undefined) out.nextCursor = nextCursor;
        return out;
    };

    const handleFilesList = async (res, url, scope) => {
        if (scope !== 'read' && scope !== 'write') {
            return sendError(res, 403, 'FORBIDDEN', '作用域不足');
        }
        if (!filesProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有文件提供方', { reason: 'NO_PROVIDER' });
        }
        const root = url.searchParams.get('root');
        const subPath = url.searchParams.get('path') || '';
        if (!root) {
            return sendError(res, 400, 'VALIDATION_FAILED', '缺少 root', { reason: 'INVALID_PATH' });
        }
        if (!filesRoots.includes(root)) {
            return sendError(res, 403, 'FORBIDDEN', 'root 不在宿主声明允许根内', { reason: 'INVALID_PATH' });
        }
        let raw;
        try {
            raw = await filesProvider.list({ root, path: subPath });
        } catch (error) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '读取文件列表失败', {
                reason: (error && error.code) || 'UPSTREAM_ERROR'
            });
        }
        const normalized = normalizeFiles(raw);
        if (!normalized) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '文件提供方返回的数据不合法');
        }
        return send(res, 200, envelope(normalized, availability('ready', [], 'filesProvider')));
    };

    const handleFilesContent = async (res, url, scope) => {
        if (scope !== 'read' && scope !== 'write') {
            return sendError(res, 403, 'FORBIDDEN', '作用域不足');
        }
        if (!filesProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有文件提供方', { reason: 'NO_PROVIDER' });
        }
        const root = url.searchParams.get('root');
        const subPath = url.searchParams.get('path') || '';
        if (!root) {
            return sendError(res, 400, 'VALIDATION_FAILED', '缺少 root', { reason: 'INVALID_PATH' });
        }
        if (!filesRoots.includes(root)) {
            return sendError(res, 403, 'FORBIDDEN', 'root 不在宿主声明允许根内', { reason: 'INVALID_PATH' });
        }
        if (typeof filesProvider.read !== 'function') {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主文件提供方不支持读取文件内容', {
                reason: 'NO_PROVIDER'
            });
        }
        let raw;
        try {
            raw = await filesProvider.read({ root, path: subPath });
        } catch (error) {
            if (error && error.code === 'NOT_FOUND') {
                return sendError(res, 404, 'NOT_FOUND', '文件不存在');
            }
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '读取文件内容失败', {
                reason: (error && error.code) || 'UPSTREAM_ERROR'
            });
        }
        if (!raw || typeof raw.content !== 'string') {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '文件提供方返回的内容不合法');
        }
        const out = { content: raw.content };
        if (typeof raw.truncated === 'boolean') out.truncated = raw.truncated;
        const encoding = nonEmptyString(raw.encoding);
        if (encoding !== undefined) out.encoding = encoding;
        if (typeof raw.size === 'number' && Number.isFinite(raw.size)) out.size = raw.size;
        return send(res, 200, envelope(out, availability('ready', [], 'filesProvider')));
    };

    const handleReadonlyProjection = async (res, route) => {
        if (!route.provider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', `宿主没有${route.label}提供方`, {
                reason: 'NO_PROVIDER'
            });
        }
        let raw;
        try {
            raw = await route.provider.get();
        } catch (error) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', `读取${route.label}失败`, {
                reason: error?.code || 'UPSTREAM_ERROR'
            });
        }
        const normalized = route.normalize(raw);
        if (!normalized) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', `${route.label}提供方返回的数据不合法`);
        }
        return send(
            res,
            200,
            envelope(normalized, availability('ready', [], `${route.key}Provider`))
        );
    };

    /**
     * v0.11.2 模型选择：GET 读当前（需 scope 查询参数），PUT 改（需 Idempotency-Key + expectedVersion）。
     * 作用域/等级是否被宿主声明由 provider 决定；provider 返回 {code} 时按契约映射成对应错误码。
     */
    const handleModelSelection = async (req, res, scope, url) => {
        if (rejectScope(res, scope)) return;
        if (!modelSelectionProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有模型选择提供方', {
                reason: 'NO_PROVIDER'
            });
        }

        const normalizeSelection = (raw) => {
            if (!isPlainObject(raw)) return null;
            const sel = {};
            const selScope = nonEmptyString(raw.scope);
            if (selScope !== undefined) sel.scope = selScope;
            const modelId = nonEmptyString(raw.modelId);
            if (modelId !== undefined) sel.modelId = modelId;
            const level = nonEmptyString(raw.reasoningLevel);
            if (level !== undefined) sel.reasoningLevel = level;
            if (typeof raw.version === 'number' && Number.isInteger(raw.version)) sel.version = raw.version;
            return Object.keys(sel).length > 0 ? sel : null;
        };

        const mapProviderError = (error) => {
            const code = error && error.code;
            if (code === 'SCOPE_NOT_DECLARED') {
                return sendError(res, 400, 'VALIDATION_FAILED', '作用域未被宿主声明', { reason: code });
            }
            if (code === 'LEVEL_NOT_ALLOWED') {
                return sendError(res, 400, 'VALIDATION_FAILED', '推理等级不在模型能力声明内', { reason: code });
            }
            if (code === 'GLOBAL_SCOPE_FORBIDDEN') {
                return sendError(res, 403, 'FORBIDDEN', '不允许借本端点修改全局默认', { reason: code });
            }
            if (code === 'VERSION_CONFLICT') {
                return sendError(res, 409, 'CONFLICT', '选择版本冲突', { reason: code });
            }
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '模型选择提供方失败', {
                reason: code || 'UPSTREAM_ERROR'
            });
        };

        if (req.method === 'GET') {
            const selScope = nonEmptyString(url && url.searchParams.get('scope'));
            if (selScope === undefined) {
                return sendError(res, 400, 'VALIDATION_FAILED', 'scope 必填', { reason: 'SCOPE_NOT_DECLARED' });
            }
            let raw;
            try {
                raw = await modelSelectionProvider.get(selScope);
            } catch (error) {
                return mapProviderError(error);
            }
            const normalized = normalizeSelection(raw);
            if (!normalized) {
                return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '模型选择提供方返回的数据不合法');
            }
            return send(
                res,
                200,
                envelope(normalized, availability('ready', [], 'modelSelectionProvider'))
            );
        }

        // PUT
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
        const unknown = Object.keys(body).find((field) => !MODEL_SELECTION_FIELDS.has(field));
        if (unknown) {
            return sendError(res, 400, 'UNSUPPORTED_FIELD', `宿主未受理字段：${unknown}`, { field: unknown });
        }
        const selScope = typeof body.scope === 'string' ? body.scope.trim() : '';
        if (!selScope) {
            return sendError(res, 400, 'VALIDATION_FAILED', 'scope 必填', { reason: 'SCOPE_NOT_DECLARED' });
        }
        if (!Number.isInteger(body.expectedVersion)) {
            return sendError(res, 400, 'VALIDATION_FAILED', '缺少 expectedVersion', {
                reason: 'EXPECTED_VERSION_REQUIRED'
            });
        }
        const fingerprint = fingerprintOf({
            endpoint: 'PUT /model-selection',
            scope: selScope,
            modelId: body.modelId ?? null,
            reasoningLevel: body.reasoningLevel ?? null,
            expectedVersion: body.expectedVersion
        });
        if (replay(res, key, fingerprint)) return;

        let saved;
        try {
            saved = await modelSelectionProvider.put({
                scope: selScope,
                modelId: typeof body.modelId === 'string' ? body.modelId : undefined,
                reasoningLevel: typeof body.reasoningLevel === 'string' ? body.reasoningLevel : undefined,
                expectedVersion: body.expectedVersion
            });
        } catch (error) {
            return mapProviderError(error);
        }
        const normalized = normalizeSelection(saved);
        if (!normalized) {
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '模型选择提供方返回的数据不合法');
        }
        const payload = envelope(normalized, availability('ready', [], 'modelSelectionProvider'));
        // 成功即记入幂等表：同键同体重放走 replay 回执，与派活/审批一致。
        remember(key, fingerprint, 200, payload);
        return send(res, 200, payload);
    };

    /**
     * v1.2 通知设置：GET 读 / PUT 写（需 Idempotency-Key + expectedVersion）。
     * 分类开关/声音/振动/锁屏/免打扰由 provider 落库；provider 返回 {code} 按契约映射。
     */
    const normalizeNotificationSettings = (raw) => {
        if (!isPlainObject(raw)) return null;
        const out = {};
        if (Array.isArray(raw.categories)) {
            const cats = [];
            for (const c of raw.categories) {
                if (!isPlainObject(c)) continue;
                const key = nonEmptyString(c.key) || nonEmptyString(c.id);
                if (key === undefined) continue;
                const one = { key: key, enabled: Boolean(c.enabled) };
                const label = nonEmptyString(c.label);
                if (label !== undefined) one.label = label;
                cats.push(one);
            }
            out.categories = cats;
        }
        if (isPlainObject(raw.dnd)) {
            const d = { enabled: Boolean(raw.dnd.enabled) };
            if (Number.isInteger(raw.dnd.startMinute)) d.startMinute = raw.dnd.startMinute;
            if (Number.isInteger(raw.dnd.endMinute)) d.endMinute = raw.dnd.endMinute;
            out.dnd = d;
        }
        for (const f of ['sound', 'vibration', 'lockscreen']) {
            if (typeof raw[f] === 'boolean') out[f] = raw[f];
        }
        if (Number.isInteger(raw.version)) out.version = raw.version;
        return Object.keys(out).length > 0 ? out : null;
    };

    const handleNotificationSettings = async (req, res, scope) => {
        if (rejectScope(res, scope)) return;
        if (!notificationSettingsProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有通知设置提供方', { reason: 'NO_PROVIDER' });
        }
        const mapProviderError = (error) => {
            const code = error && error.code;
            if (code === 'VERSION_CONFLICT') return sendError(res, 409, 'CONFLICT', '通知设置版本冲突', { reason: code });
            if (code === 'NOT_FOUND') return sendError(res, 404, 'NOT_FOUND', '通知设置不存在');
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '通知设置提供方失败', { reason: code || 'UPSTREAM_ERROR' });
        };
        if (req.method === 'GET') {
            let raw;
            try { raw = await notificationSettingsProvider.get(); } catch (error) { return mapProviderError(error); }
            const normalized = normalizeNotificationSettings(raw);
            if (!normalized) return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '通知设置提供方返回的数据不合法');
            return send(res, 200, envelope(normalized, availability('ready', [], 'notificationSettingsProvider')));
        }
        // PUT
        const key = requireIdempotency(req, res);
        if (!key) return;
        let body;
        try { body = await readJsonBody(req); }
        catch (error) { return sendError(res, 400, 'VALIDATION_FAILED', error.message, { reason: error.code === 'TOO_LARGE' ? 'BODY_TOO_LARGE' : 'INVALID_BODY' }); }
        const unknown = Object.keys(body).find((field) => !NOTIFICATION_SETTINGS_FIELDS.has(field));
        if (unknown) return sendError(res, 400, 'UNSUPPORTED_FIELD', `宿主未受理字段：${unknown}`, { field: unknown });
        if (!Number.isInteger(body.expectedVersion)) {
            return sendError(res, 400, 'VALIDATION_FAILED', '缺少 expectedVersion', { reason: 'EXPECTED_VERSION_REQUIRED' });
        }
        const fingerprint = fingerprintOf({ endpoint: 'PUT /notification-settings', body, expectedVersion: body.expectedVersion });
        if (replay(res, key, fingerprint)) return;
        let saved;
        try {
            saved = await notificationSettingsProvider.put({
                categories: Array.isArray(body.categories) ? body.categories : undefined,
                dnd: isPlainObject(body.dnd) ? body.dnd : undefined,
                sound: typeof body.sound === 'boolean' ? body.sound : undefined,
                vibration: typeof body.vibration === 'boolean' ? body.vibration : undefined,
                lockscreen: typeof body.lockscreen === 'boolean' ? body.lockscreen : undefined,
                expectedVersion: body.expectedVersion
            });
        } catch (error) { return mapProviderError(error); }
        const normalized = normalizeNotificationSettings(saved);
        if (!normalized) return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '通知设置提供方返回的数据不合法');
        const payload = envelope(normalized, availability('ready', [], 'notificationSettingsProvider'));
        remember(key, fingerprint, 200, payload);
        return send(res, 200, payload);
    };

    /** v1.2 记忆合并：POST /memories/{id}/merge（幂等 + expectedVersion）。 */
    const normalizeMemoryMerge = (raw) => {
        if (!isPlainObject(raw)) return null;
        const out = {};
        const id = nonEmptyString(raw.id);
        if (id !== undefined) out.id = id;
        if (Number.isInteger(raw.version)) out.version = raw.version;
        if (Array.isArray(raw.absorbed)) out.absorbed = raw.absorbed;
        return Object.keys(out).length > 0 ? out : null;
    };

    const handleMemoryMerge = async (req, res, scope, memoryId) => {
        if (rejectScope(res, scope)) return;
        if (!memoryMergeProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有记忆合并提供方', { reason: 'NO_PROVIDER' });
        }
        const key = requireIdempotency(req, res);
        if (!key) return;
        let body;
        try { body = await readJsonBody(req); }
        catch (error) { return sendError(res, 400, 'VALIDATION_FAILED', error.message, { reason: error.code === 'TOO_LARGE' ? 'BODY_TOO_LARGE' : 'INVALID_BODY' }); }
        const unknown = Object.keys(body).find((field) => !MEMORY_MERGE_FIELDS.has(field));
        if (unknown) return sendError(res, 400, 'UNSUPPORTED_FIELD', `宿主未受理字段：${unknown}`, { field: unknown });
        if (!Array.isArray(body.absorbIds) || body.absorbIds.length === 0) {
            return sendError(res, 400, 'VALIDATION_FAILED', 'absorbIds 必填且非空', { reason: 'INVALID_BODY' });
        }
        if (!Number.isInteger(body.expectedVersion)) {
            return sendError(res, 400, 'VALIDATION_FAILED', '缺少 expectedVersion', { reason: 'EXPECTED_VERSION_REQUIRED' });
        }
        const fingerprint = fingerprintOf({ endpoint: 'POST /memories/{id}/merge', memoryId, absorbIds: body.absorbIds, expectedVersion: body.expectedVersion });
        if (replay(res, key, fingerprint)) return;
        let saved;
        try {
            saved = await memoryMergeProvider.merge({ id: memoryId, absorbIds: body.absorbIds, expectedVersion: body.expectedVersion });
        } catch (error) {
            const code = error && error.code;
            if (code === 'VERSION_CONFLICT') return sendError(res, 409, 'CONFLICT', '记忆版本冲突', { reason: code });
            if (code === 'NOT_FOUND') return sendError(res, 404, 'NOT_FOUND', '记忆不存在');
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '记忆合并提供方失败', { reason: code || 'UPSTREAM_ERROR' });
        }
        const normalized = normalizeMemoryMerge(saved);
        if (!normalized) return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '记忆合并提供方返回的数据不合法');
        const payload = envelope(normalized, availability('ready', [], 'memoryMergeProvider'));
        remember(key, fingerprint, 200, payload);
        return send(res, 200, payload);
    };

    /** v1.2 记忆策略：GET 读 / PUT 写（幂等 + expectedVersion）。 */
    const normalizeMemoryPolicies = (raw) => {
        if (!isPlainObject(raw)) return null;
        const out = {};
        if (Array.isArray(raw.policies)) out.policies = raw.policies;
        if (Number.isInteger(raw.version)) out.version = raw.version;
        return Object.keys(out).length > 0 ? out : null;
    };

    const handleMemoryPolicies = async (req, res, scope) => {
        if (!memoryPoliciesProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有记忆策略提供方', { reason: 'NO_PROVIDER' });
        }
        if (req.method === 'GET') {
            let raw;
            try { raw = await memoryPoliciesProvider.get(); }
            catch (error) { return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '记忆策略提供方失败', { reason: (error && error.code) || 'UPSTREAM_ERROR' }); }
            const normalized = normalizeMemoryPolicies(raw);
            if (!normalized) return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '记忆策略提供方返回的数据不合法');
            return send(res, 200, envelope(normalized, availability('ready', [], 'memoryPoliciesProvider')));
        }
        if (rejectScope(res, scope)) return;
        const key = requireIdempotency(req, res);
        if (!key) return;
        let body;
        try { body = await readJsonBody(req); }
        catch (error) { return sendError(res, 400, 'VALIDATION_FAILED', error.message, { reason: error.code === 'TOO_LARGE' ? 'BODY_TOO_LARGE' : 'INVALID_BODY' }); }
        const unknown = Object.keys(body).find((field) => !MEMORY_POLICIES_FIELDS.has(field));
        if (unknown) return sendError(res, 400, 'UNSUPPORTED_FIELD', `宿主未受理字段：${unknown}`, { field: unknown });
        if (!Array.isArray(body.policies)) {
            return sendError(res, 400, 'VALIDATION_FAILED', 'policies 必填', { reason: 'INVALID_BODY' });
        }
        if (!Number.isInteger(body.expectedVersion)) {
            return sendError(res, 400, 'VALIDATION_FAILED', '缺少 expectedVersion', { reason: 'EXPECTED_VERSION_REQUIRED' });
        }
        const fingerprint = fingerprintOf({ endpoint: 'PUT /memory-policies', policies: body.policies, expectedVersion: body.expectedVersion });
        if (replay(res, key, fingerprint)) return;
        let saved;
        try { saved = await memoryPoliciesProvider.put({ policies: body.policies, expectedVersion: body.expectedVersion }); }
        catch (error) {
            const code = error && error.code;
            if (code === 'VERSION_CONFLICT') return sendError(res, 409, 'CONFLICT', '记忆策略版本冲突', { reason: code });
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '记忆策略写失败', { reason: code || 'UPSTREAM_ERROR' });
        }
        const normalized = normalizeMemoryPolicies(saved);
        if (!normalized) return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '记忆策略提供方返回的数据不合法');
        const payload = envelope(normalized, availability('ready', [], 'memoryPoliciesProvider'));
        remember(key, fingerprint, 200, payload);
        return send(res, 200, payload);
    };

    /**
     * v1.2 记忆写入：PUT /memories/{id}（需 Idempotency-Key + expectedVersion）。
     * 软删/合并/导入不在此端点；provider 返回 {code} 按契约映射。
     */
    const normalizeMemoryWrite = (raw) => {
        if (!isPlainObject(raw)) return null;
        const out = {};
        const id = nonEmptyString(raw.id);
        if (id !== undefined) out.id = id;
        if (Number.isInteger(raw.version)) out.version = raw.version;
        const updatedAt = nonEmptyString(raw.updatedAt);
        if (updatedAt !== undefined) out.updatedAt = updatedAt;
        return Object.keys(out).length > 0 ? out : null;
    };

    const handleMemoryPut = async (req, res, scope, memoryId) => {
        if (rejectScope(res, scope)) return;
        if (!memoryWriteProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有记忆写入提供方', { reason: 'NO_PROVIDER' });
        }
        const key = requireIdempotency(req, res);
        if (!key) return;
        let body;
        try { body = await readJsonBody(req); }
        catch (error) { return sendError(res, 400, 'VALIDATION_FAILED', error.message, { reason: error.code === 'TOO_LARGE' ? 'BODY_TOO_LARGE' : 'INVALID_BODY' }); }
        const unknown = Object.keys(body).find((field) => !MEMORY_PUT_FIELDS.has(field));
        if (unknown) return sendError(res, 400, 'UNSUPPORTED_FIELD', `宿主未受理字段：${unknown}`, { field: unknown });
        const content = typeof body.content === 'string' ? body.content.trim() : '';
        if (!content) return sendError(res, 400, 'VALIDATION_FAILED', 'content 必填', { reason: 'INVALID_BODY' });
        if (!Number.isInteger(body.expectedVersion)) {
            return sendError(res, 400, 'VALIDATION_FAILED', '缺少 expectedVersion', { reason: 'EXPECTED_VERSION_REQUIRED' });
        }
        const fingerprint = fingerprintOf({
            endpoint: 'PUT /memories/{id}',
            memoryId,
            content,
            type: body.type ?? null,
            tags: body.tags ?? null,
            expectedVersion: body.expectedVersion
        });
        if (replay(res, key, fingerprint)) return;
        let saved;
        try {
            saved = await memoryWriteProvider.put({
                id: memoryId,
                content,
                type: typeof body.type === 'string' ? body.type : undefined,
                tags: Array.isArray(body.tags) ? body.tags : undefined,
                expectedVersion: body.expectedVersion
            });
        } catch (error) {
            const code = error && error.code;
            if (code === 'VERSION_CONFLICT') return sendError(res, 409, 'CONFLICT', '记忆版本冲突', { reason: code });
            if (code === 'NOT_FOUND') return sendError(res, 404, 'NOT_FOUND', '记忆不存在');
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '记忆写入提供方失败', { reason: code || 'UPSTREAM_ERROR' });
        }
        const normalized = normalizeMemoryWrite(saved);
        if (!normalized) return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '记忆写入提供方返回的数据不合法');
        const payload = envelope(normalized, availability('ready', [], 'memoryWriteProvider'));
        remember(key, fingerprint, 200, payload);
        return send(res, 200, payload);
    };

    /** v1.2 记忆导入：POST /memories/import（需 Idempotency-Key；无 expectedVersion）。 */
    const handleMemoryImport = async (req, res, scope) => {
        if (rejectScope(res, scope)) return;
        if (!memoryImportProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主没有记忆导入提供方', { reason: 'NO_PROVIDER' });
        }
        const key = requireIdempotency(req, res);
        if (!key) return;
        let body;
        try { body = await readJsonBody(req); }
        catch (error) { return sendError(res, 400, 'VALIDATION_FAILED', error.message, { reason: error.code === 'TOO_LARGE' ? 'BODY_TOO_LARGE' : 'INVALID_BODY' }); }
        const unknown = Object.keys(body).find((field) => !MEMORY_IMPORT_FIELDS.has(field));
        if (unknown) return sendError(res, 400, 'UNSUPPORTED_FIELD', `宿主未受理字段：${unknown}`, { field: unknown });
        if (!Array.isArray(body.records) || body.records.length === 0) {
            return sendError(res, 400, 'VALIDATION_FAILED', 'records 必填且非空', { reason: 'INVALID_BODY' });
        }
        const fingerprint = fingerprintOf({ endpoint: 'POST /memories/import', records: body.records, scope: body.scope ?? null });
        if (replay(res, key, fingerprint)) return;
        let saved;
        try {
            saved = await memoryImportProvider.import({
                records: body.records,
                scope: typeof body.scope === 'string' ? body.scope : undefined
            });
        } catch (error) {
            const code = error && error.code;
            if (code === 'CONFLICT') return sendError(res, 409, 'CONFLICT', '记忆导入冲突', { reason: code });
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '记忆导入提供方失败', { reason: code || 'UPSTREAM_ERROR' });
        }
        if (!isPlainObject(saved)) return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '记忆导入提供方返回的数据不合法');
        const out = { written: Number.isInteger(saved.written) ? saved.written : 0 };
        if (Array.isArray(saved.skipped)) out.skipped = saved.skipped;
        const payload = envelope(out, availability('ready', [], 'memoryImportProvider'));
        remember(key, fingerprint, 200, payload);
        return send(res, 200, payload);
    };

    /** v1.4 dsh-api 转发：POST /dsh-api/call {namespace, method, args}；缺 provider → 503 NO_PROVIDER。 */
    const handleDshApiCall = async (req, res, scope) => {
        if (rejectScope(res, scope)) return;
        if (!dshApiProvider) {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主未注入 dsh-api provider', { reason: 'NO_PROVIDER' });
        }
        let body;
        try { body = await readJsonBody(req); }
        catch (error) { return sendError(res, 400, 'VALIDATION_FAILED', error.message, { reason: error.code === 'TOO_LARGE' ? 'BODY_TOO_LARGE' : 'INVALID_BODY' }); }
        const ns = typeof body.namespace === 'string' ? body.namespace.trim() : '';
        const method = typeof body.method === 'string' ? body.method.trim() : '';
        if (!ns || !method) return sendError(res, 400, 'VALIDATION_FAILED', 'namespace/method 必填', { reason: 'INVALID_BODY' });
        const args = isPlainObject(body.args) ? body.args : {};
        let out;
        try { out = await dshApiProvider.call(ns, method, args); }
        catch (error) {
            const code = error && error.code;
            if (code === 'gateway/lookup-unavailable') return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', 'dsh-api 查找不可用', { reason: 'NO_PROVIDER' });
            if (code === 'session/not-found') return sendError(res, 404, 'NOT_FOUND', 'dsh-api 会话不存在');
            return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', 'dsh-api 调用失败', { reason: code || 'UPSTREAM_ERROR' });
        }
        return send(res, 200, envelope({ result: out === undefined ? null : out }, availability('ready', [], 'dshApiProvider')));
    };

    /** v1.4 dsh-api 命名空间清单：GET /dsh-api/namespaces（插件内反射 ctx.remote，只读）。 */
    const handleDshApiNamespaces = async (req, res, scope) => {
        if (rejectScope(res, scope)) return;
        if (!dshApiProvider || typeof dshApiProvider.namespaces !== 'function') {
            return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '宿主未提供 dsh-api 命名空间反射', { reason: 'NO_PROVIDER' });
        }
        let list;
        try { list = await dshApiProvider.namespaces(); }
        catch (error) { return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', 'dsh-api 命名空间反射失败', { reason: (error && error.code) || 'UPSTREAM_ERROR' }); }
        if (!Array.isArray(list)) return sendError(res, 502, 'UPSTREAM_UNAVAILABLE', '命名空间反射返回非法数据');
        return send(res, 200, envelope({ namespaces: list }, availability('ready', [], 'dshApiProvider')));
    };

    return async function adapterHandler(req, res) {
        const rawTrace = req.headers['x-trace-id'];
        const traceId =
            typeof rawTrace === 'string' && /^[A-Za-z0-9._-]{8,64}$/.test(rawTrace.trim())
                ? rawTrace.trim()
                : randomUUID();
        res.setHeader('x-trace-id', traceId);
        if (requestLogger) {
            try {
                requestLogger({
                    event: 'adapter.request',
                    traceId,
                    method: req.method || 'GET',
                    path: req.url || '/'
                });
            } catch {
                // 日志失败不影响请求处理，也不把内部异常返回给客户端。
            }
        }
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
                            capabilities: capabilityTable(checkedAt, supported, writable, unavailableReasons),
                            files: { roots: filesRoots }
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
            if (method === 'POST' && path === '/feedback/tickets') {
                return handleFeedbackCreate(req, res, scope);
            }
            if (method === 'POST' && /^\/feedback\/tickets\/[^/]+\/comments$/.test(path)) {
                let cid;
                try { cid = decodeURIComponent(path.slice('/feedback/tickets/'.length, -'/comments'.length)); }
                catch { return sendError(res, 400, 'VALIDATION_FAILED', '反馈单号编码非法'); }
                return handleFeedbackComment(req, res, scope, cid);
            }
            if (method === 'POST' && path === '/feedback/attachments') {
                return handleFeedbackAttach(req, res, scope);
            }
            if (method === 'POST' && path === '/diagnostics/export') {
                return handleDiagnosticsExport(req, res, scope);
            }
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

            // 4b) 事件流与审批（v0.7）
            if (method === 'GET' && path === '/events') {
                return handleEvents(res, url);
            }
            if (method === 'GET' && path === '/approvals') {
                return handleApprovals(res);
            }
            if (method === 'GET' && /^\/approvals\/[^/]+$/.test(path)) {
                let approvalId;
                try {
                    approvalId = decodeURIComponent(path.slice('/approvals/'.length));
                } catch {
                    return sendError(res, 400, 'VALIDATION_FAILED', 'approvalId 编码非法');
                }
                return handleApprovalDetail(res, approvalId);
            }
            if (method === 'POST' && /^\/approvals\/[^/]+\/decision$/.test(path)) {
                let approvalId;
                try {
                    approvalId = decodeURIComponent(path.slice('/approvals/'.length, -'/decision'.length));
                } catch {
                    return sendError(res, 400, 'VALIDATION_FAILED', 'approvalId 编码非法');
                }
                return handleApprovalDecision(req, res, scope, approvalId);
            }

            // 4b-dsh-ns) dsh-api 命名空间清单（v1.4）
            if (method === 'GET' && path === '/dsh-api/namespaces') {
                return handleDshApiNamespaces(req, res, scope);
            }

            // 4b-dsh) dsh-api 转发（v1.4，非契约路由）
            if (method === 'POST' && path === '/dsh-api/call') {
                return handleDshApiCall(req, res, scope);
            }

            // 4b-mem-import) 记忆导入（v1.2）：POST /memories/import
            if (method === 'POST' && path === '/memories/import') {
                return handleMemoryImport(req, res, scope);
            }

            // 4b-mem-merge) 记忆合并（v1.2）：POST /memories/{id}/merge
            if (method === 'POST' && /^\/memories\/[^/]+\/merge$/.test(path)) {
                let mid;
                try { mid = decodeURIComponent(path.slice('/memories/'.length, -'/merge'.length)); }
                catch { return sendError(res, 400, 'VALIDATION_FAILED', '记忆 id 编码非法'); }
                return handleMemoryMerge(req, res, scope, mid);
            }

            // 4b-mem-policies) 记忆策略（v1.2）：GET 读 / PUT 写
            if (path === '/memory-policies' && (method === 'GET' || method === 'PUT')) {
                return handleMemoryPolicies(req, res, scope);
            }

            // 4c) PR 审核（契约 v1.3）：本适配层无 git/PR 数据源 → 恒 503，不伪造。
            if (path === '/pull-requests' || /^\/pull-requests\/[^/]+(\/diff|\/comments)?$/.test(path)) {
                if (!pullRequestsProvider) {
                    return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', '能力不可用：pull-requests', {
                        reason: 'NO_PROVIDER',
                        capability: 'pull-requests'
                    });
                }
                return sendError(res, 503, 'CAPABILITY_UNAVAILABLE', 'PR 提供方未接入路由', {
                    reason: 'NOT_INSTALLED',
                    capability: 'pull-requests'
                });
            }

            // 4b-mem) 记忆写入（v1.2）：PUT /memories/{id}
            if (method === 'PUT' && /^\/memories\/[^/]+$/.test(path)) {
                let mid;
                try { mid = decodeURIComponent(path.slice('/memories/'.length)); }
                catch { return sendError(res, 400, 'VALIDATION_FAILED', '记忆 id 编码非法'); }
                return handleMemoryPut(req, res, scope, mid);
            }

            // 4b-ns) 通知设置（v1.2）：GET 读 / PUT 写
            if (path === '/notification-settings' && (method === 'GET' || method === 'PUT')) {
                return handleNotificationSettings(req, res, scope);
            }

            // 4b-pre) 模型选择（v0.11.2）：GET 读 / PUT 写
            if (method === 'GET' && path === '/files/list') {
                return handleFilesList(res, url, scope);
            }
            if (path === '/model-selection' && (method === 'GET' || method === 'PUT')) {
                return handleModelSelection(req, res, scope, url);
            }

            // 4b-fb) 反馈详情（v0.17，adapter-first）：GET /feedback/tickets/{id}
            if (method === 'GET' && /^\/feedback\/tickets\/[^/]+$/.test(path)) {
                let fbId;
                try { fbId = decodeURIComponent(path.slice('/feedback/tickets/'.length)); }
                catch { return sendError(res, 400, 'VALIDATION_FAILED', '反馈单号编码非法'); }
                return handleFeedbackDetail(res, scope, fbId);
            }

            // 4b-kb) 知识库详情（v0.19，adapter-first）：GET /knowledge-bases/{id}
            if (method === 'GET' && /^\/knowledge-bases\/[^/]+$/.test(path)) {
                let kbid; try { kbid = decodeURIComponent(path.slice('/knowledge-bases/'.length)); } catch { return sendError(res, 400, 'VALIDATION_FAILED', '知识库 id 编码非法'); }
                return handleKnowledgeDetail(res, scope, kbid);
            }

            // 4b-kb-docs) 知识库文档列表（v0.24，adapter-first）：GET /knowledge-bases/{id}/documents
            if (method === 'GET' && /^\/knowledge-bases\/[^/]+\/documents$/.test(path)) {
                let kbid; try { kbid = decodeURIComponent(path.slice('/knowledge-bases/'.length, -'/documents'.length)); } catch { return sendError(res, 400, 'VALIDATION_FAILED', '知识库 id 编码非法'); }
                return handleKnowledgeDocuments(res, scope, kbid);
            }

            // 4b-pd) 项目详情（v0.24，adapter-first）：GET /projects/{id}
            if (method === 'GET' && /^\/projects\/[^/]+$/.test(path)) {
                let pid; try { pid = decodeURIComponent(path.slice('/projects/'.length)); } catch { return sendError(res, 400, 'VALIDATION_FAILED', '项目 id 编码非法'); }
                return handleProjectDetail(res, scope, pid);
            }

            // 4b-ad) 智能体详情（v0.24，adapter-first）：GET /agents/{id}
            if (method === 'GET' && /^\/agents\/[^/]+$/.test(path)) {
                let aid; try { aid = decodeURIComponent(path.slice('/agents/'.length)); } catch { return sendError(res, 400, 'VALIDATION_FAILED', '智能体 id 编码非法'); }
                return handleAgentDetail(res, scope, aid);
            }

            // 4b-files-content) 文件内容（v0.25，adapter-first）：GET /files/content
            if (method === 'GET' && path === '/files/content') {
                return handleFilesContent(res, url, scope);
            }

            // 4c) 只读投影：记忆 / 人格 / 情绪 / 线路 / 模型 / 用量
            if (method === 'GET') {
                const readonlyRoute = readonlyRoutes.find((route) => route.path === path);
                if (readonlyRoute) return handleReadonlyProjection(res, readonlyRoute);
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

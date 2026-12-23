import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { readFileSync } from 'node:fs';
import { createAdapterHandler } from '../lib/handler.js';
import { apply } from '../index.js';

// 版本以 package.json 为准（契约 versionLock 要求适配层 1.y.z），不在测试里硬编码。
const ADAPTER_VERSION = JSON.parse(
    readFileSync(new URL('../package.json', import.meta.url), 'utf8')
).version;

const READ_TOKEN = 'read-token-0123456789';
const WRITE_TOKEN = 'write-token-0123456789';

async function startServer(handler) {
    const server = http.createServer(handler);
    await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
    const { port } = server.address();
    const base = `http://127.0.0.1:${port}/host-adapter/v1`;
    return {
        base,
        close: () => new Promise((resolve) => server.close(resolve))
    };
}

const handler = createAdapterHandler({
    hostId: 'host-test',
    hostKind: 'phone',
    hostName: 'Test Phone',
    dshVersion: '0.3.0-rc.2',
    adapterVersion: '0.1.0',
    tokens: [
        { token: READ_TOKEN, scope: 'read' },
        { token: WRITE_TOKEN, scope: 'write' }
    ]
});

const auth = (token = READ_TOKEN, version = '1.0') => ({
    Authorization: `Bearer ${token}`,
    'X-Contract-Version': version
});

test('缺少 token → 401 UNAUTHENTICATED', async () => {
    const server = await startServer(handler);
    try {
        const res = await fetch(`${server.base}/meta`, {
            headers: { 'X-Contract-Version': '1.0' }
        });
        assert.equal(res.status, 401);
        const body = await res.json();
        assert.equal(body.error.code, 'UNAUTHENTICATED');
        assert.equal(body.error.retryable, false);
        assert.equal(body.data, undefined);
        assert.equal(res.headers.get('x-contract-version'), '1.3');
        assert.equal(res.headers.get('cache-control'), 'no-store');
    } finally {
        await server.close();
    }
});

test('错误 token → 401', async () => {
    const server = await startServer(handler);
    try {
        const res = await fetch(`${server.base}/meta`, { headers: auth('wrong-token-123456') });
        assert.equal(res.status, 401);
        assert.equal((await res.json()).error.code, 'UNAUTHENTICATED');
    } finally {
        await server.close();
    }
});

test('缺少或错误版本的 X-Contract-Version → 400', async () => {
    const server = await startServer(handler);
    try {
        const missing = await fetch(`${server.base}/meta`, {
            headers: { Authorization: `Bearer ${READ_TOKEN}` }
        });
        assert.equal(missing.status, 400);
        assert.equal((await missing.json()).error.code, 'VALIDATION_FAILED');

        const wrongMajor = await fetch(`${server.base}/meta`, { headers: auth(READ_TOKEN, '2.0') });
        assert.equal(wrongMajor.status, 400);
        assert.equal((await wrongMajor.json()).error.code, 'VERSION_UNSUPPORTED');

        const minor = await fetch(`${server.base}/meta`, { headers: auth(READ_TOKEN, '1.3') });
        assert.equal(minor.status, 200, '同 major 的任意 minor 都应可用');
    } finally {
        await server.close();
    }
});

test('GET /meta 返回契约外壳与完整能力表（全部 unavailable/UNSUPPORTED）', async () => {
    const server = await startServer(handler);
    try {
        const res = await fetch(`${server.base}/meta`, { headers: auth() });
        assert.equal(res.status, 200);
        const body = await res.json();
        assert.equal(body.hostId, 'host-test');
        assert.equal(body.schemaVersion, '1.3');
        assert.match(body.generatedAt, /^\d{4}-\d{2}-\d{2}T/);
        assert.equal(body.availability.status, 'ready');
        assert.deepEqual(body.availability.reasons, []);

        assert.equal(body.data.hostName, 'Test Phone');
        assert.equal(body.data.hostKind, 'phone');
        assert.equal(body.data.dshVersion, '0.3.0-rc.2');
        assert.equal(body.data.adapterVersion, '0.1.0');
        assert.deepEqual(body.data.contract, { major: 1, minor: 3 });

        const capabilities = body.data.capabilities;
        assert.ok(Object.keys(capabilities).length >= 20);
        assert.equal(capabilities.approvals.status, 'unavailable');
        assert.deepEqual(capabilities.approvals.reasons, ['NO_PROVIDER']);
        assert.equal(capabilities.approvals.writable, false);
        assert.equal(Object.keys(capabilities.vibecoding.subcapabilities).length, 7);

        // token 不应出现在响应体里
        assert.equal(JSON.stringify(body).includes(READ_TOKEN), false);
    } finally {
        await server.close();
    }
});

test('GET /health 返回 ok 与依赖；依赖异常时降级为 partial', async () => {
    const okServer = await startServer(handler);
    try {
        const res = await fetch(`${okServer.base}/health`, { headers: auth() });
        assert.equal(res.status, 200);
        const body = await res.json();
        assert.equal(body.data.status, 'ok');
        assert.deepEqual(body.data.dependencies, [{ name: 'dsh', status: 'ok' }]);
        assert.equal(body.availability.status, 'ready');
    } finally {
        await okServer.close();
    }

    const degradedHandler = createAdapterHandler({
        hostId: 'host-test',
        tokens: [{ token: READ_TOKEN, scope: 'read' }],
        getDependencies: () => [{ name: 'dsh', status: 'down' }]
    });
    const degraded = await startServer(degradedHandler);
    try {
        const res = await fetch(`${degraded.base}/health`, { headers: auth() });
        const body = await res.json();
        assert.equal(body.data.status, 'degraded');
        assert.equal(body.availability.status, 'partial');
        assert.deepEqual(body.availability.reasons, ['UPSTREAM_ERROR']);
        assert.equal(body.data.status !== 'ok', true);
    } finally {
        await degraded.close();
    }
});

test('已识别但未实现的契约端点 → 503 CAPABILITY_UNAVAILABLE + UNSUPPORTED', async () => {
    const server = await startServer(handler);
    try {
        const res = await fetch(`${server.base}/inbox`, { headers: auth() });
        assert.equal(res.status, 503);
        const body = await res.json();
        assert.equal(body.error.code, 'CAPABILITY_UNAVAILABLE');
        assert.equal(body.error.details.reason, 'UNSUPPORTED');
        assert.equal(body.data, undefined);

        const task = await fetch(`${server.base}/tasks/t_1`, { headers: auth() });
        assert.equal(task.status, 503);
    } finally {
        await server.close();
    }
});

test('写端点在未实现前先校验作用域：read token → 403', async () => {
    const server = await startServer(handler);
    try {
        const res = await fetch(`${server.base}/dispatch`, {
            method: 'POST',
            headers: { ...auth(), 'content-type': 'application/json' },
            body: JSON.stringify({ goal: 'x' })
        });
        assert.equal(res.status, 403);
        assert.equal((await res.json()).error.code, 'FORBIDDEN');
    } finally {
        await server.close();
    }
});

test('未知路径 → 404 NOT_FOUND；非适配层路径 → 404', async () => {
    const server = await startServer(handler);
    try {
        const unknown = await fetch(`${server.base}/no-such-endpoint`, { headers: auth() });
        assert.equal(unknown.status, 404);
        assert.equal((await unknown.json()).error.code, 'NOT_FOUND');
    } finally {
        await server.close();
    }
});

test('插件 apply 注册 prefix 路由，并直接可用', async () => {
    const routes = [];
    let disposed = 0;
    const fakeCtx = {
        effect(fn) {
            return fn();
        },
        webServer: {
            register(route) {
                routes.push(route);
                return () => {
                    disposed += 1;
                };
            }
        }
    };

    apply(fakeCtx, {
        hostId: 'host-plugin',
        hostName: 'Plugin Host',
        tokens: [{ token: READ_TOKEN, scope: 'read' }]
    });

    assert.equal(routes.length, 1);
    assert.equal(routes[0].kind, 'prefix');
    assert.equal(routes[0].path, '/host-adapter/v1');
    assert.equal(routes[0].auth, 'anonymous');
    assert.equal(typeof routes[0].handler, 'function');

    const server = await startServer(routes[0].handler);
    try {
        const res = await fetch(`${server.base}/meta`, { headers: auth() });
        assert.equal(res.status, 200);
        const body = await res.json();
        assert.equal(body.data.hostId, 'host-plugin');
        assert.equal(body.data.hostName, 'Plugin Host');
        assert.equal(body.data.adapterVersion, ADAPTER_VERSION);
    } finally {
        await server.close();
    }
});

test('少于 8 位的 token 被忽略（不可用于鉴权）', async () => {
    const weak = createAdapterHandler({
        tokens: [{ token: 'short', scope: 'read' }]
    });
    const server = await startServer(weak);
    try {
        const res = await fetch(`${server.base}/meta`, {
            headers: { Authorization: 'Bearer short', 'X-Contract-Version': '1.0' }
        });
        assert.equal(res.status, 401);
    } finally {
        await server.close();
    }
});

// ---------- v0.2：/tasks 与 /tasks/{id}（会话 → 任务） ----------

function fakeSessionQuery() {
    const sessions = [
        {
            header: { id: 's1', createdAt: Date.UTC(2026, 11, 20, 1), cwd: '/sdcard/dsh/项目A' },
            live: true,
            persisted: true
        },
        {
            header: { id: 's2', createdAt: Date.UTC(2026, 11, 19, 1), cwd: '/sdcard/dsh/books' },
            live: false,
            persisted: true
        },
        {
            header: { id: 's3', createdAt: Date.UTC(2026, 11, 18, 1) },
            live: false,
            persisted: true
        }
    ];
    return {
        listSessions: async () => sessions,
        readTitleSnapshots: async (ids) =>
            ids.map((id) =>
                id === 's1'
                    ? {
                          sessionId: id,
                          status: 'fulfilled',
                          value: {
                              session: { id },
                              title: { title: '修工作台', updatedAt: Date.UTC(2026, 11, 20, 2) }
                          }
                      }
                    : { sessionId: id, status: 'fulfilled', value: { session: { id } } }
            ),
        readSurface: async (id) => ({
            session: { id },
            events:
                id === 's1'
                    ? [
                          {
                              seq: 1,
                              type: 'user/message',
                              time: Date.UTC(2026, 11, 20, 1, 1),
                              data: { message: { role: 'user', content: [{ type: 'text', text: '帮我修 bug' }] } }
                          },
                          {
                              seq: 2,
                              type: 'assistant/message',
                              time: Date.UTC(2026, 11, 20, 1, 2),
                              data: {
                                  message: {
                                      role: 'assistant',
                                      content: [{ type: 'text', text: '好的，先看日志' }]
                                  }
                              }
                          },
                          { seq: 3, type: 'tool/result', time: Date.UTC(2026, 11, 20, 1, 3), data: {} }
                      ]
                    : []
        })
    };
}

const tasksHandler = createAdapterHandler({
    hostId: 'host-tasks',
    tokens: [{ token: READ_TOKEN, scope: 'read' }],
    services: { sessionQuery: fakeSessionQuery() }
});

test('/meta 在 sessionQuery 可用时把 tasks 标为 ready（只读），inbox 仍不可用', async () => {
    const server = await startServer(tasksHandler);
    try {
        const res = await fetch(`${server.base}/meta`, { headers: auth() });
        assert.equal(res.status, 200);
        const body = await res.json();
        const tasks = body.data.capabilities.tasks;
        assert.equal(tasks.status, 'ready');
        assert.equal(tasks.writable, false, '写能力未实现，不能声明可写');
        assert.deepEqual(tasks.reasons, []);
        assert.equal(body.data.capabilities.inbox.status, 'unavailable');
        assert.deepEqual(body.data.capabilities.inbox.reasons, ['UNSUPPORTED']);
        assert.equal(body.data.capabilities.vibecoding.subcapabilities['workflow.projects'].status, 'unavailable');
    } finally {
        await server.close();
    }
});

test('GET /tasks 把会话映射为 TaskSummary，支持 limit 与 offset 游标', async () => {
    const server = await startServer(tasksHandler);
    try {
        const first = await fetch(`${server.base}/tasks?limit=2`, { headers: auth() });
        assert.equal(first.status, 200);
        const firstBody = await first.json();
        assert.equal(firstBody.availability.status, 'ready');
        assert.equal(firstBody.data.items.length, 2);
        const s1 = firstBody.data.items[0];
        assert.equal(s1.id, 's1');
        assert.equal(s1.title, '修工作台');
        assert.equal(s1.status, 'live');
        assert.equal(s1.projectId, '/sdcard/dsh/项目A');
        assert.equal(s1.updatedAt, '2026-12-20T02:00:00.000Z');
        const s2 = firstBody.data.items[1];
        assert.equal(s2.id, 's2');
        assert.equal(s2.title, 'books');
        assert.equal(s2.status, 'persisted');
        assert.equal(firstBody.data.nextCursor, 'offset:2');

        const second = await fetch(`${server.base}/tasks?limit=2&cursor=offset%3A2`, {
            headers: auth()
        });
        const secondBody = await second.json();
        assert.equal(secondBody.data.items.length, 1);
        assert.equal(secondBody.data.items[0].id, 's3');
        assert.equal(secondBody.data.items[0].title, 's3', '无 cwd/title 时回退到 id');
        assert.equal(secondBody.data.nextCursor, null);

        const liveOnly = await fetch(`${server.base}/tasks?status=live`, { headers: auth() });
        const liveBody = await liveOnly.json();
        assert.deepEqual(liveBody.data.items.map((item) => item.id), ['s1']);
    } finally {
        await server.close();
    }
});

test('GET /tasks 非法游标 / 非法 limit / agentId 过滤 → 400', async () => {
    const server = await startServer(tasksHandler);
    try {
        const cursor = await fetch(`${server.base}/tasks?cursor=bogus`, { headers: auth() });
        assert.equal(cursor.status, 400);
        const cursorBody = await cursor.json();
        assert.equal(cursorBody.error.code, 'VALIDATION_FAILED');
        assert.equal(cursorBody.error.details.reason, 'INVALID_CURSOR');

        const limit = await fetch(`${server.base}/tasks?limit=0`, { headers: auth() });
        assert.equal(limit.status, 400);
        assert.equal((await limit.json()).error.code, 'VALIDATION_FAILED');

        const agent = await fetch(`${server.base}/tasks?agentId=a1`, { headers: auth() });
        assert.equal(agent.status, 400);
        assert.equal((await agent.json()).error.code, 'VALIDATION_FAILED');
    } finally {
        await server.close();
    }
});

test('GET /tasks/{id} 返回 overview + messages，subtasks/outputs 标 UNSUPPORTED', async () => {
    const server = await startServer(tasksHandler);
    try {
        const res = await fetch(`${server.base}/tasks/s1`, { headers: auth() });
        assert.equal(res.status, 200);
        const body = await res.json();
        assert.equal(body.availability.status, 'partial');
        assert.ok(body.availability.reasons.includes('UNSUPPORTED'));

        assert.equal(body.data.overview.availability.status, 'ready');
        assert.equal(body.data.overview.title, '修工作台');
        assert.equal(body.data.overview.status, 'live');

        assert.equal(body.data.messages.availability.status, 'ready');
        assert.equal(body.data.messages.items.length, 2);
        assert.equal(body.data.messages.items[0].title, '帮我修 bug');
        assert.equal(body.data.messages.items[0].subtitle.startsWith('user'), true);
        assert.equal(body.data.messages.items[1].title, '好的，先看日志');
        assert.equal(body.data.messages.items[1].subtitle.startsWith('assistant'), true);

        for (const key of ['subtasks', 'outputs']) {
            assert.equal(body.data[key].availability.status, 'unavailable');
            assert.deepEqual(body.data[key].availability.reasons, ['UNSUPPORTED']);
            assert.equal(body.data[key].items, null);
        }
    } finally {
        await server.close();
    }
});

test('GET /tasks/{未知 id} → 404；/inbox 仍为 503（能力未实现）', async () => {
    const server = await startServer(tasksHandler);
    try {
        const missing = await fetch(`${server.base}/tasks/nope`, { headers: auth() });
        assert.equal(missing.status, 404);
        assert.equal((await missing.json()).error.code, 'NOT_FOUND');

        const inbox = await fetch(`${server.base}/inbox`, { headers: auth() });
        assert.equal(inbox.status, 503);
        const inboxBody = await inbox.json();
        assert.equal(inboxBody.error.code, 'CAPABILITY_UNAVAILABLE');
        assert.equal(inboxBody.error.details.reason, 'UNSUPPORTED');
    } finally {
        await server.close();
    }
});

test('插件 apply 注入 sessionQuery 后 /tasks 可用', async () => {
    const routes = [];
    const fakeCtx = {
        effect(fn) {
            return fn();
        },
        webServer: {
            register(route) {
                routes.push(route);
                return () => {};
            }
        },
        sessionQuery: fakeSessionQuery()
    };
    apply(fakeCtx, { hostId: 'host-plugin-2', tokens: [{ token: READ_TOKEN, scope: 'read' }] });
    assert.equal(routes.length, 1);

    const server = await startServer(routes[0].handler);
    try {
        const meta = await fetch(`${server.base}/meta`, { headers: auth() });
        const metaBody = await meta.json();
        assert.equal(metaBody.data.capabilities.tasks.status, 'ready');
        const tasks = await fetch(`${server.base}/tasks`, { headers: auth() });
        assert.equal(tasks.status, 200);
        const tasksBody = await tasks.json();
        assert.equal(tasksBody.data.items.length, 3);
    } finally {
        await server.close();
    }
});

// ---------- v0.3 写路径：派活 / 任务动作 ----------

function fakeSessionController() {
    const calls = { create: [], prompt: [], cancel: [], rename: [], state: [] };
    return {
        calls,
        create: async (request) => {
            calls.create.push(request);
            return { sessionId: 's-new' };
        },
        prompt: async (request) => {
            calls.prompt.push(request);
            return { accepted: true };
        },
        cancel: async (request) => {
            calls.cancel.push(request);
            return { accepted: true };
        },
        rename: async (request) => {
            calls.rename.push(request);
            return { title: request.title, seq: 1 };
        },
        state: async (request) => {
            calls.state.push(request);
            return { cursor: 7, active: true, running: true, queue: [], pendingInput: [] };
        }
    };
}

function makeWriteHandler(controller = fakeSessionController()) {
    const handler = createAdapterHandler({
        hostId: 'host-write',
        tokens: [
            { token: READ_TOKEN, scope: 'read' },
            { token: WRITE_TOKEN, scope: 'write' }
        ],
        services: { sessionQuery: fakeSessionQuery(), sessionController: controller }
    });
    return { handler, controller };
}

const postDispatch = (base, body, key, token = WRITE_TOKEN) =>
    fetch(`${base}/dispatch`, {
        method: 'POST',
        headers: {
            ...auth(token),
            ...(token === WRITE_TOKEN ? { 'content-type': 'application/json' } : {}),
            ...(key ? { 'Idempotency-Key': key } : {})
        },
        body: JSON.stringify(body)
    });

test('/meta 在接上 sessionController 后声明 dispatch 可写、tasks 可写', async () => {
    const { handler } = makeWriteHandler();
    const server = await startServer(handler);
    try {
        const res = await fetch(`${server.base}/meta`, { headers: auth() });
        const body = await res.json();
        assert.equal(body.data.capabilities.dispatch.status, 'ready');
        assert.equal(body.data.capabilities.dispatch.writable, true);
        assert.equal(body.data.capabilities.tasks.writable, true);
        assert.equal(body.data.capabilities.approvals.status, 'unavailable');
        assert.deepEqual(body.data.capabilities.approvals.reasons, ['NO_PROVIDER']);
    } finally {
        await server.close();
    }
});

test('POST /dispatch：read token → 403；缺 Idempotency-Key → 400 IDEMPOTENCY_KEY_REQUIRED', async () => {
    const { handler, controller } = makeWriteHandler();
    const server = await startServer(handler);
    try {
        const forbidden = await postDispatch(server.base, { goal: '修 bug' }, 'k-1', READ_TOKEN);
        assert.equal(forbidden.status, 403);
        assert.equal((await forbidden.json()).error.code, 'FORBIDDEN');

        const noKey = await postDispatch(server.base, { goal: '修 bug' }, null);
        assert.equal(noKey.status, 400);
        const noKeyBody = await noKey.json();
        assert.equal(noKeyBody.error.code, 'VALIDATION_FAILED');
        assert.equal(noKeyBody.error.details.reason, 'IDEMPOTENCY_KEY_REQUIRED');
        assert.equal(controller.calls.create.length, 0, '未通过校验不得创建会话');
    } finally {
        await server.close();
    }
});

test('POST /dispatch：创建会话 + 投提示词，返回 taskId；同键同体重放返回首次响应', async () => {
    const { handler, controller } = makeWriteHandler();
    const server = await startServer(handler);
    try {
        const first = await postDispatch(server.base, { goal: '  把收件箱做出来  ', title: '收件箱' }, 'k-dispatch-1');
        assert.equal(first.status, 201);
        const firstBody = await first.json();
        assert.equal(firstBody.data.taskId, 's-new');
        assert.equal(firstBody.availability.status, 'ready');
        assert.equal(controller.calls.create.length, 1);
        assert.equal(controller.calls.prompt.length, 1);
        assert.equal(controller.calls.prompt[0].sessionId, 's-new');
        assert.equal(controller.calls.prompt[0].mode, 'queue');
        assert.deepEqual(controller.calls.prompt[0].content, [{ type: 'text', text: '把收件箱做出来' }]);
        assert.equal(controller.calls.rename[0].title, '收件箱');

        const replay = await postDispatch(server.base, { goal: '把收件箱做出来', title: '收件箱' }, 'k-dispatch-1');
        assert.equal(replay.status, 201);
        assert.equal(replay.headers.get('idempotency-replayed'), 'true');
        assert.equal((await replay.json()).data.taskId, 's-new');
        assert.equal(controller.calls.create.length, 1, '重放不得再建会话');
    } finally {
        await server.close();
    }
});

test('POST /dispatch：同键异体 → 409 CONFLICT IDEMPOTENCY_KEY_REUSED', async () => {
    const { handler } = makeWriteHandler();
    const server = await startServer(handler);
    try {
        await postDispatch(server.base, { goal: '任务 A' }, 'k-dispatch-2');
        const conflict = await postDispatch(server.base, { goal: '任务 B' }, 'k-dispatch-2');
        assert.equal(conflict.status, 409);
        const body = await conflict.json();
        assert.equal(body.error.code, 'CONFLICT');
        assert.equal(body.error.details.reason, 'IDEMPOTENCY_KEY_REUSED');
    } finally {
        await server.close();
    }
});

test('POST /dispatch：goal 必填 / 超长 / 未知字段 → 400 带原因码', async () => {
    const { handler, controller } = makeWriteHandler();
    const server = await startServer(handler);
    try {
        const empty = await postDispatch(server.base, { goal: '   ' }, 'k-g-1');
        assert.equal(empty.status, 400);
        assert.equal((await empty.json()).error.details.reason, 'GOAL_REQUIRED');

        const long = await postDispatch(server.base, { goal: 'x'.repeat(2001) }, 'k-g-2');
        assert.equal(long.status, 400);
        assert.equal((await long.json()).error.details.reason, 'GOAL_TOO_LONG');

        const unknown = await postDispatch(server.base, { goal: '合法', budget: 10 }, 'k-g-3');
        assert.equal(unknown.status, 400);
        assert.equal((await unknown.json()).error.code, 'UNSUPPORTED_FIELD');

        assert.equal(controller.calls.create.length, 0);
    } finally {
        await server.close();
    }
});

test('POST /dispatch：宿主拒收提示词 → 502，且不落幂等回执（可重试）', async () => {
    const controller = fakeSessionController();
    controller.prompt = async () => {
        throw new Error('agent busy');
    };
    const { handler } = makeWriteHandler(controller);
    const server = await startServer(handler);
    try {
        const failed = await postDispatch(server.base, { goal: '会失败的任务' }, 'k-fail-1');
        assert.equal(failed.status, 502);
        const body = await failed.json();
        assert.equal(body.error.code, 'UPSTREAM_UNAVAILABLE');
        assert.equal(body.error.details.taskId, 's-new');
        assert.equal(failed.headers.get('idempotency-replayed'), null);
    } finally {
        await server.close();
    }
});

const postAction = (base, taskId, body, key, token = WRITE_TOKEN) =>
    fetch(`${base}/tasks/${taskId}/actions`, {
        method: 'POST',
        headers: {
            ...auth(token),
            'content-type': 'application/json',
            ...(key ? { 'Idempotency-Key': key } : {})
        },
        body: JSON.stringify(body)
    });

test('POST /tasks/{id}/actions：stop 取消回合并回 taskVersion', async () => {
    const { handler, controller } = makeWriteHandler();
    const server = await startServer(handler);
    try {
        const res = await postAction(server.base, 's1', { action: 'stop', expectedVersion: 7 }, 'k-stop-1');
        assert.equal(res.status, 200);
        const body = await res.json();
        assert.equal(body.data.taskId, 's1');
        assert.equal(body.data.action, 'stop');
        assert.equal(body.data.taskVersion, 7);
        assert.equal(controller.calls.cancel.length, 1);
        assert.equal(controller.calls.cancel[0].sessionId, 's1');

        const replay = await postAction(server.base, 's1', { action: 'stop', expectedVersion: 7 }, 'k-stop-1');
        assert.equal(replay.status, 200);
        assert.equal(replay.headers.get('idempotency-replayed'), 'true');
        assert.equal(controller.calls.cancel.length, 1, '重放不得再取消一次');
    } finally {
        await server.close();
    }
});

test('POST /tasks/{id}/actions：版本不一致 → 409 VERSION_CONFLICT；pause → 503；缺版本 → 400', async () => {
    const { handler, controller } = makeWriteHandler();
    const server = await startServer(handler);
    try {
        const conflict = await postAction(server.base, 's1', { action: 'stop', expectedVersion: 3 }, 'k-c-1');
        assert.equal(conflict.status, 409);
        const conflictBody = await conflict.json();
        assert.equal(conflictBody.error.code, 'CONFLICT');
        assert.equal(conflictBody.error.details.reason, 'VERSION_CONFLICT');
        assert.equal(conflictBody.error.details.currentVersion, 7);
        assert.equal(controller.calls.cancel.length, 0, '版本冲突不得取消');

        const pause = await postAction(server.base, 's1', { action: 'pause', expectedVersion: 7 }, 'k-p-1');
        assert.equal(pause.status, 503);
        assert.equal((await pause.json()).error.details.reason, 'UNSUPPORTED');

        const missingVersion = await postAction(server.base, 's1', { action: 'stop' }, 'k-m-1');
        assert.equal(missingVersion.status, 400);
        assert.equal(
            (await missingVersion.json()).error.details.reason,
            'EXPECTED_VERSION_REQUIRED'
        );

        const notFound = await postAction(server.base, 'nope', { action: 'stop', expectedVersion: 7 }, 'k-n-1');
        assert.equal(notFound.status, 404);
    } finally {
        await server.close();
    }
});

// ---------- 契约 minor 扩展：追加消息 ----------

const postMessage = (base, taskId, body, key, token = WRITE_TOKEN) =>
    fetch(`${base}/tasks/${taskId}/messages`, {
        method: 'POST',
        headers: {
            ...auth(token),
            'content-type': 'application/json',
            ...(key ? { 'Idempotency-Key': key } : {})
        },
        body: JSON.stringify(body)
    });

test('POST /tasks/{id}/messages：投递消息到既有会话，同键同体重放不重复投递', async () => {
    const { handler, controller } = makeWriteHandler();
    const server = await startServer(handler);
    try {
        const res = await postMessage(server.base, 's1', { text: '接着做第二步' }, 'k-msg-1');
        assert.equal(res.status, 200);
        const body = await res.json();
        assert.equal(body.data.taskId, 's1');
        assert.equal(body.data.accepted, true);
        assert.equal(controller.calls.prompt.length, 1);
        assert.deepEqual(controller.calls.prompt[0].content, [{ type: 'text', text: '接着做第二步' }]);
        assert.equal(controller.calls.prompt[0].mode, 'queue');

        const replay = await postMessage(server.base, 's1', { text: '接着做第二步' }, 'k-msg-1');
        assert.equal(replay.headers.get('idempotency-replayed'), 'true');
        assert.equal(controller.calls.prompt.length, 1, '重放不得重复投递');
    } finally {
        await server.close();
    }
});

test('POST /tasks/{id}/messages：缺 text → 400；缺幂等键 → 400；read token → 403；未知任务 → 404', async () => {
    const { handler, controller } = makeWriteHandler();
    const server = await startServer(handler);
    try {
        const empty = await postMessage(server.base, 's1', { text: '   ' }, 'k-msg-2');
        assert.equal(empty.status, 400);
        assert.equal((await empty.json()).error.details.reason, 'MESSAGE_REQUIRED');

        const noKey = await postMessage(server.base, 's1', { text: '你好' }, null);
        assert.equal(noKey.status, 400);
        assert.equal((await noKey.json()).error.details.reason, 'IDEMPOTENCY_KEY_REQUIRED');

        const forbidden = await postMessage(server.base, 's1', { text: '你好' }, 'k-msg-3', READ_TOKEN);
        assert.equal(forbidden.status, 403);

        const notFound = await postMessage(server.base, 'nope', { text: '你好' }, 'k-msg-4');
        assert.equal(notFound.status, 404);
        assert.equal(controller.calls.prompt.length, 0);
    } finally {
        await server.close();
    }
});

// ---------- v0.7：/events 游标轮询 ----------
function mutableSessionQuery() {
    const state = {
        sessions: [{ header: { id: 's1', createdAt: Date.UTC(2026, 11, 20) }, live: true, persisted: true }]
    };
    return {
        state,
        query: {
            listSessions: async () => state.sessions,
            readTitleSnapshots: async (ids) =>
                ids.map((id) => ({ sessionId: id, status: 'fulfilled', value: { session: { id } } })),
            readSurface: async (id) => ({ session: { id }, events: [] })
        }
    };
}

test('GET /events：首调建基线，之后按快照差分给增量，游标断档给 gap', async () => {
    const fixture = mutableSessionQuery();
    const handler = createAdapterHandler({
        hostId: 'host-events',
        tokens: [{ token: READ_TOKEN, scope: 'read' }],
        services: { sessionQuery: fixture.query }
    });
    const server = await startServer(handler);
    try {
        const first = await (await fetch(`${server.base}/events`, { headers: auth() })).json();
        assert.deepEqual(first.data.events, [], '首调只建基线，不把存量任务当新事件');
        assert.equal(first.data.gap, false);
        assert.equal(first.data.nextCursor, 'ev:0');

        fixture.state.sessions.push({
            header: { id: 's2', createdAt: Date.UTC(2026, 11, 21) },
            live: false,
            persisted: true
        });
        const second = await (await fetch(`${server.base}/events?cursor=ev:0`, { headers: auth() })).json();
        assert.equal(second.data.events.length, 1);
        assert.equal(second.data.events[0].type, 'task.created');
        assert.equal(second.data.events[0].payload.taskId, 's2');
        assert.equal(second.data.nextCursor, 'ev:1');

        fixture.state.sessions[0].live = false;
        const third = await (await fetch(`${server.base}/events?cursor=ev:1`, { headers: auth() })).json();
        assert.equal(third.data.events[0].type, 'task.updated');
        assert.equal(third.data.events[0].payload.previousStatus, 'live');

        const stale = await (await fetch(`${server.base}/events?cursor=ev:99`, { headers: auth() })).json();
        assert.equal(stale.data.gap, true, '游标超前（适配层重启）按断档处理，不报错卡死轮询');

        const bad = await fetch(`${server.base}/events?cursor=oops`, { headers: auth() });
        assert.equal(bad.status, 400);
        assert.equal((await bad.json()).error.details.reason, 'INVALID_CURSOR');

        const meta = await (await fetch(`${server.base}/meta`, { headers: auth() })).json();
        assert.equal(meta.data.capabilities.events.status, 'ready');
        assert.deepEqual(meta.data.capabilities.approvals.reasons, ['NO_PROVIDER']);
    } finally {
        await server.close();
    }
});

// ---------- v0.7：审批队列与决定 ----------
function fakeApprovalProvider() {
    const store = new Map([
        [
            'a1',
            {
                id: 'a1',
                title: '发布到生产',
                taskId: 's1',
                status: 'pending',
                version: 2,
                createdAt: Date.UTC(2026, 11, 21)
            }
        ]
    ]);
    const fail = (code, extra) => {
        const error = new Error(code);
        error.code = code;
        Object.assign(error, extra || {});
        throw error;
    };
    return {
        store,
        provider: {
            list: async () => [...store.values()],
            get: async (id) => store.get(id) || null,
            decide: async (id, { decision, reason, expectedVersion }) => {
                const current = store.get(id);
                if (!current) fail('NOT_FOUND');
                if (current.version !== expectedVersion) fail('VERSION_CONFLICT', { currentVersion: current.version });
                const next = {
                    ...current,
                    status: decision === 'approve' ? 'approved' : 'rejected',
                    version: current.version + 1,
                    decision,
                    ...(reason ? { reason } : {})
                };
                store.set(id, next);
                return next;
            }
        }
    };
}

const approvalHandler = () => {
    const fake = fakeApprovalProvider();
    return {
        fake,
        handler: createAdapterHandler({
            hostId: 'host-approvals',
            tokens: [
                { token: READ_TOKEN, scope: 'read' },
                { token: WRITE_TOKEN, scope: 'write' }
            ],
            services: { approvalProvider: fake.provider }
        })
    };
};

const decide = (server, body, { token = WRITE_TOKEN, key = 'idem-approval-1' } = {}) =>
    fetch(`${server.base}/approvals/a1/decision`, {
        method: 'POST',
        headers: { ...auth(token), 'content-type': 'application/json', ...(key ? { 'Idempotency-Key': key } : {}) },
        body: JSON.stringify(body)
    });

test('审批：队列/详情可读，缺提供方时 503 NO_PROVIDER', async () => {
    const { handler } = approvalHandler();
    const server = await startServer(handler);
    try {
        const list = await (await fetch(`${server.base}/approvals`, { headers: auth() })).json();
        assert.equal(list.data.items.length, 1);
        assert.equal(list.data.items[0].status, 'pending');
        assert.equal(list.data.items[0].version, 2);

        const detail = await (await fetch(`${server.base}/approvals/a1`, { headers: auth() })).json();
        assert.equal(detail.data.approval.title, '发布到生产');

        const missing = await fetch(`${server.base}/approvals/nope`, { headers: auth() });
        assert.equal(missing.status, 404);

        const meta = await (await fetch(`${server.base}/meta`, { headers: auth() })).json();
        assert.equal(meta.data.capabilities.approvals.status, 'ready');
        assert.equal(meta.data.capabilities.approvals.writable, true);
    } finally {
        await server.close();
    }

    const bare = createAdapterHandler({ hostId: 'host-bare', tokens: [{ token: READ_TOKEN, scope: 'read' }] });
    const bareServer = await startServer(bare);
    try {
        const res = await fetch(`${bareServer.base}/approvals`, { headers: auth() });
        assert.equal(res.status, 503);
        assert.equal((await res.json()).error.details.reason, 'NO_PROVIDER');
    } finally {
        await bareServer.close();
    }
});

test('审批决定：作用域/幂等键/必填校验/版本冲突/成功后重放', async () => {
    const { handler, fake } = approvalHandler();
    const server = await startServer(handler);
    try {
        assert.equal((await decide(server, { decision: 'approve', expectedVersion: 2 }, { token: READ_TOKEN })).status, 403);
        assert.equal((await decide(server, { decision: 'approve', expectedVersion: 2 }, { key: '' })).status, 400);

        const noVersion = await decide(server, { decision: 'approve' });
        assert.equal(noVersion.status, 400);
        assert.equal((await noVersion.json()).error.details.reason, 'EXPECTED_VERSION_REQUIRED');

        const noReason = await decide(server, { decision: 'reject', expectedVersion: 2 });
        assert.equal(noReason.status, 400);
        assert.equal((await noReason.json()).error.details.reason, 'REASON_REQUIRED');

        const conflict = await decide(server, { decision: 'approve', expectedVersion: 1 });
        assert.equal(conflict.status, 409);
        assert.equal((await conflict.json()).error.details.reason, 'VERSION_CONFLICT');

        const ok = await decide(server, { decision: 'approve', expectedVersion: 2 }, { key: 'idem-ok' });
        assert.equal(ok.status, 200);
        const okBody = await ok.json();
        assert.equal(okBody.data.status, 'approved');
        assert.equal(okBody.data.approvalVersion, 3);
        assert.equal(fake.store.get('a1').status, 'approved');

        const replay = await decide(server, { decision: 'approve', expectedVersion: 2 }, { key: 'idem-ok' });
        assert.equal(replay.status, 200);
        assert.equal(replay.headers.get('idempotency-replayed'), 'true');

        const again = await decide(server, { decision: 'reject', reason: '重复决定', expectedVersion: 3 }, { key: 'idem-again' });
        assert.equal(again.status, 409);
        assert.equal((await again.json()).error.details.reason, 'ACTION_NOT_ALLOWED');
    } finally {
        await server.close();
    }
});

test('v0.8 插件 apply：从宿主 ctx 取到 approvalProvider 时接线，取不到保持 NO_PROVIDER', async () => {
    const routes = [];
    const fakeApproval = fakeApprovalProvider();
    const ctxWithProvider = {
        effect(fn) {
            return fn();
        },
        webServer: {
            register(route) {
                routes.push(route);
                return () => {};
            }
        },
        get(name) {
            return name === 'approvalProvider' ? fakeApproval.provider : undefined;
        }
    };
    apply(ctxWithProvider, { hostId: 'host-wired', tokens: [{ token: READ_TOKEN, scope: 'read' }, { token: WRITE_TOKEN, scope: 'write' }] });
    const server = await startServer(routes[0].handler);
    try {
        const meta = await (await fetch(`${server.base}/meta`, { headers: auth() })).json();
        assert.equal(meta.data.capabilities.approvals.status, 'ready');
        assert.equal(meta.data.capabilities.approvals.writable, true);
        const list = await (await fetch(`${server.base}/approvals`, { headers: auth() })).json();
        assert.equal(list.data.items.length, 1);
        assert.equal(list.data.items[0].id, 'a1');
    } finally {
        await server.close();
    }

    const routesBare = [];
    apply(
        {
            effect(fn) { return fn(); },
            webServer: { register(route) { routesBare.push(route); return () => {}; } }
        },
        { hostId: 'host-bare-2', tokens: [{ token: READ_TOKEN, scope: 'read' }] }
    );
    const bareServer = await startServer(routesBare[0].handler);
    try {
        const meta = await (await fetch(`${bareServer.base}/meta`, { headers: auth() })).json();
        assert.equal(meta.data.capabilities.approvals.status, 'unavailable');
        assert.deepEqual(meta.data.capabilities.approvals.reasons, ['NO_PROVIDER']);
        const res = await fetch(`${bareServer.base}/approvals`, { headers: auth() });
        assert.equal(res.status, 503);
        assert.equal((await res.json()).error.details.reason, 'NO_PROVIDER');
    } finally {
        await bareServer.close();
    }
});

test('v0.9 X-Trace-Id：合法沿用并回传，非法/缺失重新生成，请求日志带 traceId', async () => {
    const logs = [];
    const handlerWithLog = createAdapterHandler({
        hostId: 'host-trace',
        tokens: [{ token: READ_TOKEN, scope: 'read' }],
        logger: (entry) => logs.push(entry)
    });
    const server = await startServer(handlerWithLog);
    try {
        const first = await fetch(`${server.base}/meta`, {
            headers: { ...auth(), 'X-Trace-Id': 'trace-abcdef12' }
        });
        assert.equal(first.status, 200);
        assert.equal(first.headers.get('x-trace-id'), 'trace-abcdef12');
        assert.equal(logs[0].event, 'adapter.request');
        assert.equal(logs[0].traceId, 'trace-abcdef12');

        const second = await fetch(`${server.base}/meta`, {
            headers: { ...auth(), 'X-Trace-Id': 'bad' }
        });
        const generated = second.headers.get('x-trace-id');
        assert.notEqual(generated, 'bad');
        assert.match(generated, /^[A-Za-z0-9._-]{8,64}$/);
        assert.equal(logs[1].traceId, generated);

        const third = await fetch(`${server.base}/meta`, { headers: auth() });
        assert.match(third.headers.get('x-trace-id'), /^[A-Za-z0-9._-]{8,64}$/);
    } finally {
        await server.close();
    }
});

test('只读投影：未注入三 provider 时能力 unavailable + NO_PROVIDER，三端点 503', async () => {
    const server = await startServer(handler);
    try {
        const meta = await (await fetch(`${server.base}/meta`, { headers: auth() })).json();
        for (const key of ['memory', 'persona', 'emotion']) {
            assert.equal(meta.data.capabilities[key].status, 'unavailable', `${key} 应为 unavailable`);
            assert.equal(meta.data.capabilities[key].writable, false);
            assert.deepEqual(meta.data.capabilities[key].reasons, ['NO_PROVIDER']);
        }
        for (const path of ['/memory', '/persona', '/emotion']) {
            const res = await fetch(`${server.base}${path}`, { headers: auth() });
            assert.equal(res.status, 503, `${path} 应 503`);
            const body = await res.json();
            assert.equal(body.error.code, 'CAPABILITY_UNAVAILABLE');
            assert.equal(body.error.details.reason, 'NO_PROVIDER');
            assert.equal('data' in body, false);
        }
    } finally {
        await server.close();
    }
});

test('只读投影：注入 provider 后 meta ready（不可写），三端点返回归一化投影', async () => {
    const memoryProvider = {
        get: async () => ({
            summary: '测试记忆',
            secret: 'internal-only',
            items: [
                {
                    id: 'm1',
                    text: '第一条记忆',
                    kind: 'note',
                    at: '2026-12-21T00:00:00.000Z',
                    tags: ['a', 'a', '', 'b'],
                    scope: 'global',
                    internal: 'x'
                },
                {
                    content: '第二条记忆',
                    type: 'project',
                    createdAt: Date.UTC(2026, 11, 21, 0, 0, 0),
                    tags: ['t']
                },
                { id: 'bad-1' },
                { title: '仅有标题', updatedAt: '2026-12-21T01:00:00.000Z' }
            ]
        })
    };
    const personaProvider = {
        get: async () => ({
            name: '小蓝',
            displayName: '蓝鱼',
            summary: '住在手机里的小蓝鱼',
            description: '不应被使用',
            traits: ['好奇', '好奇', '', '温和', 3],
            internal: 'secret'
        })
    };
    const emotionProvider = {
        get: async () => ({
            mood: 'calm',
            emotion: 'happy',
            state: 'ignored',
            intensity: 0.6,
            updatedAt: '2026-12-21T00:00:00.000Z',
            reason: '演示数据',
            internal: 'secret'
        })
    };
    const wired = createAdapterHandler({
        hostId: 'host-readonly',
        tokens: [{ token: READ_TOKEN, scope: 'read' }],
        services: { memoryProvider, personaProvider, emotionProvider }
    });
    const server = await startServer(wired);
    try {
        const meta = await (await fetch(`${server.base}/meta`, { headers: auth() })).json();
        for (const key of ['memory', 'persona', 'emotion']) {
            assert.equal(meta.data.capabilities[key].status, 'ready');
            assert.equal(meta.data.capabilities[key].writable, false);
            assert.deepEqual(meta.data.capabilities[key].reasons, []);
        }

        const memoryRes = await fetch(`${server.base}/memory`, { headers: auth() });
        assert.equal(memoryRes.status, 200);
        const memory = await memoryRes.json();
        assert.equal(memory.availability.status, 'ready');
        assert.equal(memory.availability.source, 'memoryProvider');
        assert.equal(memory.data.summary, '测试记忆');
        assert.deepEqual(memory.data.items, [
            {
                text: '第一条记忆',
                id: 'm1',
                kind: 'note',
                at: '2026-12-21T00:00:00.000Z',
                tags: ['a', 'b'],
                scope: 'global'
            },
            {
                text: '第二条记忆',
                kind: 'project',
                at: '2026-12-21T00:00:00.000Z',
                tags: ['t']
            },
            { text: '仅有标题', at: '2026-12-21T01:00:00.000Z' }
        ]);
        assert.equal(JSON.stringify(memory).includes('internal'), false);

        const persona = await (await fetch(`${server.base}/persona`, { headers: auth() })).json();
        assert.equal(persona.availability.source, 'personaProvider');
        assert.deepEqual(persona.data, {
            name: '小蓝',
            summary: '住在手机里的小蓝鱼',
            traits: ['好奇', '温和']
        });

        const emotion = await (await fetch(`${server.base}/emotion`, { headers: auth() })).json();
        assert.equal(emotion.availability.source, 'emotionProvider');
        assert.deepEqual(emotion.data, {
            mood: 'calm',
            intensity: 0.6,
            updatedAt: '2026-12-21T00:00:00.000Z',
            reason: '演示数据'
        });
    } finally {
        await server.close();
    }
});

test('只读投影：provider 抛错或返回非法数据 → 502 UPSTREAM_UNAVAILABLE', async () => {
    let memoryGet = async () => {
        throw new Error('memory down');
    };
    let personaGet = async () => [1, 2, 3];
    let emotionGet = async () => ({ intensity: 0.6 });
    const services = {
        memoryProvider: { get: () => memoryGet() },
        personaProvider: { get: () => personaGet() },
        emotionProvider: { get: () => emotionGet() }
    };
    const wired = createAdapterHandler({
        hostId: 'host-readonly-bad',
        tokens: [{ token: READ_TOKEN, scope: 'read' }],
        services
    });
    const server = await startServer(wired);
    try {
        const check502 = async (path) => {
            const res = await fetch(`${server.base}${path}`, { headers: auth() });
            assert.equal(res.status, 502, `${path} 应 502`);
            const body = await res.json();
            assert.equal(body.error.code, 'UPSTREAM_UNAVAILABLE');
            assert.equal('data' in body, false);
        };

        await check502('/memory');
        await check502('/persona');
        await check502('/emotion');

        memoryGet = async () => null;
        personaGet = async () => ({});
        await check502('/memory');
        emotionGet = async () => ({ mood: '', intensity: 1 });
        await check502('/emotion');
    } finally {
        await server.close();
    }
});

test('只读投影：插件 apply 从 ctx.get 取到三 provider 时接线', async () => {
    const routes = [];
    const memoryProvider = {
        get: async () => ({
            summary: '插件记忆',
            items: [{ text: '来自插件的记忆', scope: 'global' }]
        })
    };
    const personaProvider = {
        get: async () => ({ name: '小蓝', traits: ['好奇'] })
    };
    const emotionProvider = {
        get: async () => ({ mood: 'calm', intensity: 0.6 })
    };
    const providers = { memoryProvider, personaProvider, emotionProvider };
    const ctxWithProviders = {
        effect(fn) {
            return fn();
        },
        webServer: {
            register(route) {
                routes.push(route);
                return () => {};
            }
        },
        get(name) {
            return providers[name];
        }
    };
    apply(ctxWithProviders, {
        hostId: 'host-wired-readonly',
        tokens: [{ token: READ_TOKEN, scope: 'read' }]
    });
    const server = await startServer(routes[0].handler);
    try {
        const meta = await (await fetch(`${server.base}/meta`, { headers: auth() })).json();
        for (const key of ['memory', 'persona', 'emotion']) {
            assert.equal(meta.data.capabilities[key].status, 'ready');
            assert.equal(meta.data.capabilities[key].writable, false);
        }

        const memory = await (await fetch(`${server.base}/memory`, { headers: auth() })).json();
        assert.equal(memory.data.summary, '插件记忆');
        assert.equal(memory.data.items.length, 1);
        assert.equal(memory.data.items[0].text, '来自插件的记忆');

        const persona = await (await fetch(`${server.base}/persona`, { headers: auth() })).json();
        assert.equal(persona.data.name, '小蓝');
        assert.deepEqual(persona.data.traits, ['好奇']);

        const emotion = await (await fetch(`${server.base}/emotion`, { headers: auth() })).json();
        assert.equal(emotion.data.mood, 'calm');
        assert.equal(emotion.data.intensity, 0.6);
    } finally {
        await server.close();
    }
});

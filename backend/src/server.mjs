import http from 'node:http';
import { readFileSync } from 'node:fs';
import { createHmac, timingSafeEqual } from 'node:crypto';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createAuditLog } from './audit.mjs';
import { createAlertEngine } from './alerts.mjs';
import { ConfigStore } from './config.mjs';
import { createGithubAppClient } from './github.mjs';
import { createHealthChecker } from './health.mjs';
import { createLogger, resolveTraceId, TRACE_HEADER } from './log.mjs';
import { createMemoryStore } from './memory.mjs';
import { createMetrics } from './metrics.mjs';
import { createProposalPipeline } from './pipeline.mjs';
import { createTaskQueue } from './queue.mjs';
import { validateWebhookEvent } from './validate.mjs';

const PACKAGE_VERSION = JSON.parse(
    readFileSync(new URL('../package.json', import.meta.url), 'utf8')
).version;

const MAX_WEBHOOK_BYTES = 1024 * 1024;

async function readRawBody(req, maxBytes) {
    const chunks = [];
    let total = 0;
    for await (const chunk of req) {
        total += chunk.length;
        if (total > maxBytes) {
            const error = new Error('请求体过大');
            error.code = 'BODY_TOO_LARGE';
            throw error;
        }
        chunks.push(chunk);
    }
    return Buffer.concat(chunks);
}

function verifyWebhookSignature(secret, rawBody, header) {
    if (typeof header !== 'string' || !header.startsWith('sha256=')) return false;
    const expected = `sha256=${createHmac('sha256', secret).update(rawBody).digest('hex')}`;
    const given = Buffer.from(header);
    const want = Buffer.from(expected);
    if (given.length !== want.length) return false;
    return timingSafeEqual(given, want);
}

export function resolvePaths(env = process.env) {
    const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
    const configPath = env.AURALINK_CONFIG || path.join(root, 'auralink-config.json');
    const dataDir = env.AURALINK_DATA_DIR || root;
    return {
        root,
        configPath,
        dataDir,
        memoryDir: path.join(dataDir, 'agent-memory'),
        historyDir: path.join(dataDir, 'config-history')
    };
}

function sendJson(res, statusCode, payload) {
    if (res.writableEnded) return;
    const body = JSON.stringify(payload);
    res.writeHead(statusCode, {
        'content-type': 'application/json; charset=utf-8',
        'content-length': Buffer.byteLength(body),
        'cache-control': 'no-store',
        'x-content-type-options': 'nosniff'
    });
    res.end(body);
}

/**
 * 构建请求处理器与依赖（不监听端口，便于测试）。
 * 配置非法/缺失时这里会抛出 ConfigError，调用方不得带病启动。
 */
export function createApp({
    env = process.env,
    configPath,
    dataDir,
    memoryDir,
    historyDir,
    config,
    version = PACKAGE_VERSION,
    logger,
    metrics,
    clock = () => new Date(),
    startedAt,
    githubEnv = env,
    webhookSecret = env.GITHUB_WEBHOOK_SECRET || '',
    auditLog,
    githubClient,
    queue,
    alerts,
    alertSink,
    memoryStore,
    githubRateLimiter,
    githubCircuitBreaker,
    proposalGenerator,
    proposalRateLimiter,
    deferMs
} = {}) {
    const paths = resolvePaths(env);
    const effectiveConfigPath = configPath || paths.configPath;
    const effectiveDataDir = dataDir || paths.dataDir;
    const effectiveMemoryDir = memoryDir || path.join(effectiveDataDir, 'agent-memory');
    const effectiveHistoryDir = historyDir || path.join(effectiveDataDir, 'config-history');

    const configStore = new ConfigStore({
        configPath: effectiveConfigPath,
        historyDir: effectiveHistoryDir,
        clock
    });
    const loadedConfig = config || configStore.load();
    const startedAtMs = startedAt ?? clock().getTime();
    const log = logger || createLogger({ level: loadedConfig.logging.level, clock });
    const metricsRegistry =
        metrics || createMetrics({ startedAt: startedAtMs, now: () => clock().getTime() });
    const effectiveAuditLog =
        auditLog ||
        createAuditLog({
            filePath: path.join(effectiveDataDir, 'audit', 'audit.jsonl'),
            clock,
            logger: log
        });
    const effectiveAlerts =
        alerts ||
        createAlertEngine({
            now: () => clock().getTime(),
            sink: alertSink || null,
            logger: log
        });
    const effectiveQueue =
        queue ||
        createTaskQueue({
            filePath: path.join(effectiveDataDir, 'queue', 'queue.json'),
            now: () => clock().getTime(),
            logger: log
        });
    const effectiveMemoryStore =
        memoryStore ||
        createMemoryStore({
            filePath: path.join(effectiveMemoryDir, 'index.jsonl'),
            metrics: metricsRegistry,
            clock,
            logger: log
        });
    const effectiveGithubClient =
        githubClient ||
        createGithubAppClient({
            env: githubEnv,
            now: () => clock().getTime(),
            logger: log,
            rateLimiter: githubRateLimiter,
            circuitBreaker: githubCircuitBreaker,
            onTokenIssued: (expiresAtMs) => effectiveAlerts.record('github_token', { expiresAtMs })
        });
    const effectivePipeline = createProposalPipeline({
        queue: effectiveQueue,
        generator: proposalGenerator || null,
        github: effectiveGithubClient,
        audit: effectiveAuditLog,
        metrics: metricsRegistry,
        alerts: effectiveAlerts,
        config: loadedConfig,
        logger: log,
        rateLimiter: proposalRateLimiter || null,
        ...(deferMs !== undefined ? { deferMs } : {}),
        now: () => clock().getTime()
    });
    const health = createHealthChecker({
        version,
        startedAt: startedAtMs,
        now: () => clock().getTime(),
        getConfig: () => loadedConfig,
        memoryDir: effectiveMemoryDir,
        githubEnv,
        githubCheck: () => effectiveGithubClient.checkConnectivity()
    });

    async function handler(req, res) {
        const startedNs = process.hrtime.bigint();
        const traceId = resolveTraceId(req.headers[TRACE_HEADER]);
        res.setHeader('x-trace-id', traceId);
        res.setHeader('x-content-type-options', 'nosniff');

        let pathname = '/';
        let method = 'GET';
        let statusCode = 500;
        try {
            let url;
            try {
                url = new URL(req.url || '/', 'http://localhost');
            } catch {
                statusCode = 400;
                sendJson(res, 400, {
                    error: { code: 'BAD_REQUEST', message: '请求 URL 非法', traceId }
                });
                return;
            }
            pathname = url.pathname;
            method = (req.method || 'GET').toUpperCase();

            if (pathname === '/health') {
                if (method !== 'GET') {
                    statusCode = 405;
                    res.setHeader('allow', 'GET');
                    sendJson(res, 405, {
                        error: {
                            code: 'METHOD_NOT_ALLOWED',
                            message: '/health 只支持 GET',
                            traceId
                        }
                    });
                    return;
                }
                const result = await health.check(traceId);
                statusCode = result.statusCode;
                sendJson(res, statusCode, result.body);
                log.info('health.checked', {
                    traceId,
                    status: result.body.status,
                    httpStatus: result.statusCode
                });
                return;
            }

            if (pathname === '/metrics') {
                if (method !== 'GET') {
                    statusCode = 405;
                    res.setHeader('allow', 'GET');
                    sendJson(res, 405, {
                        error: {
                            code: 'METHOD_NOT_ALLOWED',
                            message: '/metrics 只支持 GET',
                            traceId
                        }
                    });
                    return;
                }
                statusCode = 200;
                sendJson(res, 200, metricsRegistry.snapshot());
                return;
            }

            if (pathname === '/github/webhook') {
                if (method !== 'POST') {
                    statusCode = 405;
                    res.setHeader('allow', 'POST');
                    sendJson(res, 405, {
                        error: { code: 'METHOD_NOT_ALLOWED', message: '/github/webhook 只支持 POST', traceId }
                    });
                    return;
                }
                let rawBody;
                try {
                    rawBody = await readRawBody(req, MAX_WEBHOOK_BYTES);
                } catch (error) {
                    if (error?.code === 'BODY_TOO_LARGE') {
                        effectiveAlerts.record('webhook_error', { reason: 'BODY_TOO_LARGE', traceId });
                        statusCode = 413;
                        sendJson(res, 413, {
                            error: {
                                code: 'VALIDATION_FAILED',
                                message: 'Webhook 请求体超过 1MB',
                                details: { reason: 'BODY_TOO_LARGE' },
                                traceId
                            }
                        });
                        return;
                    }
                    throw error;
                }
                if (!webhookSecret) {
                    statusCode = 503;
                    sendJson(res, 503, {
                        error: {
                            code: 'CAPABILITY_UNAVAILABLE',
                            message: 'Webhook 未配置校验密钥',
                            details: { reason: 'WEBHOOK_NOT_CONFIGURED' },
                            traceId
                        }
                    });
                    return;
                }
                if (!verifyWebhookSignature(webhookSecret, rawBody, req.headers['x-hub-signature-256'])) {
                    effectiveAlerts.record('webhook_error', { reason: 'INVALID_SIGNATURE', traceId });
                    statusCode = 401;
                    sendJson(res, 401, {
                        error: { code: 'INVALID_SIGNATURE', message: 'Webhook 签名校验失败', traceId }
                    });
                    return;
                }
                let payload;
                try {
                    payload = JSON.parse(rawBody.toString('utf8'));
                } catch {
                    effectiveAlerts.record('webhook_error', { reason: 'INVALID_JSON', traceId });
                    statusCode = 400;
                    sendJson(res, 400, {
                        error: {
                            code: 'VALIDATION_FAILED',
                            message: 'Webhook 请求体不是合法 JSON',
                            details: { reason: 'INVALID_JSON' },
                            traceId
                        }
                    });
                    return;
                }
                const event = req.headers['x-github-event'];
                const validation = validateWebhookEvent(event, payload);
                if (!validation.ok) {
                    effectiveAlerts.record('webhook_error', {
                        reason: validation.errors[0].code,
                        traceId
                    });
                    statusCode = 400;
                    sendJson(res, 400, {
                        error: {
                            code: 'VALIDATION_FAILED',
                            message: validation.errors[0].message,
                            details: {
                                reason: validation.errors[0].code,
                                errors: validation.errors.slice(0, 10)
                            },
                            traceId
                        }
                    });
                    return;
                }
                const action = typeof payload.action === 'string' ? payload.action : null;
                const deliveryId =
                    typeof req.headers['x-github-delivery'] === 'string'
                        ? req.headers['x-github-delivery'].slice(0, 128)
                        : null;
                const repo =
                    typeof payload.repository?.full_name === 'string'
                        ? payload.repository.full_name
                        : null;
                const prNumber =
                    payload.pull_request?.number ?? payload.issue?.number ?? null;
                const sender = typeof payload.sender?.login === 'string' ? payload.sender.login : null;
                try {
                    effectiveAuditLog.append({
                        actor: sender || 'github',
                        action: 'webhook.received',
                        object: `${event}${action ? `:${action}` : ''}${deliveryId ? ` · ${deliveryId}` : ''}`,
                        detail: { traceId, event, action, deliveryId, repo, prNumber }
                    });
                } catch (error) {
                    log.error('webhook.audit_failed', { traceId, error });
                    statusCode = 500;
                    sendJson(res, 500, {
                        error: { code: 'INTERNAL', message: '审计日志写入失败', traceId }
                    });
                    return;
                }
                log.info('webhook.received', {
                    traceId,
                    event,
                    action,
                    deliveryId,
                    repo,
                    prNumber,
                    sender
                });
                let reviewResult = { handled: false };
                try {
                    reviewResult = effectivePipeline.handleReviewEvent({ event, action, payload, traceId });
                } catch (error) {
                    log.error('webhook.pipeline_failed', { traceId, error });
                }
                if (reviewResult?.handled) {
                    log.info('webhook.handled', { traceId, kind: reviewResult.kind });
                }
                statusCode = 202;
                sendJson(res, 202, {
                    accepted: true,
                    traceId,
                    event,
                    action,
                    deliveryId,
                    repo,
                    prNumber,
                    handled: reviewResult?.handled ? reviewResult.kind : null
                });
                return;
            }

            statusCode = 404;
            sendJson(res, 404, {
                error: { code: 'NOT_FOUND', message: `未知路径：${pathname}`, traceId }
            });
        } catch (error) {
            statusCode = 500;
            log.error('request.failed', { traceId, error });
            sendJson(res, 500, {
                error: { code: 'INTERNAL', message: '后端内部错误', traceId }
            });
        } finally {
            const durationMs =
                Math.round((Number(process.hrtime.bigint() - startedNs) / 1e6) * 1000) / 1000;
            log.info('http.request', { traceId, method, path: pathname, status: statusCode, durationMs });
        }
    }

    return {
        handler,
        version,
        config: loadedConfig,
        configStore,
        logger: log,
        metrics: metricsRegistry,
        health,
        auditLog: effectiveAuditLog,
        githubClient: effectiveGithubClient,
        queue: effectiveQueue,
        alerts: effectiveAlerts,
        memoryStore: effectiveMemoryStore,
        pipeline: effectivePipeline,
        paths: {
            configPath: effectiveConfigPath,
            dataDir: effectiveDataDir,
            memoryDir: effectiveMemoryDir,
            historyDir: effectiveHistoryDir,
            auditFile: effectiveAuditLog.filePath
        }
    };
}

export async function startServer({
    host,
    port,
    env = process.env,
    ...appOptions
} = {}) {
    const app = createApp({ env, ...appOptions });
    const listenHost = host || env.BACKEND_HOST || '127.0.0.1';
    const listenPort =
        port !== undefined ? port : Number(env.BACKEND_PORT !== undefined ? env.BACKEND_PORT : 8787);
    if (!Number.isInteger(listenPort) || listenPort < 0 || listenPort > 65535) {
        throw new Error(`BACKEND_PORT 非法：${listenPort}`);
    }

    const server = http.createServer(app.handler);
    await new Promise((resolve, reject) => {
        server.once('error', reject);
        server.listen(listenPort, listenHost, resolve);
    });
    const address = server.address();
    const actualPort = typeof address === 'object' && address ? address.port : listenPort;
    app.logger.info('server.started', {
        host: listenHost,
        port: actualPort,
        version: app.version
    });

    const close = () =>
        new Promise((resolve, reject) => {
            server.close((error) => (error ? reject(error) : resolve()));
            if (typeof server.closeAllConnections === 'function') server.closeAllConnections();
        });

    return {
        ...app,
        server,
        host: listenHost,
        port: actualPort,
        url: `http://${listenHost}:${actualPort}`,
        close
    };
}

export async function main() {
    try {
        const app = await startServer({ env: process.env });
        let closing = false;
        const shutdown = async (signal) => {
            if (closing) return;
            closing = true;
            app.logger.info('server.stopping', { signal });
            try {
                await app.close();
                process.exit(0);
            } catch (error) {
                app.logger.error('server.stop_failed', { error });
                process.exit(1);
            }
        };
        process.on('SIGINT', () => shutdown('SIGINT'));
        process.on('SIGTERM', () => shutdown('SIGTERM'));
    } catch (error) {
        const logger = createLogger({ level: 'error', stream: process.stderr });
        logger.error('server.start_failed', {
            code: error?.code || 'START_FAILED',
            message: error?.message || String(error)
        });
        process.exitCode = 1;
    }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
    main();
}

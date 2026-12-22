import http from 'node:http';
import { readFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { ConfigStore } from './config.mjs';
import { createHealthChecker } from './health.mjs';
import { createLogger, resolveTraceId, TRACE_HEADER } from './log.mjs';
import { createMetrics } from './metrics.mjs';

const PACKAGE_VERSION = JSON.parse(
    readFileSync(new URL('../package.json', import.meta.url), 'utf8')
).version;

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
    githubEnv = env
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
    const health = createHealthChecker({
        version,
        startedAt: startedAtMs,
        now: () => clock().getTime(),
        getConfig: () => loadedConfig,
        memoryDir: effectiveMemoryDir,
        githubEnv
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
        paths: {
            configPath: effectiveConfigPath,
            dataDir: effectiveDataDir,
            memoryDir: effectiveMemoryDir,
            historyDir: effectiveHistoryDir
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

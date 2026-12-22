import { createPrivateKey, randomUUID } from 'node:crypto';
import {
    existsSync,
    readFileSync,
    rmSync,
    statSync,
    writeFileSync
} from 'node:fs';
import path from 'node:path';
import { validateConfig } from './config.mjs';

function checkAgent(startedAt, now) {
    const uptimeSeconds = Math.max(0, Math.floor((now() - startedAt) / 1000));
    return {
        status: 'ok',
        detail: `pid ${process.pid} · uptime ${uptimeSeconds}s`
    };
}

function checkConfig(getConfig) {
    try {
        const config = typeof getConfig === 'function' ? getConfig() : null;
        if (!config) {
            return { status: 'fail', reason: 'CONFIG_NOT_LOADED', detail: '配置尚未加载' };
        }
        const valid = validateConfig(config);
        return { status: 'ok', detail: `version ${valid.version}` };
    } catch (error) {
        return {
            status: 'fail',
            reason: error?.code || 'CONFIG_INVALID',
            detail: error?.message || String(error)
        };
    }
}

function checkMemory(memoryDir) {
    if (!memoryDir) {
        return { status: 'fail', reason: 'MEMORY_DIR_MISSING', detail: '未配置记忆目录' };
    }
    try {
        if (!existsSync(memoryDir) || !statSync(memoryDir).isDirectory()) {
            return { status: 'fail', reason: 'MEMORY_DIR_MISSING', detail: memoryDir };
        }
        const probePath = path.join(memoryDir, `.health-probe-${process.pid}-${randomUUID()}.tmp`);
        try {
            writeFileSync(probePath, 'health-probe', 'utf8');
            const readBack = readFileSync(probePath, 'utf8');
            if (readBack !== 'health-probe') {
                return { status: 'fail', reason: 'MEMORY_READBACK_MISMATCH', detail: memoryDir };
            }
        } finally {
            rmSync(probePath, { force: true });
        }
        return { status: 'ok', detail: `${memoryDir} 可读写` };
    } catch (error) {
        return {
            status: 'fail',
            reason: 'MEMORY_UNWRITABLE',
            detail: error?.code || error?.message || String(error)
        };
    }
}

function checkGithub(env) {
    const appId = typeof env.GITHUB_APP_ID === 'string' ? env.GITHUB_APP_ID.trim() : '';
    const installationId =
        typeof env.GITHUB_INSTALLATION_ID === 'string' ? env.GITHUB_INSTALLATION_ID.trim() : '';
    const missing = [];
    if (!appId) missing.push('GITHUB_APP_ID');
    if (!installationId) missing.push('GITHUB_INSTALLATION_ID');

    let keyText = '';
    const inlineKey = typeof env.GITHUB_APP_PRIVATE_KEY === 'string' ? env.GITHUB_APP_PRIVATE_KEY.trim() : '';
    const keyFile =
        typeof env.GITHUB_APP_PRIVATE_KEY_FILE === 'string'
            ? env.GITHUB_APP_PRIVATE_KEY_FILE.trim()
            : '';
    if (inlineKey) {
        keyText = inlineKey;
    } else if (keyFile) {
        try {
            keyText = readFileSync(keyFile, 'utf8').trim();
        } catch (error) {
            return {
                status: 'degraded',
                reason: 'INVALID_CREDENTIALS',
                detail: `无法读取私钥文件：${error?.code || 'READ_FAILED'}`
            };
        }
    } else {
        missing.push('GITHUB_APP_PRIVATE_KEY(_FILE)');
    }

    if (missing.length > 0) {
        return {
            status: 'degraded',
            reason: 'NOT_CONFIGURED',
            detail: `缺少环境变量：${missing.join('、')}`
        };
    }

    try {
        // 支持把私钥存成带字面量 \n 的单行字符串。
        createPrivateKey(keyText.replace(/\\n/g, '\n'));
    } catch {
        return {
            status: 'degraded',
            reason: 'INVALID_CREDENTIALS',
            detail: 'GitHub App 私钥不是合法 PEM'
        };
    }
    return { status: 'ok', detail: '凭证齐备（连通性探测在 M1 接入）' };
}

/**
 * 分项健康检查：agent / config / memory / github。
 * 关键项（agent/config/memory）fail → overall=fail + HTTP 503；
 * 仅 github degraded → overall=degraded + HTTP 200。
 */
export function createHealthChecker({
    version = '0.1.0',
    startedAt = Date.now(),
    now = () => Date.now(),
    getConfig,
    memoryDir,
    githubEnv = process.env,
    /** 可选：异步 GitHub 检查（M1 注入真实连通性探测）；未注入时用 M0 的本地凭证检查。 */
    githubCheck = null
} = {}) {
    async function check(traceId) {
        let github;
        if (typeof githubCheck === 'function') {
            try {
                github = await githubCheck(traceId);
            } catch (error) {
                github = {
                    status: 'degraded',
                    reason: 'UPSTREAM_ERROR',
                    detail: error?.message || String(error)
                };
            }
        } else {
            github = checkGithub(githubEnv);
        }
        const checks = {
            agent: checkAgent(startedAt, now),
            config: checkConfig(getConfig),
            memory: checkMemory(memoryDir),
            github
        };
        const critical = ['agent', 'config', 'memory'];
        const criticalFailed = critical.some((key) => checks[key].status === 'fail');
        const anyDegraded = Object.values(checks).some((item) => item.status === 'degraded');
        const status = criticalFailed ? 'fail' : anyDegraded ? 'degraded' : 'ok';
        return {
            statusCode: criticalFailed ? 503 : 200,
            body: {
                status,
                version,
                uptimeSeconds: Math.max(0, Math.floor((now() - startedAt) / 1000)),
                traceId: traceId || '-',
                checkedAt: new Date(now()).toISOString(),
                checks
            }
        };
    }

    return { check };
}

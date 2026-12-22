import { createPrivateKey, createSign } from 'node:crypto';
import { readFileSync } from 'node:fs';

export class GithubError extends Error {
    constructor(code, message, { status = null } = {}) {
        super(message);
        this.name = 'GithubError';
        this.code = code;
        this.status = status;
    }
}

function base64url(input) {
    return Buffer.from(input)
        .toString('base64')
        .replace(/=/g, '')
        .replace(/\+/g, '-')
        .replace(/\//g, '_');
}

/** 读取 GitHub App 私钥：环境变量内容或私钥文件路径；未配置返回 null。 */
export function readGithubPrivateKey(env = process.env) {
    const inline = typeof env.GITHUB_APP_PRIVATE_KEY === 'string' ? env.GITHUB_APP_PRIVATE_KEY.trim() : '';
    if (inline) return inline.replace(/\\n/g, '\n');
    const file =
        typeof env.GITHUB_APP_PRIVATE_KEY_FILE === 'string' ? env.GITHUB_APP_PRIVATE_KEY_FILE.trim() : '';
    if (!file) return null;
    try {
        return readFileSync(file, 'utf8').trim();
    } catch (error) {
        throw new GithubError('INVALID_CREDENTIALS', `无法读取 GitHub App 私钥文件：${error.code || 'READ_FAILED'}`);
    }
}

/** 读取 GitHub App 非敏感标识（App ID / Installation ID）。 */
export function readGithubIdentity(env = process.env) {
    const appId = typeof env.GITHUB_APP_ID === 'string' ? env.GITHUB_APP_ID.trim() : '';
    const installationId =
        typeof env.GITHUB_INSTALLATION_ID === 'string' ? env.GITHUB_INSTALLATION_ID.trim() : '';
    return { appId, installationId };
}

export function missingGithubEnv(env = process.env) {
    const { appId, installationId } = readGithubIdentity(env);
    const missing = [];
    if (!appId) missing.push('GITHUB_APP_ID');
    if (!installationId) missing.push('GITHUB_INSTALLATION_ID');
    const inline = typeof env.GITHUB_APP_PRIVATE_KEY === 'string' && env.GITHUB_APP_PRIVATE_KEY.trim();
    const file = typeof env.GITHUB_APP_PRIVATE_KEY_FILE === 'string' && env.GITHUB_APP_PRIVATE_KEY_FILE.trim();
    if (!inline && !file) missing.push('GITHUB_APP_PRIVATE_KEY(_FILE)');
    return missing;
}

/** 生成 GitHub App JWT（RS256，iat=now-60s，exp=now+9min）。 */
export function buildGithubAppJwt({ appId, privateKey, nowMs = Date.now() }) {
    const header = base64url(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
    const iat = Math.floor(nowMs / 1000) - 60;
    const exp = Math.floor(nowMs / 1000) + 9 * 60;
    const payload = base64url(JSON.stringify({ iat, exp, iss: String(appId) }));
    const signer = createSign('RSA-SHA256');
    signer.update(`${header}.${payload}`);
    signer.end();
    const signature = base64url(signer.sign(privateKey));
    return `${header}.${payload}.${signature}`;
}

/**
 * GitHub App 客户端（M1：JWT → installation token + 连通性检查）。
 * 私钥只从环境变量/私钥文件读取，不落日志；网络通过注入的 fetchImpl 便于测试。
 */
export function createGithubAppClient({
    env = process.env,
    fetchImpl = globalThis.fetch,
    now = () => Date.now(),
    apiBase = 'https://api.github.com',
    timeoutMs = 8000,
    logger = null
} = {}) {
    const { appId, installationId } = readGithubIdentity(env);
    let cachedToken = null;

    function isConfigured() {
        return missingGithubEnv(env).length === 0;
    }

    function privateKey() {
        const text = readGithubPrivateKey(env);
        if (!text) {
            throw new GithubError('INVALID_CREDENTIALS', '缺少 GitHub App 私钥');
        }
        try {
            return createPrivateKey(text);
        } catch {
            throw new GithubError('INVALID_CREDENTIALS', 'GitHub App 私钥不是合法 PEM');
        }
    }

    async function fetchWithTimeout(url, options) {
        const controller = new AbortController();
        const timer = setTimeout(() => controller.abort(), timeoutMs);
        try {
            return await fetchImpl(url, { ...options, signal: controller.signal });
        } catch (error) {
            if (error?.name === 'AbortError') {
                throw new GithubError('UPSTREAM_UNAVAILABLE', `GitHub API 超时（${timeoutMs}ms）`);
            }
            throw new GithubError('UPSTREAM_UNAVAILABLE', `GitHub API 不可达：${error?.message || String(error)}`);
        } finally {
            clearTimeout(timer);
        }
    }

    function mapHttpError(status, message) {
        if (status === 401) return new GithubError('INVALID_CREDENTIALS', `GitHub 认证失败：${message}`, { status });
        if (status === 403 || status === 429) {
            return new GithubError('RATE_LIMITED', `GitHub 限流或权限不足：${message}`, { status });
        }
        return new GithubError('UPSTREAM_UNAVAILABLE', `GitHub API 返回 HTTP ${status}：${message}`, { status });
    }

    /** 获取 installation token（短期、缓存到过期前 60s）；失败抛出 GithubError。 */
    async function getInstallationToken({ forceRefresh = false } = {}) {
        const missing = missingGithubEnv(env);
        if (missing.length > 0) {
            throw new GithubError('NOT_CONFIGURED', `缺少环境变量：${missing.join('、')}`);
        }
        if (!forceRefresh && cachedToken && cachedToken.expiresAtMs - 60_000 > now()) {
            return cachedToken;
        }
        const jwt = buildGithubAppJwt({ appId, privateKey: privateKey(), nowMs: now() });
        const res = await fetchWithTimeout(
            `${apiBase}/app/installations/${encodeURIComponent(installationId)}/access_tokens`,
            {
                method: 'POST',
                headers: {
                    authorization: `Bearer ${jwt}`,
                    accept: 'application/vnd.github+json',
                    'x-github-api-version': '2022-11-28',
                    'user-agent': 'AuraLink-backend'
                }
            }
        );
        let body = null;
        try {
            body = await res.json();
        } catch {
            body = null;
        }
        if (!res.ok) {
            throw mapHttpError(res.status, body?.message || '未返回错误说明');
        }
        if (typeof body?.token !== 'string' || !body.token) {
            throw new GithubError('UPSTREAM_UNAVAILABLE', 'GitHub 未返回 installation token');
        }
        const expiresAtMs = Date.parse(body.expires_at);
        cachedToken = {
            token: body.token,
            expiresAtMs: Number.isFinite(expiresAtMs) ? expiresAtMs : now() + 55 * 60 * 1000
        };
        if (logger && typeof logger.info === 'function') {
            logger.info('github.token_issued', { expiresAt: new Date(cachedToken.expiresAtMs).toISOString() });
        }
        return cachedToken;
    }

    /** /health 用：验证凭证与 GitHub 连通性；任何失败都返回 degraded 而不是抛错。 */
    async function checkConnectivity() {
        const missing = missingGithubEnv(env);
        if (missing.length > 0) {
            return {
                status: 'degraded',
                reason: 'NOT_CONFIGURED',
                detail: `缺少环境变量：${missing.join('、')}`
            };
        }
        try {
            const token = await getInstallationToken();
            return {
                status: 'ok',
                detail: `GitHub App 认证可用（token 到期 ${new Date(token.expiresAtMs).toISOString()}）`
            };
        } catch (error) {
            const code = error?.code || 'UPSTREAM_ERROR';
            const reason =
                code === 'NOT_CONFIGURED'
                    ? 'NOT_CONFIGURED'
                    : code === 'INVALID_CREDENTIALS'
                      ? 'INVALID_CREDENTIALS'
                      : code === 'RATE_LIMITED'
                        ? 'RATE_LIMITED'
                        : code === 'UPSTREAM_UNAVAILABLE'
                          ? 'UPSTREAM_UNAVAILABLE'
                          : 'UPSTREAM_ERROR';
            return { status: 'degraded', reason, detail: error?.message || String(error) };
        }
    }

    return { isConfigured, getInstallationToken, checkConnectivity };
}

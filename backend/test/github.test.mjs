import test from 'node:test';
import assert from 'node:assert/strict';
import { generateKeyPairSync, verify } from 'node:crypto';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { buildGithubAppJwt, createGithubAppClient, GithubError } from '../src/github.mjs';

function keyPair() {
    const { publicKey, privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
    return {
        publicKey,
        privatePem: privateKey.export({ type: 'pkcs8', format: 'pem' })
    };
}

test('JWT：RS256 头/载荷正确，签名可用公钥验证', () => {
    const { publicKey, privatePem } = keyPair();
    const nowMs = 1797900000000;
    const jwt = buildGithubAppJwt({ appId: '12345', privateKey: privatePem, nowMs });
    const [headerB64, payloadB64, signatureB64] = jwt.split('.');
    const header = JSON.parse(Buffer.from(headerB64, 'base64url').toString('utf8'));
    const payload = JSON.parse(Buffer.from(payloadB64, 'base64url').toString('utf8'));
    assert.equal(header.alg, 'RS256');
    assert.equal(header.typ, 'JWT');
    assert.equal(payload.iss, '12345');
    assert.equal(payload.exp - payload.iat, 600);
    assert.ok(payload.iat <= Math.floor(nowMs / 1000));
    const ok = verify(
        'RSA-SHA256',
        Buffer.from(`${headerB64}.${payloadB64}`),
        publicKey,
        Buffer.from(signatureB64, 'base64url')
    );
    assert.equal(ok, true);
});

test('installation token：签发、缓存、过期/强制刷新；连通性检查成功', async () => {
    const { privatePem } = keyPair();
    const nowMs = 1797900000000;
    let now = nowMs;
    const calls = [];
    const fetchImpl = async (url, options) => {
        calls.push({ url, options });
        return {
            ok: true,
            status: 201,
            json: async () => ({
                token: `ghs_test_${calls.length}`,
                expires_at: new Date(now + 3600_000).toISOString()
            })
        };
    };
    const client = createGithubAppClient({
        env: {
            GITHUB_APP_ID: '12345',
            GITHUB_INSTALLATION_ID: '67890',
            GITHUB_APP_PRIVATE_KEY: privatePem
        },
        fetchImpl,
        now: () => now,
        apiBase: 'https://api.example.test'
    });
    assert.equal(client.isConfigured(), true);

    const first = await client.getInstallationToken();
    assert.equal(first.token, 'ghs_test_1');
    assert.equal(calls.length, 1);
    assert.equal(calls[0].url, 'https://api.example.test/app/installations/67890/access_tokens');
    assert.equal(calls[0].options.method, 'POST');
    assert.match(calls[0].options.headers.authorization, /^Bearer [A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/);

    const cached = await client.getInstallationToken();
    assert.equal(cached.token, 'ghs_test_1');
    assert.equal(calls.length, 1);

    const forced = await client.getInstallationToken({ forceRefresh: true });
    assert.equal(forced.token, 'ghs_test_2');
    assert.equal(calls.length, 2);

    onCheck: {
        const health = await client.checkConnectivity();
        assert.equal(health.status, 'ok');
        assert.match(health.detail, /token 到期/);
    }

    // 进入过期前 60s：自动刷新
    now = nowMs + 3600_000;
    const refreshed = await client.getInstallationToken();
    assert.equal(refreshed.token, `ghs_test_${calls.length}`);
});

test('缺配置/非法私钥/401/403/网络故障映射为 degraded 原因码', async () => {
    const notConfigured = createGithubAppClient({ env: {}, fetchImpl: async () => assert.fail('不应发起请求') });
    const missing = await notConfigured.checkConnectivity();
    assert.equal(missing.status, 'degraded');
    assert.equal(missing.reason, 'NOT_CONFIGURED');
    await assert.rejects(
        () => notConfigured.getInstallationToken(),
        (error) => error instanceof GithubError && error.code === 'NOT_CONFIGURED'
    );

    const invalidKey = createGithubAppClient({
        env: { GITHUB_APP_ID: '1', GITHUB_INSTALLATION_ID: '2', GITHUB_APP_PRIVATE_KEY: 'not-a-pem' },
        fetchImpl: async () => assert.fail('不应发起请求')
    });
    const invalid = await invalidKey.checkConnectivity();
    assert.equal(invalid.reason, 'INVALID_CREDENTIALS');

    const { privatePem } = keyPair();
    const baseEnv = {
        GITHUB_APP_ID: '1',
        GITHUB_INSTALLATION_ID: '2',
        GITHUB_APP_PRIVATE_KEY: privatePem
    };

    const unauthorized = createGithubAppClient({
        env: baseEnv,
        fetchImpl: async () => ({ ok: false, status: 401, json: async () => ({ message: 'Bad credentials' }) })
    });
    assert.equal((await unauthorized.checkConnectivity()).reason, 'INVALID_CREDENTIALS');

    const limited = createGithubAppClient({
        env: baseEnv,
        fetchImpl: async () => ({ ok: false, status: 403, json: async () => ({ message: 'rate limited' }) })
    });
    assert.equal((await limited.checkConnectivity()).reason, 'RATE_LIMITED');

    const down = createGithubAppClient({
        env: baseEnv,
        fetchImpl: async () => {
            throw new Error('socket hang up');
        }
    });
    const downResult = await down.checkConnectivity();
    assert.equal(downResult.reason, 'UPSTREAM_UNAVAILABLE');

    const dir = mkdtempSync(path.join(os.tmpdir(), 'auralink-github-test-'));
    try {
        const keyFile = path.join(dir, 'app.pem');
        writeFileSync(keyFile, privatePem, 'utf8');
        const fileConfigured = createGithubAppClient({
            env: { GITHUB_APP_ID: '1', GITHUB_INSTALLATION_ID: '2', GITHUB_APP_PRIVATE_KEY_FILE: keyFile },
            fetchImpl: async () => ({
                ok: true,
                status: 201,
                json: async () => ({ token: 'ghs_file', expires_at: new Date(Date.now() + 3600_000).toISOString() })
            })
        });
        assert.equal((await fileConfigured.checkConnectivity()).status, 'ok');

        const missingFile = createGithubAppClient({
            env: { GITHUB_APP_ID: '1', GITHUB_INSTALLATION_ID: '2', GITHUB_APP_PRIVATE_KEY_FILE: path.join(dir, 'nope.pem') },
            fetchImpl: async () => assert.fail('不应发起请求')
        });
        assert.equal((await missingFile.checkConnectivity()).reason, 'INVALID_CREDENTIALS');
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

test('M2 createPullRequest：携带 installation token 调用 PR 接口；onTokenIssued 回调触发', async () => {
    const { privatePem } = keyPair();
    const nowMs = Date.parse('2026-12-22T00:40:00.000Z');
    const calls = [];
    const issued = [];
    const fetchImpl = async (url, options) => {
        calls.push({ url, options });
        if (url.endsWith('/access_tokens')) {
            return {
                ok: true,
                status: 201,
                json: async () => ({ token: 'ghs_install', expires_at: new Date(nowMs + 3600_000).toISOString() })
            };
        }
        return {
            ok: true,
            status: 201,
            json: async () => ({ number: 12, html_url: 'https://github.com/o/r/pull/12' })
        };
    };
    const client = createGithubAppClient({
        env: {
            GITHUB_APP_ID: '1',
            GITHUB_INSTALLATION_ID: '2',
            GITHUB_APP_PRIVATE_KEY: privatePem
        },
        fetchImpl,
        now: () => nowMs,
        apiBase: 'https://api.example.test',
        onTokenIssued: (expiresAtMs) => issued.push(expiresAtMs)
    });
    const pr = await client.createPullRequest({
        owner: 'o',
        repo: 'r',
        title: 'fix: demo',
        body: 'body',
        head: 'auto/ai-fix-1',
        base: 'main'
    });
    assert.equal(pr.number, 12);
    assert.equal(calls.length, 2);
    assert.equal(calls[1].url, 'https://api.example.test/repos/o/r/pulls');
    assert.equal(calls[1].options.method, 'POST');
    assert.equal(calls[1].options.headers.authorization, 'Bearer ghs_install');
    const body = JSON.parse(calls[1].options.body);
    assert.deepEqual(body, { title: 'fix: demo', body: 'body', head: 'auto/ai-fix-1', base: 'main', draft: false });
    assert.equal(issued.length, 1);
    assert.equal(issued[0], nowMs + 3600_000);

    await assert.rejects(
        () => client.createPullRequest({ owner: '', repo: 'r', title: 'x', head: 'h' }),
        (error) => error instanceof GithubError && error.code === 'VALIDATION_FAILED'
    );
});

test('M2 熔断：连续 API 失败打开熔断，health 返回 degraded CIRCUIT_OPEN', async () => {
    const { privatePem } = keyPair();
    const client = createGithubAppClient({
        env: {
            GITHUB_APP_ID: '1',
            GITHUB_INSTALLATION_ID: '2',
            GITHUB_APP_PRIVATE_KEY: privatePem
        },
        fetchImpl: async () => {
            throw new Error('socket hang up');
        },
        now: () => 1000
    });
    for (let i = 0; i < 3; i += 1) {
        const result = await client.checkConnectivity();
        assert.equal(result.reason, 'UPSTREAM_UNAVAILABLE');
    }
    assert.equal(client.circuit().state, 'open');
    const open = await client.checkConnectivity();
    assert.equal(open.reason, 'CIRCUIT_OPEN');
    await assert.rejects(
        () => client.getInstallationToken(),
        (error) => error instanceof GithubError && error.code === 'CIRCUIT_OPEN'
    );
});

test('M2 本地 GitHub 调用限流：超过配额返回 RATE_LIMITED', async () => {
    const { privatePem } = keyPair();
    const nowMs = Date.parse('2026-12-22T00:40:00.000Z');
    const fetchImpl = async (url) => {
        if (url.endsWith('/access_tokens')) {
            return {
                ok: true,
                status: 201,
                json: async () => ({ token: 'ghs_install', expires_at: new Date(nowMs + 3600_000).toISOString() })
            };
        }
        return { ok: true, status: 200, json: async () => ({ number: 1, html_url: 'https://github.com/o/r/pull/1' }) };
    };
    const client = createGithubAppClient({
        env: {
            GITHUB_APP_ID: '1',
            GITHUB_INSTALLATION_ID: '2',
            GITHUB_APP_PRIVATE_KEY: privatePem
        },
        fetchImpl,
        now: () => nowMs,
        rateLimiter: { consume: (() => {
            let used = 0;
            return () => (used++ < 2 ? { allowed: true, remaining: 0, retryAfterMs: 0 } : { allowed: false, remaining: 0, retryAfterMs: 1000 });
        })() }
    });
    const first = await client.createPullRequest({ owner: 'o', repo: 'r', title: 'a', head: 'h' });
    assert.equal(first.number, 1);
    await assert.rejects(
        () => client.createPullRequest({ owner: 'o', repo: 'r', title: 'b', head: 'h2' }),
        (error) => error instanceof GithubError && error.code === 'RATE_LIMITED'
    );
});

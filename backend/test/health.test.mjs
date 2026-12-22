import test from 'node:test';
import assert from 'node:assert/strict';
import { generateKeyPairSync } from 'node:crypto';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { createDefaultConfig } from '../src/config.mjs';
import { createHealthChecker } from '../src/health.mjs';

function tempDir() {
    return mkdtempSync(path.join(os.tmpdir(), 'auralink-health-test-'));
}

function githubKeyPair() {
    return generateKeyPairSync('rsa', { modulusLength: 2048 }).privateKey.export({
        type: 'pkcs8',
        format: 'pem'
    });
}

test('四项检查齐备；缺 GitHub 凭证时 degraded + NOT_CONFIGURED + 200', async () => {
    const dir = tempDir();
    try {
        const config = createDefaultConfig();
        const checker = createHealthChecker({
            version: '0.1.0',
            startedAt: 1000,
            now: () => 66000,
            getConfig: () => config,
            memoryDir: dir,
            githubEnv: {}
        });
        const result = await checker.check('trace-12345678');
        assert.equal(result.statusCode, 200);
        assert.equal(result.body.status, 'degraded');
        assert.equal(result.body.version, '0.1.0');
        assert.equal(result.body.traceId, 'trace-12345678');
        assert.equal(result.body.uptimeSeconds, 65);
        assert.equal(result.body.checkedAt, new Date(66000).toISOString());
        assert.deepEqual(Object.keys(result.body.checks).sort(), ['agent', 'config', 'github', 'memory']);
        assert.equal(result.body.checks.agent.status, 'ok');
        assert.equal(result.body.checks.config.status, 'ok');
        assert.equal(result.body.checks.memory.status, 'ok');
        assert.equal(result.body.checks.github.status, 'degraded');
        assert.equal(result.body.checks.github.reason, 'NOT_CONFIGURED');
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

test('GitHub 凭证齐备且 PEM 合法时 github = ok；私钥非法时 degraded', async () => {
    const dir = tempDir();
    try {
        const config = createDefaultConfig();
        const pem = githubKeyPair();
        const keyFile = path.join(dir, 'app.pem');
        writeFileSync(keyFile, pem, 'utf8');

        const okChecker = createHealthChecker({
            version: '0.1.0',
            getConfig: () => config,
            memoryDir: dir,
            githubEnv: {
                GITHUB_APP_ID: '12345',
                GITHUB_INSTALLATION_ID: '67890',
                GITHUB_APP_PRIVATE_KEY_FILE: keyFile
            }
        });
        const ok = await okChecker.check('trace-12345678');
        assert.equal(ok.statusCode, 200);
        assert.equal(ok.body.checks.github.status, 'ok');
        assert.equal(ok.body.status, 'ok');

        const inlineChecker = createHealthChecker({
            getConfig: () => config,
            memoryDir: dir,
            githubEnv: {
                GITHUB_APP_ID: '12345',
                GITHUB_INSTALLATION_ID: '67890',
                GITHUB_APP_PRIVATE_KEY: pem
            }
        });
        assert.equal((await inlineChecker.check('trace-12345678')).body.checks.github.status, 'ok');

        const badChecker = createHealthChecker({
            getConfig: () => config,
            memoryDir: dir,
            githubEnv: {
                GITHUB_APP_ID: '12345',
                GITHUB_INSTALLATION_ID: '67890',
                GITHUB_APP_PRIVATE_KEY: 'not-a-pem'
            }
        });
        const bad = await badChecker.check('trace-12345678');
        assert.equal(bad.statusCode, 200);
        assert.equal(bad.body.status, 'degraded');
        assert.equal(bad.body.checks.github.reason, 'INVALID_CREDENTIALS');
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

test('memory 目录不存在/不可写 → fail + 503', async () => {
    const dir = tempDir();
    try {
        const config = createDefaultConfig();
        const missingChecker = createHealthChecker({
            getConfig: () => config,
            memoryDir: path.join(dir, 'missing-memory'),
            githubEnv: {}
        });
        const missing = await missingChecker.check('trace-12345678');
        assert.equal(missing.statusCode, 503);
        assert.equal(missing.body.status, 'fail');
        assert.equal(missing.body.checks.memory.status, 'fail');
        assert.equal(missing.body.checks.memory.reason, 'MEMORY_DIR_MISSING');

        // 用普通文件冒充 memoryDir：探测写入失败（ENOTDIR）
        const filePath = path.join(dir, 'memory-is-a-file');
        writeFileSync(filePath, 'x', 'utf8');
        const badMemChecker = createHealthChecker({
            getConfig: () => config,
            memoryDir: filePath,
            githubEnv: {}
        });
        const badMem = await badMemChecker.check('trace-12345678');
        assert.equal(badMem.statusCode, 503);
        assert.equal(badMem.body.checks.memory.status, 'fail');
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

test('配置非法 → config fail + 503', async () => {
    const dir = tempDir();
    try {
        const checker = createHealthChecker({
            getConfig: () => ({ ...createDefaultConfig(), version: 2 }),
            memoryDir: dir,
            githubEnv: {}
        });
        const result = await checker.check('trace-12345678');
        assert.equal(result.statusCode, 503);
        assert.equal(result.body.status, 'fail');
        assert.equal(result.body.checks.config.status, 'fail');
        assert.equal(result.body.checks.config.reason, 'CONFIG_UNSUPPORTED_VERSION');
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

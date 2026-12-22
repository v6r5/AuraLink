import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {
    ConfigError,
    ConfigStore,
    createDefaultConfig,
    validateConfig
} from '../src/config.mjs';

function tempDir() {
    return mkdtempSync(path.join(os.tmpdir(), 'auralink-config-test-'));
}

test('合法配置通过校验并保持字段一致', () => {
    const config = createDefaultConfig();
    assert.deepEqual(validateConfig(config), config);
    assert.equal(validateConfig(config).limits.maxAutoFiles, 10);
});

test('未知字段/非法类型/非法版本/缺字段被拒绝并给出原因码', () => {
    const withUnknown = { ...createDefaultConfig(), extra: true };
    assert.throws(
        () => validateConfig(withUnknown),
        (error) => error instanceof ConfigError && error.code === 'CONFIG_UNKNOWN_FIELD'
    );

    const nestedUnknown = createDefaultConfig();
    nestedUnknown.limits.unknownLimit = 1;
    assert.throws(
        () => validateConfig(nestedUnknown),
        (error) => error.code === 'CONFIG_UNKNOWN_FIELD' && error.path === 'limits.unknownLimit'
    );

    const badVersion = { ...createDefaultConfig(), version: 2 };
    assert.throws(
        () => validateConfig(badVersion),
        (error) => error.code === 'CONFIG_UNSUPPORTED_VERSION'
    );

    const badType = createDefaultConfig();
    badType.features.autoScan = 'yes';
    assert.throws(
        () => validateConfig(badType),
        (error) => error.code === 'CONFIG_INVALID' && error.path === 'features.autoScan'
    );

    const badLimit = createDefaultConfig();
    badLimit.limits.maxAutoFiles = -1;
    assert.throws(
        () => validateConfig(badLimit),
        (error) => error.code === 'CONFIG_INVALID' && error.path === 'limits.maxAutoFiles'
    );

    const badLevel = createDefaultConfig();
    badLevel.logging.level = 'verbose';
    assert.throws(
        () => validateConfig(badLevel),
        (error) => error.code === 'CONFIG_INVALID' && error.path === 'logging.level'
    );

    const missing = createDefaultConfig();
    delete missing.limits;
    assert.throws(
        () => validateConfig(missing),
        (error) => error.code === 'CONFIG_INVALID'
    );
});

test('配置任意层级出现敏感键都拒绝 CONFIG_SECRET_FIELD', () => {
    const cases = [
        { ...createDefaultConfig(), webhookSecret: 'x' },
        { ...createDefaultConfig(), token: 'x' },
        { ...createDefaultConfig(), apiKey: 'x' },
        { ...createDefaultConfig(), private_key: 'x' }
    ];
    for (const config of cases) {
        assert.throws(
            () => validateConfig(config),
            (error) => error.code === 'CONFIG_SECRET_FIELD'
        );
    }

    const nested = createDefaultConfig();
    nested.github.token = 'x';
    assert.throws(
        () => validateConfig(nested),
        (error) => error.code === 'CONFIG_SECRET_FIELD' && error.path === 'github.token'
    );

    const inArray = createDefaultConfig();
    inArray.protectedPaths = ['.github/**', { secret: 'x' }];
    assert.throws(
        () => validateConfig(inArray),
        (error) => error.code === 'CONFIG_SECRET_FIELD' && error.path === 'protectedPaths[1].secret'
    );

    const deep = { ...createDefaultConfig(), extra: { nested: [{ privateKey: 'x' }] } };
    assert.throws(
        () => validateConfig(deep),
        (error) => error.code === 'CONFIG_SECRET_FIELD' && error.path === 'extra.nested[0].privateKey'
    );
});

test('ConfigStore.save 先写历史快照再原子替换，非法配置不产生快照也不改原文件', () => {
    const dir = tempDir();
    try {
        const configPath = path.join(dir, 'auralink-config.json');
        const historyDir = path.join(dir, 'config-history');
        const config = createDefaultConfig();
        writeFileSync(configPath, `${JSON.stringify(config, null, 2)}\n`, 'utf8');
        const fixed = new Date('2026-12-22T03:00:00.000Z');
        const store = new ConfigStore({ configPath, historyDir, clock: () => fixed });

        assert.deepEqual(store.load(), config);

        const next = createDefaultConfig();
        next.limits.maxAutoFiles = 12;
        const saved = store.save(next, { actor: 'tester' });
        assert.equal(saved.config.limits.maxAutoFiles, 12);
        assert.match(saved.snapshot.name, /^2026-12-22T03-00-00-000Z-[0-9a-f]{8}\.json$/);
        assert.equal(saved.snapshot.actor, 'tester');
        assert.deepEqual(JSON.parse(readFileSync(configPath, 'utf8')), next);
        const snapshotText = readFileSync(saved.snapshot.path, 'utf8');
        assert.deepEqual(JSON.parse(snapshotText), next);
        assert.equal(saved.snapshot.hash, saved.snapshot.name.slice(-13, -5));

        const history = store.history();
        assert.equal(history.length, 1);
        assert.equal(history[0].name, saved.snapshot.name);

        const filesBefore = readdirSync(historyDir).sort();
        const originalText = readFileSync(configPath, 'utf8');
        assert.throws(
            () => store.save({ ...createDefaultConfig(), token: 'leak' }),
            (error) => error.code === 'CONFIG_SECRET_FIELD'
        );
        assert.throws(
            () => store.save({ ...createDefaultConfig(), extra: 1 }),
            (error) => error.code === 'CONFIG_UNKNOWN_FIELD'
        );
        assert.deepEqual(readdirSync(historyDir).sort(), filesBefore);
        assert.equal(readFileSync(configPath, 'utf8'), originalText);
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

test('快照写入失败时不替换正式配置', () => {
    const dir = tempDir();
    try {
        const configPath = path.join(dir, 'auralink-config.json');
        const config = createDefaultConfig();
        writeFileSync(configPath, `${JSON.stringify(config, null, 2)}\n`, 'utf8');
        // 用一个普通文件占住 historyDir，让 mkdir 失败。
        const blocker = path.join(dir, 'not-a-dir');
        writeFileSync(blocker, 'x', 'utf8');
        const store = new ConfigStore({
            configPath,
            historyDir: blocker,
            clock: () => new Date('2026-12-22T03:00:00.000Z')
        });
        const next = createDefaultConfig();
        next.limits.maxOpenAiPr = 99;
        assert.throws(() => store.save(next));
        assert.deepEqual(JSON.parse(readFileSync(configPath, 'utf8')), config);
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

test('配置文件缺失或非 JSON 给出明确错误码', async () => {
    const dir = tempDir();
    try {
        const missing = new ConfigStore({
            configPath: path.join(dir, 'missing.json'),
            historyDir: path.join(dir, 'history')
        });
        assert.throws(() => missing.load(), (error) => error.code === 'CONFIG_NOT_FOUND');

        const badPath = path.join(dir, 'bad.json');
        writeFileSync(badPath, '{not-json', 'utf8');
        const bad = new ConfigStore({ configPath: badPath, historyDir: path.join(dir, 'history') });
        assert.throws(() => bad.load(), (error) => error.code === 'CONFIG_INVALID_JSON');
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
});

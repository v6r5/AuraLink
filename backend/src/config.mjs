import { createHash, randomUUID } from 'node:crypto';
import {
    existsSync,
    mkdirSync,
    readFileSync,
    readdirSync,
    renameSync,
    rmSync,
    writeFileSync
} from 'node:fs';
import path from 'node:path';

export const CONFIG_VERSION = 1;
export const LOG_LEVELS = ['debug', 'info', 'warn', 'error'];

export class ConfigError extends Error {
    constructor(code, message, { path: at } = {}) {
        super(message);
        this.name = 'ConfigError';
        this.code = code;
        this.path = at || null;
    }
}

export const DEFAULT_CONFIG = Object.freeze({
    version: CONFIG_VERSION,
    features: { autoScan: false, prProposals: true, autoFix: false },
    github: { owner: '', repo: '', appId: '', installationId: '' },
    limits: {
        maxAutoFiles: 10,
        maxOpenAiPr: 5,
        maxRetryCheck: 3,
        pollIntervalSeconds: 120
    },
    protectedPaths: ['.github/**', 'deploy/**', '**/*.pem', '**/*.keystore'],
    logging: { level: 'info' }
});

export function createDefaultConfig() {
    return JSON.parse(JSON.stringify(DEFAULT_CONFIG));
}

const SECRET_EXACT = new Set([
    'secret',
    'token',
    'password',
    'privatekey',
    'apikey',
    'webhooksecret',
    'accesstoken',
    'clientsecret',
    'authtoken',
    'refreshtoken',
    'secretkey'
]);

/**
 * 判断键名是否属于敏感键（secret/token/password/privateKey/apiKey/webhookSecret 等），
 * 忽略大小写、下划线与连字符。用于配置校验与日志脱敏。
 */
export function isSecretKey(key) {
    const normalized = String(key).toLowerCase().replace(/[-_\s]/g, '');
    if (!normalized) return false;
    return (
        SECRET_EXACT.has(normalized) ||
        normalized.includes('secret') ||
        normalized.includes('password') ||
        normalized.includes('privatekey') ||
        normalized.includes('apikey') ||
        normalized.endsWith('token')
    );
}

function findSecretField(value, at) {
    if (Array.isArray(value)) {
        for (let i = 0; i < value.length; i += 1) {
            const hit = findSecretField(value[i], `${at}[${i}]`);
            if (hit) return hit;
        }
        return null;
    }
    if (value && typeof value === 'object') {
        for (const [key, child] of Object.entries(value)) {
            const childPath = at ? `${at}.${key}` : key;
            if (isSecretKey(key)) return childPath;
            const hit = findSecretField(child, childPath);
            if (hit) return hit;
        }
    }
    return null;
}

function isPlainObject(value) {
    return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function requireObject(value, at) {
    if (!isPlainObject(value)) {
        throw new ConfigError('CONFIG_INVALID', `${at} 必须是对象`, { path: at });
    }
}

function rejectUnknown(value, allowed, at) {
    for (const key of Object.keys(value)) {
        if (!allowed.includes(key)) {
            const fieldPath = at ? `${at}.${key}` : key;
            throw new ConfigError('CONFIG_UNKNOWN_FIELD', `配置包含未知字段：${fieldPath}`, {
                path: fieldPath
            });
        }
    }
}

function requireField(object, key, at) {
    if (!Object.prototype.hasOwnProperty.call(object, key)) {
        const fieldPath = at ? `${at}.${key}` : key;
        throw new ConfigError('CONFIG_INVALID', `缺少必填字段：${fieldPath}`, { path: fieldPath });
    }
    return object[key];
}

function requireBoolean(object, key, at) {
    const value = requireField(object, key, at);
    if (typeof value !== 'boolean') {
        const fieldPath = at ? `${at}.${key}` : key;
        throw new ConfigError('CONFIG_INVALID', `${fieldPath} 必须是布尔值`, { path: fieldPath });
    }
    return value;
}

function requireString(object, key, at) {
    const value = requireField(object, key, at);
    if (typeof value !== 'string') {
        const fieldPath = at ? `${at}.${key}` : key;
        throw new ConfigError('CONFIG_INVALID', `${fieldPath} 必须是字符串`, { path: fieldPath });
    }
    return value;
}

function requireNonNegativeInt(object, key, at) {
    const value = requireField(object, key, at);
    const fieldPath = at ? `${at}.${key}` : key;
    if (!Number.isInteger(value) || value < 0) {
        throw new ConfigError('CONFIG_INVALID', `${fieldPath} 必须是非负整数`, { path: fieldPath });
    }
    return value;
}

/**
 * 严格校验配置：先递归扫描敏感键（CONFIG_SECRET_FIELD），再检查未知字段与字段类型。
 * 通过后返回一份校验过的深拷贝。
 */
export function validateConfig(raw) {
    if (!isPlainObject(raw)) {
        throw new ConfigError('CONFIG_INVALID', '配置顶层必须是 JSON 对象', { path: 'config' });
    }
    const secretPath = findSecretField(raw, '');
    if (secretPath) {
        throw new ConfigError(
            'CONFIG_SECRET_FIELD',
            `配置中不允许出现敏感键：${secretPath}（密钥只能来自环境变量/密钥文件）`,
            { path: secretPath }
        );
    }

    rejectUnknown(raw, ['version', 'features', 'github', 'limits', 'protectedPaths', 'logging'], '');
    const version = requireField(raw, 'version', '');
    if (version !== CONFIG_VERSION) {
        throw new ConfigError(
            'CONFIG_UNSUPPORTED_VERSION',
            `不支持的配置版本：${String(version)}（仅支持 ${CONFIG_VERSION}）`,
            { path: 'version' }
        );
    }

    const features = requireField(raw, 'features', '');
    requireObject(features, 'features');
    rejectUnknown(features, ['autoScan', 'prProposals', 'autoFix'], 'features');
    const cleanFeatures = {
        autoScan: requireBoolean(features, 'autoScan', 'features'),
        prProposals: requireBoolean(features, 'prProposals', 'features'),
        autoFix: requireBoolean(features, 'autoFix', 'features')
    };

    const github = requireField(raw, 'github', '');
    requireObject(github, 'github');
    rejectUnknown(github, ['owner', 'repo', 'appId', 'installationId'], 'github');
    const cleanGithub = {
        owner: requireString(github, 'owner', 'github'),
        repo: requireString(github, 'repo', 'github'),
        appId: requireString(github, 'appId', 'github'),
        installationId: requireString(github, 'installationId', 'github')
    };

    const limits = requireField(raw, 'limits', '');
    requireObject(limits, 'limits');
    rejectUnknown(
        limits,
        ['maxAutoFiles', 'maxOpenAiPr', 'maxRetryCheck', 'pollIntervalSeconds'],
        'limits'
    );
    const cleanLimits = {
        maxAutoFiles: requireNonNegativeInt(limits, 'maxAutoFiles', 'limits'),
        maxOpenAiPr: requireNonNegativeInt(limits, 'maxOpenAiPr', 'limits'),
        maxRetryCheck: requireNonNegativeInt(limits, 'maxRetryCheck', 'limits'),
        pollIntervalSeconds: requireNonNegativeInt(limits, 'pollIntervalSeconds', 'limits')
    };

    const protectedPaths = requireField(raw, 'protectedPaths', '');
    if (!Array.isArray(protectedPaths) || protectedPaths.some((item) => typeof item !== 'string' || !item.trim())) {
        throw new ConfigError('CONFIG_INVALID', 'protectedPaths 必须是非空字符串数组', {
            path: 'protectedPaths'
        });
    }

    const logging = requireField(raw, 'logging', '');
    requireObject(logging, 'logging');
    rejectUnknown(logging, ['level'], 'logging');
    const level = requireString(logging, 'level', 'logging');
    if (!LOG_LEVELS.includes(level)) {
        throw new ConfigError(
            'CONFIG_INVALID',
            `logging.level 必须是 ${LOG_LEVELS.join('|')}`,
            { path: 'logging.level' }
        );
    }

    return {
        version,
        features: cleanFeatures,
        github: cleanGithub,
        limits: cleanLimits,
        protectedPaths: [...protectedPaths],
        logging: { level }
    };
}

export function readConfigFile(configPath) {
    if (!existsSync(configPath)) {
        throw new ConfigError('CONFIG_NOT_FOUND', `配置文件不存在：${configPath}`, { path: configPath });
    }
    let parsed;
    try {
        parsed = JSON.parse(readFileSync(configPath, 'utf8'));
    } catch (error) {
        throw new ConfigError('CONFIG_INVALID_JSON', `配置文件不是合法 JSON：${error.message}`, {
            path: configPath
        });
    }
    return validateConfig(parsed);
}

function snapshotStamp(date) {
    return date.toISOString().replace(/[:.]/g, '-');
}

/**
 * 配置存储：加载、严格校验，并在保存时先写 config-history 快照再原子替换配置文件。
 */
export class ConfigStore {
    constructor({ configPath, historyDir, clock = () => new Date() }) {
        if (!configPath) throw new Error('ConfigStore 需要 configPath');
        if (!historyDir) throw new Error('ConfigStore 需要 historyDir');
        this.configPath = configPath;
        this.historyDir = historyDir;
        this.clock = clock;
    }

    load() {
        return readConfigFile(this.configPath);
    }

    /**
     * 保存配置：校验 → 写快照 → 原子替换。
     * 任一步失败都不会改动原配置文件；返回快照信息。
     */
    save(nextConfig, { actor = 'system' } = {}) {
        const config = validateConfig(nextConfig);
        const text = `${JSON.stringify(config, null, 2)}\n`;
        const hash = createHash('sha256').update(text).digest('hex').slice(0, 8);
        const now = this.clock();
        const at = now.toISOString();
        const snapshotName = `${snapshotStamp(now)}-${hash}.json`;
        const snapshotPath = path.join(this.historyDir, snapshotName);

        mkdirSync(this.historyDir, { recursive: true });
        // 先落快照；快照写失败则不替换正式配置。
        writeFileSync(snapshotPath, text, { encoding: 'utf8', flag: 'w' });

        const tmpPath = `${this.configPath}.tmp-${process.pid}-${randomUUID()}`;
        try {
            writeFileSync(tmpPath, text, 'utf8');
            renameSync(tmpPath, this.configPath);
        } catch (error) {
            rmSync(tmpPath, { force: true });
            throw error;
        }
        return {
            config,
            snapshot: { name: snapshotName, path: snapshotPath, hash, at, actor }
        };
    }

    /** 按文件名（时间顺序）返回历史快照列表。 */
    history() {
        if (!existsSync(this.historyDir)) return [];
        return readdirSync(this.historyDir)
            .filter((name) => name.endsWith('.json'))
            .sort()
            .map((name) => {
                const filePath = path.join(this.historyDir, name);
                const match = /^(.+)-([0-9a-f]{8})\.json$/.exec(name);
                return {
                    name,
                    path: filePath,
                    hash: match ? match[2] : null,
                    timestamp: match ? match[1] : null
                };
            });
    }
}

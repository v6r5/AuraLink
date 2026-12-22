import { validateRepoPath } from './validate.mjs';

/** 不论配置如何都受保护的路径（CI 安全策略、密钥、部署脚本、环境文件等）。 */
export const BUILTIN_PROTECTED_PATHS = Object.freeze([
    '.git/**',
    '.github/workflows/**',
    'deploy/**',
    '**/*.key',
    '**/*.pem',
    '**/*.p12',
    '**/*.keystore',
    '**/*.jks',
    '**/id_rsa*',
    '**/id_ed25519*',
    '**/.env',
    '**/.env.*',
    '**/secrets/**'
]);

export function globToRegex(pattern) {
    let out = '';
    for (let i = 0; i < pattern.length; i += 1) {
        const ch = pattern[i];
        if (pattern.startsWith('**/', i)) {
            out += '(?:.*/)?';
            i += 2;
        } else if (pattern.startsWith('**', i)) {
            out += '.*';
            i += 1;
        } else if (ch === '*') {
            out += '[^/]*';
        } else if (ch === '?') {
            out += '[^/]';
        } else {
            out += ch.replace(/[.+^${}()|[\]\\]/g, '\\$&');
        }
    }
    return new RegExp(`^${out}$`);
}

export function matchesAny(path, patterns) {
    return patterns.some((pattern) => globToRegex(pattern).test(path));
}

export function isTestPath(path) {
    return (
        /(^|\/)(tests?|__tests__|androidTest|testFixtures)\//.test(path) ||
        /\.(test|spec)\.(mjs|cjs|js|ts|tsx|jsx)$/.test(path) ||
        /(Test|Tests)\.(kt|java)$/.test(path) ||
        /_test\.(go|py)$/.test(path)
    );
}

/**
 * Agent 能力边界规则：
 * 1. 受保护路径（内置 + config.protectedPaths）拒绝，除非在 whitelistPaths 内；
 * 2. 修改/删除既有测试文件拒绝（新增测试允许）；
 * 3. 仅格式化无关文件拒绝（allowFormatOnly 开关可放行）；
 * 4. 改动文件数超过 limits.maxAutoFiles：需要用户确认；autonomous（agent_auto）直接放弃。
 */
export function evaluateProposal(files, {
    sourceType = 'user_request',
    config = {},
    whitelistPaths = [],
    allowFormatOnly = false
} = {}) {
    const violations = [];
    const protectedPatterns = [...new Set([...BUILTIN_PROTECTED_PATHS, ...(config.protectedPaths || [])])];
    const maxAutoFiles = Number.isInteger(config.limits?.maxAutoFiles) ? config.limits.maxAutoFiles : 10;
    const normalizedFiles = (Array.isArray(files) ? files : []).map((item) =>
        typeof item === 'string'
            ? { path: item, status: 'modified', formatOnly: false }
            : {
                  path: item?.path,
                  status: item?.status || 'modified',
                  formatOnly: Boolean(item?.formatOnly)
              }
    );
    const uniquePaths = new Set();

    for (const file of normalizedFiles) {
        const pathCheck = validateRepoPath(file.path);
        if (!pathCheck.ok) {
            violations.push({
                code: 'INVALID_PATH',
                path: String(file.path ?? ''),
                message: pathCheck.message,
                blocking: true
            });
            continue;
        }
        const path = file.path;
        uniquePaths.add(path);

        const whitelisted = matchesAny(path, whitelistPaths);
        if (!whitelisted && matchesAny(path, protectedPatterns)) {
            violations.push({
                code: 'PROTECTED_PATH',
                path,
                message: '受保护文件/路径（CI 安全策略、密钥、部署脚本等）禁止修改，需明确白名单',
                blocking: true
            });
        }
        if (file.status !== 'added' && isTestPath(path)) {
            violations.push({
                code: 'EXISTING_TEST_MODIFIED',
                path,
                status: file.status,
                message: '禁止擅自修改/删除已有测试逻辑；新增测试请使用 added 状态',
                blocking: true
            });
        }
        if (file.formatOnly && !allowFormatOnly) {
            violations.push({
                code: 'UNRELATED_FORMAT',
                path,
                message: '仅格式化的无关文件改动被拒绝（autoFormat 未开启）',
                blocking: true
            });
        }
    }

    const fileCount = uniquePaths.size;
    let needsUserConfirmation = false;
    let autoAbandoned = false;
    if (fileCount > maxAutoFiles) {
        needsUserConfirmation = true;
        autoAbandoned = sourceType === 'agent_auto';
        violations.push({
            code: 'TOO_MANY_FILES',
            path: null,
            message: `改动文件数 ${fileCount} 超过阈值 ${maxAutoFiles}` +
                (autoAbandoned ? '（自主巡检直接放弃，需用户确认后重新发起）' : '（需用户确认后才能生成提案）'),
            blocking: true
        });
    }

    const blocking = violations.filter((violation) => violation.blocking);
    const decision = blocking.length > 0 ? 'deny' : 'allow';
    return {
        allowed: decision === 'allow',
        decision,
        requiresUserConfirmation: needsUserConfirmation,
        autoAbandoned,
        violations,
        stats: { fileCount, maxAutoFiles, sourceType }
    };
}

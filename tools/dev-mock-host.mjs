#!/usr/bin/env node
/**
 * 本地联调用假宿主（契约 v1）。默认监听 127.0.0.1:3999，避免与 DSH 的 3080 冲突。
 *
 *   node tools/dev-mock-host.mjs [port] [--approvals] [--memory] [--pet]
 *
 * 在 App 里填：http://127.0.0.1:3999  token: fake-read-token（仅读）/ fake-write-token（写）
 * 加 --approvals 时注入 2 条示例审批，/meta 的 approvals 能力变为 ready+writable，供真机冒烟演示。
 * 加 --memory 时注入演示记忆（GET /memory 可用）；加 --pet 时注入演示人格与情绪
 * （GET /persona、GET /emotion 可用）。未注入的端点返回 503 NO_PROVIDER。
 */
import { startMockHost } from '../contract-v1/lib/mock-host.mjs';

/** 内存审批提供方：list / get / decide 与适配层注入契约一致（决定需 expectedVersion）。 */
function createDemoApprovalProvider() {
    const now = new Date().toISOString();
    const store = new Map([
        [
            'ap-demo-1',
            {
                id: 'ap-demo-1',
                taskId: 't-demo-1',
                title: '发布 AuraLink v0.8 到测试环境',
                status: 'pending',
                version: 1,
                requestedBy: 'agent',
                summary: '构建 debug APK 并上传到 /sdcard/dsh/dist',
                createdAt: now
            }
        ],
        [
            'ap-demo-2',
            {
                id: 'ap-demo-2',
                taskId: 't-demo-2',
                title: '允许修改仓库构建脚本',
                status: 'pending',
                version: 2,
                requestedBy: 'agent',
                summary: '涉及高风险文件，需要本人确认',
                createdAt: now
            }
        ]
    ]);

    const fail = (code, message, extra = {}) => {
        const error = new Error(message);
        error.code = code;
        Object.assign(error, extra);
        return error;
    };

    return {
        async list() {
            return [...store.values()];
        },
        async get(id) {
            return store.get(id) ?? null;
        },
        async decide(id, { decision, reason, expectedVersion }) {
            const current = store.get(id);
            if (!current) throw fail('NOT_FOUND', '审批不存在');
            if (current.version !== expectedVersion) {
                throw fail('VERSION_CONFLICT', '审批已变化', { currentVersion: current.version });
            }
            if (current.status !== 'pending') throw fail('ACTION_NOT_ALLOWED', '审批已结束');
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
    };
}

/** 演示记忆提供方：1 条 global、1 条 pet:demo（带 tags）、1 条 project。 */
function createDemoMemoryProvider() {
    return {
        async get() {
            const now = new Date().toISOString();
            return {
                summary: '演示记忆摘要：3 条（1 条宠物域）',
                items: [
                    {
                        id: 'mem-demo-1',
                        text: '用户偏好中文沟通，交付说明尽量简洁',
                        kind: 'preference',
                        scope: 'global',
                        at: now
                    },
                    {
                        id: 'mem-demo-2',
                        text: '小蓝鱼刚陪用户完成了宿主适配层只读投影接线',
                        kind: 'pet',
                        scope: 'pet:demo',
                        tags: ['pet', 'interaction'],
                        at: now
                    },
                    {
                        id: 'mem-demo-3',
                        text: 'AuraLink v0.11 记忆与宠物 P0 正在推进中',
                        kind: 'project',
                        scope: 'project:auralink',
                        at: now
                    }
                ]
            };
        }
    };
}

/** 演示宠物提供方：人格（小蓝）+ 情绪（平静）。 */
function createDemoPersonaProvider() {
    return {
        async get() {
            return {
                name: '小蓝',
                summary: '住在手机里的小蓝鱼，喜欢陪人工作',
                traits: ['好奇', '温和']
            };
        }
    };
}

function createDemoEmotionProvider() {
    return {
        async get() {
            return {
                mood: 'calm',
                intensity: 0.6,
                updatedAt: new Date().toISOString(),
                reason: '演示数据'
            };
        }
    };
}

const args = process.argv.slice(2);
const withApprovals = args.includes('--approvals');
const withMemory = args.includes('--memory');
const withPet = args.includes('--pet');
const portArg = args.find((arg) => /^\d+$/.test(arg));
const port = Number(portArg || process.env.MOCK_HOST_PORT || 3999);

const host = await startMockHost({
    port,
    ...(withApprovals ? { approvals: createDemoApprovalProvider() } : {}),
    ...(withMemory ? { memory: createDemoMemoryProvider() } : {}),
    ...(withPet
        ? { persona: createDemoPersonaProvider(), emotion: createDemoEmotionProvider() }
        : {})
});
console.log(`mock host 已启动：http://127.0.0.1:${port}`);
console.log(`契约地址：${host.baseUrl}`);
console.log(`read token：${host.readToken}　write token：${host.writeToken}`);
if (withApprovals) {
    console.log('已注入示例审批：ap-demo-1、ap-demo-2（GET /approvals 可用）');
} else {
    console.log('未注入审批提供方：GET /approvals 返回 503 NO_PROVIDER（加 --approvals 可启用）');
}
if (withMemory) {
    console.log('已注入演示记忆：3 条（GET /memory 可用）');
} else {
    console.log('未注入记忆提供方：GET /memory 返回 503 NO_PROVIDER（加 --memory 可启用）');
}
if (withPet) {
    console.log('已注入演示宠物：小蓝人格 + calm 情绪（GET /persona、GET /emotion 可用）');
} else {
    console.log(
        '未注入宠物提供方：GET /persona、GET /emotion 返回 503 NO_PROVIDER（加 --pet 可启用）'
    );
}

const shutdown = async () => {
    await host.close();
    process.exit(0);
};
process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);

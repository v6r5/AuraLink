import { readFileSync } from 'node:fs';
import { createAdapterHandler } from './lib/handler.js';

export const inject = ['webServer', 'sessionQuery'];

const ownPackage = JSON.parse(
    readFileSync(new URL('./package.json', import.meta.url), 'utf8')
);

function detectDshVersion() {
    const installDir = process.env.DSH_INSTALL_DIR;
    if (!installDir) return 'unknown';
    try {
        const pkg = JSON.parse(readFileSync(`${installDir}/package.json`, 'utf8'));
        return typeof pkg.version === 'string' ? pkg.version : 'unknown';
    } catch {
        return 'unknown';
    }
}

/**
 * 在 DSH webServer 上挂载 /host-adapter/v1。
 * 当前版本只实现 /meta 与 /health；业务端点按契约返回 503 CAPABILITY_UNAVAILABLE（UNSUPPORTED）。
 */
export function apply(ctx, config = {}) {
    const tokens = Array.isArray(config.tokens)
        ? config.tokens.map((entry) => ({ token: entry?.token, scope: entry?.scope }))
        : [];
    if (process.env.DSH_HOST_ADAPTER_TOKEN) {
        tokens.push({
            token: process.env.DSH_HOST_ADAPTER_TOKEN,
            scope: process.env.DSH_HOST_ADAPTER_SCOPE || 'read'
        });
    }

    // 提供方：优先取宿主注入的服务，其次取插件配置；取不到就不注入，
    // 适配层会保持对应能力 unavailable + NO_PROVIDER（不伪造数据）。
    const readInjected = (name) => {
        if (typeof ctx.get !== 'function') return undefined;
        try {
            return ctx.get(name);
        } catch {
            return undefined;
        }
    };
    const approvalProvider = readInjected('approvalProvider') || config.approvalProvider;
    const memoryProvider = readInjected('memoryProvider') || config.memoryProvider;
    const personaProvider = readInjected('personaProvider') || config.personaProvider;
    const emotionProvider = readInjected('emotionProvider') || config.emotionProvider;
    // v0.11.2：模型 / 线路 / 用量只读投影，以及模型选择读写
    const providersProvider = readInjected('providersProvider') || config.providersProvider;
    const modelsProvider = readInjected('modelsProvider') || config.modelsProvider;
    const usageProvider = readInjected('usageProvider') || config.usageProvider;
    const modelSelectionProvider = readInjected('modelSelectionProvider') || config.modelSelectionProvider;
    // v0.13：智能体 / 项目只读投影
    const agentsProvider = readInjected('agentsProvider') || config.agentsProvider;
    const projectsProvider = readInjected('projectsProvider') || config.projectsProvider;
    const maintenanceProvider = readInjected('maintenanceProvider') || config.maintenanceProvider;
    const chatsProvider = readInjected('chatsProvider') || config.chatsProvider;
    const feedbackProvider = readInjected('feedbackProvider') || config.feedbackProvider;
    const diagnosticsProvider = readInjected('diagnosticsProvider') || config.diagnosticsProvider;
    const notificationsProvider = readInjected('notificationsProvider') || config.notificationsProvider;
    const notificationSettingsProvider = readInjected('notificationSettingsProvider') || config.notificationSettingsProvider;
    const memoryWriteProvider = readInjected('memoryWriteProvider') || config.memoryWriteProvider;
    // v1.4：缺注入时用插件自身的 ctx.remote 内建转发（进程内，无需 token）
    const builtinDshApi = (() => {
        const remote = ctx && ctx.remote;
        if (!remote || typeof remote !== 'object') return undefined;
        return {
            call: async (namespace, method, args) => {
                const ns = remote[namespace];
                const fn = ns && ns[method];
                if (typeof fn !== 'function') {
                    const error = new Error('dsh-api method not found: ' + namespace + '/' + method);
                    error.code = 'gateway/not-found';
                    throw error;
                }
                return await fn.call(ns, args === undefined ? {} : args);
            },
            namespaces: () => Object.keys(remote).map((key) => {
                const ns2 = remote[key];
                const methods = ns2 && typeof ns2 === 'object' ? Object.keys(ns2).filter((k) => typeof ns2[k] === 'function') : [];
                return { namespace: key, methods };
            }),
        };
    })();
    const dshApiProvider = readInjected('dshApiProvider') || config.dshApiProvider || builtinDshApi;
    const memoryImportProvider = readInjected('memoryImportProvider') || config.memoryImportProvider;
    const memoryMergeProvider = readInjected('memoryMergeProvider') || config.memoryMergeProvider;
    const memoryPoliciesProvider = readInjected('memoryPoliciesProvider') || config.memoryPoliciesProvider;
    const knowledgeProvider = readInjected('knowledgeProvider') || config.knowledgeProvider;
    const pluginsProvider = readInjected('pluginsProvider') || config.pluginsProvider;
    const backupProvider = readInjected('backupProvider') || config.backupProvider;
    const securityProvider = readInjected('securityProvider') || config.securityProvider;
    const libraryProvider = readInjected('libraryProvider') || config.libraryProvider;
    // v0.24：详情只读（项目 / 智能体）与知识库文档列表（adapter-first）
    const projectProvider = readInjected('projectProvider') || config.projectProvider;
    const agentProvider = readInjected('agentProvider') || config.agentProvider;

    const handler = createAdapterHandler({
        hostId: config.hostId || 'dsh-local',
        hostKind: config.hostKind || 'phone',
        hostName: config.hostName || 'DSH 本机宿主',
        dshVersion: detectDshVersion(),
        adapterVersion: ownPackage.version,
        tokens,
        services: {
            sessionQuery: ctx.sessionQuery,
            approvalProvider,
            memoryProvider,
            personaProvider,
            emotionProvider,
            providersProvider,
            modelsProvider,
            usageProvider,
            modelSelectionProvider,
            agentsProvider,
            projectsProvider,
            maintenanceProvider,
            chatsProvider,
            feedbackProvider,
            diagnosticsProvider,
            notificationsProvider,
            notificationSettingsProvider,
            memoryWriteProvider,
            dshApiProvider,
            memoryImportProvider,
            memoryMergeProvider,
            memoryPoliciesProvider,
            knowledgeProvider,
            pluginsProvider,
            backupProvider,
            securityProvider,
            libraryProvider,
            projectProvider,
            agentProvider,
            // 写路径：派活 = 建会话 + 投提示词；停止 = 取消当前回合。
            sessionController: typeof ctx.get === 'function' ? ctx.get('sessionController') : undefined
        }
    });

    ctx.effect(() =>
        ctx.webServer.register({
            kind: 'prefix',
            path: '/host-adapter/v1',
            // 通道鉴权由适配层自己校验 Bearer 设备 token；不走 DSH Web 的 cookie 会话。
            auth: 'anonymous',
            handler
        })
    );
}

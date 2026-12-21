#!/usr/bin/env node
/**
 * 本地联调用假宿主（契约 v1）。默认监听 127.0.0.1:3999，避免与 DSH 的 3080 冲突。
 *
 *   node tools/dev-mock-host.mjs [port]
 *
 * 在 App 里填：http://127.0.0.1:3999  token: fake-read-token
 */
import { startMockHost } from '../contract-v1/lib/mock-host.mjs';

const port = Number(process.argv[2] || process.env.MOCK_HOST_PORT || 3999);
const host = await startMockHost({ port });
console.log(`mock host 已启动：http://127.0.0.1:${port}`);
console.log(`契约地址：${host.baseUrl}`);
console.log(`read token：${host.readToken}　write token：${host.writeToken}`);

const shutdown = async () => {
    await host.close();
    process.exit(0);
};
process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);

#!/usr/bin/env node
/**
 * 契约清单闭合校验 CLI（v0.12）。
 *
 * 用法：node tools/validate-contract.mjs
 * 退出码：0 = 通过（可能有警告）；1 = 有错误。
 * 不依赖任何第三方包，只读文件，不改契约。
 */
import { readFileSync } from 'node:fs';
import { checkContract, diffContracts } from '../contract-v1/lib/manifest-check.mjs';

const root = new URL('..', import.meta.url);
const contractPath = new URL('contract-v1/host-adapter-contract.v1.json', root);
const copyPath = new URL('adapters/auralink-host-adapter/contract/host-adapter-contract.v1.json', root);
const adapterPkgPath = new URL('adapters/auralink-host-adapter/package.json', root);

const readJson = (url) => JSON.parse(readFileSync(url, 'utf8'));

const spec = readJson(contractPath);
const copy = readJson(copyPath);
const adapterPkg = readJson(adapterPkgPath);

const result = checkContract(spec);
const errors = [...result.errors, ...diffContracts(spec, copy)];

const patternText = spec?.versionLock?.adapterPluginVersionPattern || '^\\d+\\.\\d+\\.\\d+$';
let pattern;
try {
    pattern = new RegExp(patternText);
} catch {
    pattern = null;
    errors.push({ code: 'BAD_ADAPTER_PATTERN', path: 'versionLock.adapterPluginVersionPattern', message: '适配层版本正则不合法：' + patternText });
}
if (pattern && !pattern.test(String(adapterPkg.version || ''))) {
    errors.push({
        code: 'ADAPTER_VERSION_LOCK',
        path: 'adapters/auralink-host-adapter/package.json',
        message: '适配层版本 ' + adapterPkg.version + ' 不满足版本锁 ' + patternText
    });
}

console.log(
    '[contract] v' + spec.version + ' · 端点 ' + result.stats.endpoints + ' · 能力 ' + result.stats.capabilities + ' · 错误码 ' + result.stats.errorCodes
);
for (const warning of result.warnings) {
    console.warn('WARN  ' + warning.code + ' @ ' + warning.path + ': ' + warning.message);
}
for (const error of errors) {
    console.error('ERROR ' + error.code + ' @ ' + error.path + ': ' + error.message);
}
if (errors.length > 0) {
    console.error('✗ 契约清单校验失败：' + errors.length + ' 个错误');
    process.exit(1);
}
console.log('✓ 契约清单闭合校验通过（两份副本一致 · 端点/能力/错误码闭合 · 写语义完整）');

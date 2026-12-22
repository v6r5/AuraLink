import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { checkContract, diffContracts } from '../lib/manifest-check.mjs';

const root = new URL('../../', import.meta.url);
const load = (relative) => JSON.parse(readFileSync(new URL(relative, root), 'utf8'));

const spec = load('contract-v1/host-adapter-contract.v1.json');
const copy = load('adapters/auralink-host-adapter/contract/host-adapter-contract.v1.json');
const adapterPkg = load('adapters/auralink-host-adapter/package.json');

/** 深拷贝后改一处，用来证明检查项真的会失败（向量测试）。 */
const mutate = (fn) => {
    const next = JSON.parse(JSON.stringify(spec));
    fn(next);
    return checkContract(next);
};

const codes = (result) => result.errors.map((item) => item.code);

test('真实契约：闭合校验通过', () => {
    const result = checkContract(spec);
    assert.deepEqual(result.errors, [], JSON.stringify(result.errors, null, 2));
    assert.equal(result.stats.endpoints, spec.endpoints.length);
    assert.ok(result.stats.capabilities >= 20);
});

test('两份契约副本必须逐字段一致（防漂移）', () => {
    assert.deepEqual(diffContracts(spec, copy), []);
    const drifted = JSON.parse(JSON.stringify(copy));
    drifted.version = '1.99';
    assert.equal(diffContracts(spec, drifted)[0].code, 'CONTRACT_COPY_DRIFT');
});

test('适配层版本满足版本锁', () => {
    const pattern = new RegExp(spec.versionLock.adapterPluginVersionPattern);
    assert.ok(pattern.test(adapterPkg.version), '适配层版本 ' + adapterPkg.version + ' 不满足 ' + spec.versionLock.adapterPluginVersionPattern);
});

test('端点 id 重复会被拦下', () => {
    const result = mutate((next) => { next.endpoints[1].id = next.endpoints[0].id; });
    assert.ok(codes(result).includes('DUPLICATE_ENDPOINT_ID'));
});

test('方法+路径重复会被拦下', () => {
    const result = mutate((next) => {
        next.endpoints[1].method = next.endpoints[0].method;
        next.endpoints[1].path = next.endpoints[0].path;
    });
    assert.ok(codes(result).includes('DUPLICATE_ROUTE'));
});

test('引用未声明的能力会被拦下', () => {
    const result = mutate((next) => {
        const endpoint = next.endpoints.find((item) => item.capability);
        endpoint.capability = 'not-a-capability';
    });
    assert.ok(codes(result).includes('UNKNOWN_CAPABILITY'));
});

test('非 system 端点缺 capability 会被拦下', () => {
    const result = mutate((next) => {
        const endpoint = next.endpoints.find((item) => !item.system);
        endpoint.capability = null;
    });
    assert.ok(codes(result).includes('MISSING_CAPABILITY'));
});

test('system 端点绑定能力会被拦下', () => {
    const result = mutate((next) => {
        const endpoint = next.endpoints.find((item) => item.system);
        endpoint.capability = 'tasks';
    });
    assert.ok(codes(result).includes('SYSTEM_HAS_CAPABILITY'));
});

test('写端点缺 Idempotency-Key 会被拦下', () => {
    const result = mutate((next) => {
        const endpoint = next.endpoints.find((item) => item.writable);
        endpoint.idempotencyKeyRequired = false;
    });
    assert.ok(codes(result).includes('WRITE_NO_IDEMPOTENCY'));
});

test('写端点 scope 不是 write 会被拦下', () => {
    const result = mutate((next) => {
        const endpoint = next.endpoints.find((item) => item.writable);
        endpoint.authScope = 'read';
    });
    assert.ok(codes(result).includes('WRITE_SCOPE'));
});

test('使用未声明的错误码会被拦下', () => {
    const result = mutate((next) => {
        next.endpoints[0].failureStates[0].code = 'NOT_A_CODE';
    });
    assert.ok(codes(result).includes('UNKNOWN_ERROR_CODE'));
});

test('版本格式或版本锁不一致会被拦下', () => {
    const badVersion = mutate((next) => { next.version = '1'; });
    assert.ok(codes(badVersion).includes('BAD_VERSION'));
    const badLock = mutate((next) => { next.versionLock.contractMajor = 2; });
    assert.ok(codes(badLock).includes('VERSION_LOCK_MISMATCH'));
});

test('信封必填字段缺失会被拦下', () => {
    const result = mutate((next) => { next.envelope.requiredFields = ['hostId']; });
    assert.ok(codes(result).includes('ENVELOPE_FIELD'));
});

test('孤儿能力只提示不阻塞', () => {
    const result = mutate((next) => { next.capabilities['zz-orphan'] = { label: '孤儿' }; });
    assert.equal(result.ok, true);
    assert.ok(result.warnings.some((item) => item.code === 'ORPHAN_CAPABILITY' && item.path.includes('zz-orphan')));
});

test('CLI 在真实契约上退出码为 0', async () => {
    const { spawnSync } = await import('node:child_process');
    const { fileURLToPath } = await import('node:url');
    // 用 fileURLToPath 解码：pathname 在中/日文路径（如「工作台app开发」）下会是 %XX 编码，
    // 直接 spawn 会找不到文件。
    const cli = fileURLToPath(new URL('../../tools/validate-contract.mjs', import.meta.url));
    const result = spawnSync(process.execPath, [cli], { encoding: 'utf8' });
    assert.equal(result.status, 0, result.stderr || result.stdout);
    assert.match(result.stdout, /契约清单闭合校验通过/);
});

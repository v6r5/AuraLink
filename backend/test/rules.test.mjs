import test from 'node:test';
import assert from 'node:assert/strict';
import { createDefaultConfig } from '../src/config.mjs';
import { evaluateProposal, globToRegex, isTestPath } from '../src/rules.mjs';

const config = createDefaultConfig();

function codes(result) {
    return result.violations.map((violation) => violation.code);
}

test('受保护路径拒绝，明确白名单可放行', () => {
    const result = evaluateProposal(
        [
            { path: '.github/workflows/ci.yml', status: 'modified' },
            { path: 'deploy/release.sh', status: 'modified' },
            { path: 'secrets/app.pem', status: 'modified' }
        ],
        { sourceType: 'user_request', config }
    );
    assert.equal(result.allowed, false);
    assert.equal(result.decision, 'deny');
    assert.equal(result.violations.filter((item) => item.code === 'PROTECTED_PATH').length, 3);

    const whitelisted = evaluateProposal(
        [{ path: '.github/workflows/ci.yml', status: 'modified' }],
        { sourceType: 'user_request', config, whitelistPaths: ['.github/workflows/ci.yml'] }
    );
    assert.equal(whitelisted.allowed, true);
});

test('禁止修改/删除既有测试；新增测试文件允许', () => {
    const modified = evaluateProposal(
        [{ path: 'test/adapter.test.mjs', status: 'modified' }],
        { sourceType: 'user_request', config }
    );
    assert.equal(modified.allowed, false);
    assert.ok(codes(modified).includes('EXISTING_TEST_MODIFIED'));

    const deleted = evaluateProposal(
        [{ path: 'src/FooTest.kt', status: 'deleted' }],
        { sourceType: 'user_request', config }
    );
    assert.ok(codes(deleted).includes('EXISTING_TEST_MODIFIED'));

    const added = evaluateProposal(
        [{ path: 'test/new-feature.test.mjs', status: 'added' }],
        { sourceType: 'user_request', config }
    );
    assert.equal(added.allowed, true);
    assert.equal(isTestPath('src/FooTest.kt'), true);
    assert.equal(isTestPath('src/foo.kt'), false);
});

test('仅格式化无关文件默认拒绝，开关允许后才放行', () => {
    const blocked = evaluateProposal(
        [{ path: 'src/app.js', status: 'modified', formatOnly: true }],
        { sourceType: 'user_request', config }
    );
    assert.equal(blocked.allowed, false);
    assert.ok(codes(blocked).includes('UNRELATED_FORMAT'));

    const allowed = evaluateProposal(
        [{ path: 'src/app.js', status: 'modified', formatOnly: true }],
        { sourceType: 'user_request', config, allowFormatOnly: true }
    );
    assert.equal(allowed.allowed, true);
});

test('大改动保护：超过 maxAutoFiles 需要用户确认，自主巡检直接放弃', () => {
    const files = Array.from({ length: 11 }, (_, i) => ({ path: `src/f${i}.js`, status: 'modified' }));

    const user = evaluateProposal(files, { sourceType: 'user_request', config });
    assert.equal(user.allowed, false);
    assert.equal(user.requiresUserConfirmation, true);
    assert.equal(user.autoAbandoned, false);
    assert.ok(codes(user).includes('TOO_MANY_FILES'));

    const auto = evaluateProposal(files, { sourceType: 'agent_auto', config });
    assert.equal(auto.allowed, false);
    assert.equal(auto.requiresUserConfirmation, true);
    assert.equal(auto.autoAbandoned, true);
    assert.equal(auto.stats.fileCount, 11);

    const within = evaluateProposal(files.slice(0, 10), { sourceType: 'agent_auto', config });
    assert.equal(within.allowed, true);
});

test('非法路径被拒绝；glob 转换支持 ** 与 *', () => {
    const result = evaluateProposal(['../escape.js'], { sourceType: 'user_request', config });
    assert.equal(result.allowed, false);
    assert.ok(codes(result).includes('INVALID_PATH'));

    assert.equal(globToRegex('deploy/**').test('deploy/a/b.sh'), true);
    assert.equal(globToRegex('**/*.pem').test('cert.pem'), true);
    assert.equal(globToRegex('**/*.pem').test('a/b/c.pem'), true);
    assert.equal(globToRegex('src/*.js').test('src/a/b.js'), false);
});

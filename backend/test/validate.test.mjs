import test from 'node:test';
import assert from 'node:assert/strict';
import {
    inspectPayload,
    validateChangedFiles,
    validateRefName,
    validateRepoPath,
    validateWebhookEvent
} from '../src/validate.mjs';

function validPayload() {
    return {
        action: 'opened',
        pull_request: {
            number: 42,
            title: 'feat: demo',
            body: 'hello',
            head: { ref: 'auto/ai-fix-1' },
            base: { ref: 'main' }
        },
        repository: { full_name: 'v6r5/AuraLink' },
        sender: { login: 'alice' }
    };
}

function codes(result) {
    return result.errors.map((error) => error.code);
}

test('仓库路径校验：拒绝绝对路径、穿越、反斜杠、控制字符与超长路径', () => {
    assert.equal(validateRepoPath('src/app/main.mjs').ok, true);
    for (const bad of ['', '/etc/passwd', '../secret', 'a/../b', 'a//b', 'a\\b', 'C:/x', 'a\u0000b', 'x'.repeat(401)]) {
        const result = validateRepoPath(bad);
        assert.equal(result.ok, false, `应拒绝：${JSON.stringify(bad)}`);
        assert.ok(result.reason);
    }
    const traversal = validateRepoPath('a/../b');
    assert.equal(traversal.reason, 'PATH_TRAVERSAL');
});

test('引用名校验拒绝 ..、空格与非法字符', () => {
    assert.equal(validateRefName('auto/ai-fix-20261222-0330').ok, true);
    assert.equal(validateRefName('main').ok, true);
    for (const bad of ['a..b', 'a b', 'a~b', 'a^b', 'a:b', 'a?b', '/x', 'x/', 'x//y', 'x.lock', '']) {
        assert.equal(validateRefName(bad).ok, false, `应拒绝引用名：${bad}`);
    }
});

test('payload 检查：原型污染键、超深嵌套、超长字符串、NUL 字符', () => {
    const polluted = JSON.parse('{"__proto__":{"polluted":true},"ok":1}');
    assert.ok(inspectPayload(polluted).some((item) => item.code === 'UNSAFE_KEY'));
    assert.ok(inspectPayload({ a: { constructor: {} } }).some((item) => item.code === 'UNSAFE_KEY'));

    let deep = {};
    let cursor = deep;
    for (let i = 0; i < 20; i += 1) {
        cursor.next = {};
        cursor = cursor.next;
    }
    assert.ok(inspectPayload(deep).some((item) => item.code === 'PAYLOAD_TOO_DEEP'));
    assert.ok(inspectPayload({ text: 'x'.repeat(100001) }).some((item) => item.code === 'STRING_TOO_LONG'));
    assert.ok(inspectPayload({ text: 'a\u0000b' }).some((item) => item.code === 'INVALID_CHARACTER'));
});

test('Webhook 事件校验：合法通过，恶意文件名/分支/超长标题被拒', () => {
    assert.equal(validateWebhookEvent('pull_request', validPayload()).ok, true);
    assert.deepEqual(validateWebhookEvent('pull_request', validPayload()).errors, []);

    assert.ok(codes(validateWebhookEvent('Bad-Event', validPayload())).includes('INVALID_EVENT'));
    assert.ok(codes(validateWebhookEvent('pull_request', 'not-object')).includes('INVALID_PAYLOAD'));

    const traversal = validPayload();
    traversal.files = [{ filename: '../../etc/passwd' }];
    assert.ok(codes(validateWebhookEvent('pull_request', traversal)).includes('PATH_TRAVERSAL'));

    const badRef = validPayload();
    badRef.pull_request.head.ref = 'bad..ref';
    assert.ok(codes(validateWebhookEvent('pull_request', badRef)).includes('INVALID_REF'));

    const longTitle = validPayload();
    longTitle.pull_request.title = 'x'.repeat(513);
    assert.ok(codes(validateWebhookEvent('pull_request', longTitle)).includes('INVALID_FIELD'));

    assert.ok(validateChangedFiles(['src/a.js', 'tests/a.test.mjs']).length === 0);
    assert.ok(validateChangedFiles(['x'.repeat(401)]).length === 1);
});

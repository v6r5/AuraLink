import test from 'node:test';
import assert from 'node:assert/strict';
import {
    createLogger,
    isValidTraceId,
    resolveTraceId,
    sanitizeForLog
} from '../src/log.mjs';

function memoryStream() {
    return {
        lines: [],
        write(chunk) {
            this.lines.push(chunk);
        }
    };
}

test('日志行是可解析 JSON，包含 ts/level/event/traceId，并脱敏敏感值', () => {
    const stream = memoryStream();
    const logger = createLogger({
        level: 'debug',
        stream,
        clock: () => new Date('2026-12-22T03:00:00.000Z')
    });
    const privateKey = '-----BEGIN PRIVATE KEY-----\nSUPER-SECRET-KEY\n-----END PRIVATE KEY-----';
    const entry = logger.info('task.started', {
        traceId: 'trace-12345678',
        token: 'plain-token-value',
        nested: { password: 'p@ss', apiKey: 'api-key-value' },
        note: 'Authorization: Bearer abc.def.ghi',
        key: privateKey,
        count: 2
    });

    assert.equal(stream.lines.length, 1);
    assert.ok(stream.lines[0].endsWith('\n'));
    const parsed = JSON.parse(stream.lines[0]);
    assert.deepEqual(parsed, entry);
    assert.equal(parsed.ts, '2026-12-22T03:00:00.000Z');
    assert.equal(parsed.level, 'info');
    assert.equal(parsed.event, 'task.started');
    assert.equal(parsed.traceId, 'trace-12345678');
    assert.equal(parsed.token, '[REDACTED]');
    assert.equal(parsed.nested.password, '[REDACTED]');
    assert.equal(parsed.nested.apiKey, '[REDACTED]');
    assert.equal(parsed.key, '[REDACTED_PRIVATE_KEY]');
    assert.equal(parsed.count, 2);
    assert.ok(!stream.lines[0].includes('plain-token-value'));
    assert.ok(!stream.lines[0].includes('SUPER-SECRET-KEY'));
    assert.ok(!stream.lines[0].includes('abc.def.ghi'));
    assert.ok(parsed.note.includes('Bearer [REDACTED]'));
});

test('日志级别过滤生效', () => {
    const stream = memoryStream();
    const logger = createLogger({ level: 'warn', stream });
    assert.equal(logger.debug('a.b'), null);
    assert.equal(logger.info('a.b'), null);
    assert.equal(stream.lines.length, 0);
    logger.warn('a.warn', { traceId: 'trace-12345678' });
    logger.error('a.error', { traceId: 'trace-12345678' });
    assert.equal(stream.lines.length, 2);
    assert.equal(JSON.parse(stream.lines[0]).level, 'warn');
    assert.equal(JSON.parse(stream.lines[1]).level, 'error');
});

test('traceId 校验：合法沿用、非法或缺失重新生成', () => {
    assert.equal(isValidTraceId('trace-12345678'), true);
    assert.equal(isValidTraceId('short'), false);
    assert.equal(isValidTraceId('has space'), false);
    assert.equal(isValidTraceId('x'.repeat(65)), false);
    assert.equal(isValidTraceId(''), false);

    assert.equal(resolveTraceId('trace-12345678'), 'trace-12345678');
    assert.equal(resolveTraceId('  trace-12345678  '), 'trace-12345678');
    const generated = resolveTraceId('bad');
    assert.notEqual(generated, 'bad');
    assert.equal(isValidTraceId(generated), true);
    const generated2 = resolveTraceId(undefined);
    assert.equal(isValidTraceId(generated2), true);
    assert.notEqual(generated, generated2);
});

test('sanitizeForLog 处理循环引用与数组', () => {
    const loop = { name: 'x' };
    loop.self = loop;
    const cleaned = sanitizeForLog(loop);
    assert.equal(cleaned.name, 'x');
    assert.equal(cleaned.self, '[Circular]');
    const arr = sanitizeForLog([{ token: 'x' }, 'Bearer foo']);
    assert.deepEqual(arr, [{ token: '[REDACTED]' }, 'Bearer [REDACTED]']);
});

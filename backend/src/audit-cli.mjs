#!/usr/bin/env node
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { verifyAuditLog } from './audit.mjs';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const args = process.argv.slice(2);
const command = args[0] && !args[0].endsWith('.jsonl') ? args[0] : 'verify';
const fileArg = args[0] && args[0].endsWith('.jsonl') ? args[0] : args[1];
const dataDir = process.env.AURALINK_DATA_DIR || root;
const filePath = fileArg || process.env.AURALINK_AUDIT_FILE || path.join(dataDir, 'audit', 'audit.jsonl');

if (command !== 'verify') {
    console.error(JSON.stringify({ ok: false, error: `未知命令：${command}（仅支持 verify）` }));
    process.exit(2);
}

const result = verifyAuditLog(filePath);
console.log(JSON.stringify({ file: filePath, ...result }, null, 2));
process.exit(result.ok ? 0 : 1);

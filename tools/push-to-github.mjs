#!/usr/bin/env node
/**
 * 在没有 git 的环境里，用 GitHub REST API 把当前工作树发布到仓库。
 *
 * 用法：
 *   GITHUB_REPO=owner/repo GITHUB_TOKEN_FILE=/sdcard/dsh/.secrets/github-token \
 *     node tools/push-to-github.mjs "feat: initial scaffold"
 *
 * 也可以把 owner/repo 写进 /sdcard/dsh/.secrets/github-repo。
 * 默认分支 main；已存在的分支只做 fast-forward（force=false），不会强推。
 */
import { existsSync, readFileSync, readdirSync } from 'node:fs';
import { join, relative, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = fileURLToPath(new URL('..', import.meta.url));
const TOKEN_FILE = process.env.GITHUB_TOKEN_FILE || '/sdcard/dsh/.secrets/github-token';
const REPO_FILE = process.env.GITHUB_REPO_FILE || '/sdcard/dsh/.secrets/github-repo';
const IGNORE_DIRS = new Set(['.git', '.gradle', 'build', 'node_modules', '.idea', '.cxx']);
const IGNORE_FILES = new Set(['local.properties']);
const MAX_FILE_BYTES = 8 * 1024 * 1024;

function readSecret(envName, file, label) {
    const fromEnv = process.env[envName];
    if (fromEnv && fromEnv.trim()) return fromEnv.trim();
    if (existsSync(file)) return readFileSync(file, 'utf8').trim();
    throw new Error(`缺少${label}：设置 ${envName} 或写入 ${file}`);
}

const token = readSecret('GITHUB_TOKEN', TOKEN_FILE, ' GitHub token');
const repo = readSecret('GITHUB_REPO', REPO_FILE, '仓库（owner/repo）');
const [owner, name] = repo.split('/');
if (!owner || !name) throw new Error('仓库必须是 owner/repo 格式');
const branch = process.env.GITHUB_BRANCH || 'main';
const message = process.argv[2] || 'chore: publish workspace';
const API = 'https://api.github.com';

async function api(method, path, body) {
    const res = await fetch(`${API}${path}`, {
        method,
        headers: {
            Authorization: `Bearer ${token}`,
            Accept: 'application/vnd.github+json',
            'X-GitHub-Api-Version': '2022-11-28',
            'User-Agent': 'aura-link-publish',
            ...(body ? { 'Content-Type': 'application/json' } : {})
        },
        body: body ? JSON.stringify(body) : undefined
    });
    const text = await res.text();
    let json = null;
    try {
        json = text ? JSON.parse(text) : null;
    } catch {
        json = null;
    }
    if (!res.ok && res.status !== 404 && res.status !== 409) {
        const detail = json?.message || text.slice(0, 200);
        throw new Error(`${method} ${path} -> HTTP ${res.status} ${detail}`);
    }
    return { status: res.status, json };
}

function collect(dir, out) {
    for (const entry of readdirSync(dir, { withFileTypes: true })) {
        const full = join(dir, entry.name);
        if (entry.isDirectory()) {
            if (!IGNORE_DIRS.has(entry.name)) collect(full, out);
        } else if (entry.isFile()) {
            if (IGNORE_FILES.has(entry.name)) continue;
            const rel = relative(ROOT, full).split(sep).join('/');
            if (rel.endsWith('.keystore') || rel.endsWith('.jks') || rel.includes('/.secrets/')) continue;
            if (readFileSync(full).length > MAX_FILE_BYTES) {
                console.warn(`跳过超大文件：${rel}`);
                continue;
            }
            out.push({ full, rel });
        }
    }
}

const files = [];
collect(ROOT, files);
if (files.length === 0) throw new Error('工作树为空');

const repoRes = await api('GET', `/repos/${owner}/${name}`);
if (repoRes.status !== 200) throw new Error(`仓库 ${repo} 不可访问（HTTP ${repoRes.status}）`);
const defaultBranch = repoRes.json.default_branch || branch;

const branchRef = await api('GET', `/repos/${owner}/${name}/git/ref/heads/${branch}`);
let parentCommit = null;
let baseTree = null;
let branchExists = branchRef.status === 200;
if (branchExists) {
    parentCommit = branchRef.json.object.sha;
    const commitRes = await api('GET', `/repos/${owner}/${name}/git/commits/${parentCommit}`);
    baseTree = commitRes.json.tree.sha;
} else {
    // 空仓库，或从默认分支分叉
    const defaultRef = await api('GET', `/repos/${owner}/${name}/git/ref/heads/${defaultBranch}`);
    if (defaultRef.status === 200) {
        parentCommit = defaultRef.json.object.sha;
        const commitRes = await api('GET', `/repos/${owner}/${name}/git/commits/${parentCommit}`);
        baseTree = commitRes.json.tree.sha;
    }
}

console.log(`发布 ${files.length} 个文件 → ${repo}@${branch}（${branchExists ? 'fast-forward' : '新建分支'}）`);

const tree = [];
for (const file of files) {
    const content = readFileSync(file.full);
    const blob = await api('POST', `/repos/${owner}/${name}/git/blobs`, {
        content: content.toString('base64'),
        encoding: 'base64'
    });
    if (blob.status !== 201) throw new Error(`上传 blob 失败：${file.rel}（HTTP ${blob.status}）`);
    tree.push({ path: file.rel, mode: '100644', type: 'blob', sha: blob.json.sha });
}

const treeBody = { tree };
if (baseTree) treeBody.base_tree = baseTree;
const treeRes = await api('POST', `/repos/${owner}/${name}/git/trees`, treeBody);
if (treeRes.status !== 201) throw new Error(`创建 tree 失败（HTTP ${treeRes.status}）：${treeRes.json?.message || ''}`);

const commitRes = await api('POST', `/repos/${owner}/${name}/git/commits`, {
    message,
    tree: treeRes.json.sha,
    parents: parentCommit ? [parentCommit] : []
});
if (commitRes.status !== 201) throw new Error(`创建 commit 失败（HTTP ${commitRes.status}）：${commitRes.json?.message || ''}`);
const commitSha = commitRes.json.sha;

if (branchExists) {
    const patchRes = await api('PATCH', `/repos/${owner}/${name}/git/refs/heads/${branch}`, {
        sha: commitSha,
        force: false
    });
    if (patchRes.status !== 200) throw new Error(`更新分支失败（HTTP ${patchRes.status}）：${patchRes.json?.message || ''}`);
} else {
    const createRes = await api('POST', `/repos/${owner}/${name}/git/refs`, {
        ref: `refs/heads/${branch}`,
        sha: commitSha
    });
    if (createRes.status !== 201) throw new Error(`创建分支失败（HTTP ${createRes.status}）：${createRes.json?.message || ''}`);
    if (defaultBranch !== branch) {
        const repoNow = await api('GET', `/repos/${owner}/${name}`);
        if (repoNow.json?.size === 0 || repoNow.json?.default_branch !== branch) {
            await api('PATCH', `/repos/${owner}/${name}`, { default_branch: branch });
        }
    }
}

console.log(`完成：${commitSha}`);
console.log(`https://github.com/${owner}/${name}/tree/${branch}`);

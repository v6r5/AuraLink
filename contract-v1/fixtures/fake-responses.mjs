import { readFileSync } from 'node:fs';

const SPEC_URL = new URL('../host-adapter-contract.v1.json', import.meta.url);
export const spec = JSON.parse(readFileSync(SPEC_URL, 'utf8'));

export const HOST_ID = 'host-fake';
export const NOW = '2026-12-21T00:00:00.000Z';

export function avail(status, reasons = [], source = 'fake-adapter'){
  return { status, reasons: [...reasons], source, checkedAt: NOW };
}

export function base(data, status = 'ready', reasons = [], hostId = HOST_ID){
  return {
    hostId,
    schemaVersion: spec.version,
    generatedAt: NOW,
    availability: avail(status, reasons),
    data
  };
}

export function errorRes(code, message, details, hostId = HOST_ID){
  const meta = spec.errorCodes[code] || { retryable: false };
  const error = { code, message, retryable: meta.retryable };
  if(details) error.details = details;
  return { hostId, schemaVersion: spec.version, generatedAt: NOW, error };
}

// ---------- 能力表 ----------
const CAP_OVERRIDES = {
  approvals: { status: 'unavailable', reasons: ['NO_PROVIDER'] },
  writing: { status: 'unavailable', reasons: ['NOT_INSTALLED'] },
  library: { status: 'unavailable', reasons: ['NOT_INSTALLED'] }
};

function capEntry(key, def){
  let status = 'ready';
  let reasons = [];
  if(def.alwaysUnavailable){ status = 'unavailable'; reasons = ['UNSUPPORTED']; }
  else if(CAP_OVERRIDES[key]){ status = CAP_OVERRIDES[key].status; reasons = CAP_OVERRIDES[key].reasons; }
  return {
    status,
    writable: status === 'ready' ? def.writable : false,
    source: 'fake-source:' + key,
    reasons,
    checkedAt: NOW
  };
}

export function fakeCapabilityTable(){
  const out = {};
  for(const [key, def] of Object.entries(spec.capabilities)){
    const entry = capEntry(key, def);
    if(def.subcapabilities){
      entry.subcapabilities = {};
      for(const [subKey, subDef] of Object.entries(def.subcapabilities)){
        entry.subcapabilities[subKey] = capEntry(subKey, subDef);
      }
    }
    out[key] = entry;
  }
  return out;
}

// ---------- 合法假响应 ----------
export const metaReady = base({
  hostId: HOST_ID,
  hostKind: 'phone',
  hostName: 'Fake Phone',
  dshVersion: '0.3.0-rc.4',
  adapterVersion: '1.0.0',
  contract: { major: 1, minor: 0 },
  capabilities: fakeCapabilityTable()
}, 'ready', [], HOST_ID);
metaReady.availability.source = 'adapter';

export const healthOk = base({ status: 'ok', dependencies: [{ name: 'dsh', status: 'ok' }] }, 'ready', []);

export const operationsSucceeded = base({ operationId: 'op_dispatch_1', status: 'succeeded', result: { taskId: 't_new_1' } });

export const inboxPartial = base({
  items: [{ id: 'gate:02', category: 'gate', title: '首页 demo 已产出，等你确认视觉方向', source: 'Worker-1', at: NOW, taskId: 't2', actionHints: ['open-gate'] }],
  categories: [
    { key: 'gate', availability: avail('ready', [], 'tasks'), items: [{ id: 'gate:02', title: '首页 demo 已产出，等你确认视觉方向' }] },
    { key: 'approval', availability: avail('unavailable', ['NO_PROVIDER'], 'approvals'), items: null },
    { key: 'blocked', availability: avail('ready', [], 'tasks'), items: [] }
  ]
}, 'partial', ['NO_PROVIDER']);

export const tasksLiveEmpty = base({ items: [], nextCursor: null });

export const taskDetailPartial = base({
  overview: { availability: avail('ready', [], 'goals'), title: 'UI 视觉确认：首页 demo', status: 'waiting_confirm' },
  messages: { availability: avail('unavailable', ['NO_PROVIDER'], 'goals'), items: null },
  subtasks: { availability: avail('ready', [], 'goals'), items: [] },
  outputs: { availability: avail('ready', [], 'artifacts'), items: [{ id: 'art_1', name: '视觉规范草案.md' }] }
}, 'partial', ['NO_PROVIDER']);

export const dispatchSuccess = base({ taskId: 't_new_1', operationId: 'op_dispatch_1' });

export const vibecodingTemplates = base({
  templates: [{
    id: 'vibe-default@1', name: 'Vibe 默认', version: 1, defaultStartStepId: '00',
    confirmationGate: ['00', '01', '02', '06', '08'],
    steps: [{ id: '00', title: '建仓' }, { id: '01', title: '写 PRD' }]
  }]
});

export const vibecodingProject = base({
  project: {
    id: 'vp_demo', title: '个人记账小工具', idea: '记录每日收支', templateId: 'vibe-default@1',
    round: 1, status: 'waiting_confirm', version: 3, currentStepId: '02', currentRoundId: 'vr_1',
    steps: [
      { stepId: '00', status: 'done', artifactIds: [] },
      { stepId: '01', status: 'done', artifactIds: ['va_01'] },
      { stepId: '02', status: 'waiting_confirm', taskId: 't2', artifactIds: ['va_02'] }
    ],
    rounds: [{ id: 'vr_1', index: 1, startStepId: '00' }]
  }
});

export const approvalsUnavailableError = errorRes('CAPABILITY_UNAVAILABLE', '审批提供方未落地', { reason: 'NO_PROVIDER' });
export const versionUnsupportedError = errorRes('VERSION_UNSUPPORTED', '只支持契约主版本 1', { hostMajor: 1, hostMinor: 0, requested: '2.0' });
export const notFoundError = errorRes('NOT_FOUND', '资源不存在', { resource: 'task', id: 't_missing' });
export const conflictError = errorRes('CONFLICT', '版本冲突', { reason: 'VERSION_CONFLICT' });
export const unsupportedFieldError = errorRes('UNSUPPORTED_FIELD', '宿主未受理字段 collaboration', { field: 'collaboration' });

// ---------- 故意违规的假响应（给校验器负向用例） ----------
export const invalidFixtures = {
  unavailableWithData: base({ items: [] }, 'unavailable', ['NO_PROVIDER']),
  partialNoReasons: base({ items: [] }, 'partial', []),
  readyNullData: base(null, 'ready', []),
  unknownStatus: base({}, 'ok', []),
  missingHost: (() => { const r = base({}); delete r.hostId; return r; })(),
  badSchemaVersion: { ...base({}), schemaVersion: '2.0' },
  badTimestamp: { ...base({}), generatedAt: 'yesterday' },
  unknownReason: base(null, 'unavailable', ['WHATEVER'])
};

export const invalidErrorFixtures = {
  unknownCode: errorRes('TEAPOT', '我不是茶壶', {}),
  withData: { ...notFoundError, data: [] },
  missingMessage: (() => { const r = JSON.parse(JSON.stringify(notFoundError)); delete r.error.message; return r; })()
};

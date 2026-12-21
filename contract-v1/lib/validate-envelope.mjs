import { readFileSync } from 'node:fs';

const SPEC_URL = new URL('../host-adapter-contract.v1.json', import.meta.url);
export const contractSpec = JSON.parse(readFileSync(SPEC_URL, 'utf8'));

const ISO_UTC = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?Z$/;

export function findEndpoint(spec, endpointId){
  return spec.endpoints.find((e) => e.id === endpointId) || null;
}

export function validateBlockAvailability(spec, av, label = 'availability'){
  const errs = [];
  if(!av || typeof av !== 'object' || Array.isArray(av)) return [label + ' 必须是对象'];
  for(const f of spec.envelope.availability.requiredFields){
    if(!(f in av)) errs.push(label + ' 缺少字段 ' + f);
  }
  if(!spec.envelope.availability.statusEnum.includes(av.status)) errs.push(label + '.status 非法: ' + av.status);
  if(!Array.isArray(av.reasons) || av.reasons.some((r) => typeof r !== 'string')) errs.push(label + '.reasons 必须是字符串数组');
  if(typeof av.source !== 'string' || !av.source) errs.push(label + '.source 必须是非空字符串');
  if(typeof av.checkedAt !== 'string' || !ISO_UTC.test(av.checkedAt)) errs.push(label + '.checkedAt 必须是 UTC ISO-8601');
  const reasons = Array.isArray(av.reasons) ? av.reasons : [];
  for(const r of reasons){
    if(!spec.capabilityReasonCodes.includes(r)) errs.push(label + '.reasons 含未知原因码: ' + r);
  }
  if((av.status === 'unavailable' || av.status === 'partial') && reasons.length === 0) errs.push(label + ' 为 ' + av.status + ' 时必须带至少一个 reasons');
  return errs;
}

export function validateEnvelope(spec, endpointId, res){
  const errs = [];
  if(!findEndpoint(spec, endpointId)) errs.push('未知端点: ' + endpointId);
  if(!res || typeof res !== 'object' || Array.isArray(res)) return { ok: false, errors: ['响应必须是 JSON 对象'] };
  for(const f of spec.envelope.requiredFields){
    if(!(f in res)) errs.push('缺少顶层字段 ' + f);
  }
  if(typeof res.hostId !== 'string' || !res.hostId) errs.push('hostId 必须是非空字符串');
  if(typeof res.generatedAt !== 'string' || !ISO_UTC.test(res.generatedAt)) errs.push('generatedAt 必须是 UTC ISO-8601');
  if(typeof res.schemaVersion !== 'string' || !new RegExp(spec.envelope.schemaVersionPattern).test(res.schemaVersion)) errs.push('schemaVersion 不符合 ' + spec.envelope.schemaVersionPattern);
  errs.push(...validateBlockAvailability(spec, res.availability));
  if('data' in res){
    if(res.availability && res.availability.status === 'unavailable' && res.data !== null) errs.push('status=unavailable 时 data 必须为 null');
    if(res.availability && (res.availability.status === 'ready' || res.availability.status === 'partial') && res.data === null) errs.push('status=' + res.availability.status + ' 时 data 不能为 null');
  }
  return { ok: errs.length === 0, errors: errs };
}

export function validateErrorEnvelope(spec, httpStatus, res){
  const errs = [];
  if(!res || typeof res !== 'object' || Array.isArray(res)) return { ok: false, errors: ['错误响应必须是 JSON 对象'] };
  for(const f of spec.errorEnvelope.requiredFields){
    if(!(f in res)) errs.push('缺少顶层字段 ' + f);
  }
  if('data' in res) errs.push('错误响应不得携带 data');
  if(typeof res.hostId !== 'string' || !res.hostId) errs.push('hostId 必须是非空字符串');
  if(typeof res.generatedAt !== 'string' || !ISO_UTC.test(res.generatedAt)) errs.push('generatedAt 必须是 UTC ISO-8601');
  if(typeof res.schemaVersion !== 'string' || !new RegExp(spec.envelope.schemaVersionPattern).test(res.schemaVersion)) errs.push('schemaVersion 不合法');
  const e = res.error;
  if(!e || typeof e !== 'object' || Array.isArray(e)) return { ok: false, errors: [...errs, 'error 必须是对象'] };
  for(const f of spec.errorEnvelope.errorRequiredFields){
    if(!(f in e)) errs.push('error 缺少字段 ' + f);
  }
  const meta = spec.errorCodes[e.code];
  if(!meta) errs.push('未知错误码: ' + e.code);
  if(meta && httpStatus !== meta.http) errs.push('HTTP 状态 ' + httpStatus + ' 与错误码 ' + e.code + ' 规定的 ' + meta.http + ' 不符');
  if(meta && e.retryable !== meta.retryable) errs.push('retryable 与错误码 ' + e.code + ' 规定值不符');
  if(typeof e.message !== 'string' || !e.message) errs.push('error.message 必须是非空字符串');
  if(typeof e.retryable !== 'boolean') errs.push('error.retryable 必须是布尔值');
  if('details' in e && e.details !== undefined){
    if(!e.details || typeof e.details !== 'object' || Array.isArray(e.details)) errs.push('error.details 必须是对象');
    else if(typeof e.details.reason === 'string' && e.details.reason){
      const allowed = e.code === 'CAPABILITY_UNAVAILABLE' ? spec.capabilityReasonCodes : [...spec.capabilityReasonCodes, ...Object.keys(spec.capabilityDetailReasons)];
      if(!allowed.includes(e.details.reason)) errs.push('error.details.reason 未登记: ' + e.details.reason);
      if(e.code === 'CAPABILITY_UNAVAILABLE' && !spec.capabilityReasonCodes.includes(e.details.reason)) errs.push('CAPABILITY_UNAVAILABLE 的 reason 必须取能力原因码');
    }
  }
  return { ok: errs.length === 0, errors: errs };
}

function validateCapabilityEntry(spec, label, entry, specEntry){
  const errs = [];
  if(!entry || typeof entry !== 'object') return [label + ' 必须是对象'];
  if(!spec.envelope.availability.statusEnum.includes(entry.status)) errs.push(label + '.status 非法: ' + entry.status);
  if(typeof entry.writable !== 'boolean') errs.push(label + '.writable 必须是布尔值');
  if(typeof entry.source !== 'string' || !entry.source) errs.push(label + '.source 必须是非空字符串');
  if(!Array.isArray(entry.reasons) || entry.reasons.some((r) => typeof r !== 'string')) errs.push(label + '.reasons 必须是字符串数组');
  if(typeof entry.checkedAt !== 'string' || !ISO_UTC.test(entry.checkedAt)) errs.push(label + '.checkedAt 必须是 UTC ISO-8601');
  const reasons = Array.isArray(entry.reasons) ? entry.reasons : [];
  for(const r of reasons){
    if(!spec.capabilityReasonCodes.includes(r)) errs.push(label + '.reasons 含未知原因码: ' + r);
  }
  if((entry.status === 'unavailable' || entry.status === 'partial') && reasons.length === 0) errs.push(label + ' 为 ' + entry.status + ' 时必须带 reasons');
  if(specEntry && specEntry.writable === false && entry.writable === true) errs.push(label + ' 按契约不可写，但 writable=true');
  return errs;
}

export function validateCapabilityTable(spec, caps){
  const errs = [];
  if(!caps || typeof caps !== 'object' || Array.isArray(caps)) return { ok: false, errors: ['capabilities 必须是对象'] };
  for(const [key, specEntry] of Object.entries(spec.capabilities)){
    if(!(key in caps)){ errs.push('缺少能力键 ' + key); continue; }
    errs.push(...validateCapabilityEntry(spec, 'capabilities.' + key, caps[key], specEntry));
    if(specEntry.subcapabilities){
      const sub = caps[key].subcapabilities;
      if(!sub || typeof sub !== 'object'){ errs.push('capabilities.' + key + '.subcapabilities 缺失'); continue; }
      for(const [subKey, subSpec] of Object.entries(specEntry.subcapabilities)){
        if(!(subKey in sub)){ errs.push('缺少子能力 ' + key + '.' + subKey); continue; }
        errs.push(...validateCapabilityEntry(spec, 'capabilities.' + key + '.' + subKey, sub[subKey], subSpec));
        if(subSpec.alwaysUnavailable){
          if(sub[subKey].status !== 'unavailable') errs.push(key + '.' + subKey + ' 必须恒为 unavailable');
          if(!Array.isArray(sub[subKey].reasons) || sub[subKey].reasons.length === 0) errs.push(key + '.' + subKey + ' 为 unavailable 时必须带 reasons');
        }
      }
    }
  }
  return { ok: errs.length === 0, errors: errs };
}

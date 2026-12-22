import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='write-token-0123456789';
const auth=(e={})=>({Authorization:'Bearer '+TOKEN,'X-Contract-Version':'1.2',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:'http://127.0.0.1:'+port+'/host-adapter/v1',close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'write'}],services});
test('未注入 memoryMergeProvider：POST /memories/{id}/merge 503', async()=>{
  const s=await start(make({}));
  try{const r=await fetch(s.base+'/memories/m1/merge',{method:'POST',headers:auth({'content-type':'application/json'}),body:JSON.stringify({absorbIds:['m2'],expectedVersion:0})}); assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');}finally{await s.close();}
});
test('merge 缺 expectedVersion → 400 EXPECTED_VERSION_REQUIRED', async()=>{
  const s=await start(make({memoryMergeProvider:{merge:async()=>({id:'m1',version:1})}}));
  try{const r=await fetch(s.base+'/memories/m1/merge',{method:'POST',headers:auth({'content-type':'application/json','idempotency-key':'k1'}),body:JSON.stringify({absorbIds:['m2']})}); assert.equal(r.status,400); assert.equal((await r.json()).error.details.reason,'EXPECTED_VERSION_REQUIRED');}finally{await s.close();}
});
test('merge 成功（absorbed 透传）', async()=>{
  const s=await start(make({memoryMergeProvider:{merge:async(a)=>{assert.equal(a.id,'m1');assert.deepEqual(a.absorbIds,['m2']);return {id:'m1',version:2,absorbed:['m2']};}}}));
  try{const r=await fetch(s.base+'/memories/m1/merge',{method:'POST',headers:auth({'content-type':'application/json','idempotency-key':'k2'}),body:JSON.stringify({absorbIds:['m2'],expectedVersion:1})}); assert.equal(r.status,200); const d=(await r.json()).data; assert.equal(d.version,2); assert.deepEqual(d.absorbed,['m2']);}finally{await s.close();}
});
test('未注入 memoryPoliciesProvider：GET /memory-policies 503', async()=>{
  const s=await start(make({}));
  try{const r=await fetch(s.base+'/memory-policies',{headers:auth()}); assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');}finally{await s.close();}
});
test('策略 GET 归一化 + PUT 成功', async()=>{
  let ver=3;
  const s=await start(make({memoryPoliciesProvider:{get:async()=>({policies:[{key:'retention',value:'30d'}],version:ver}),put:async(a)=>{assert.equal(a.expectedVersion,3);ver=4;return {policies:a.policies,version:4};}}}));
  try{const g=await fetch(s.base+'/memory-policies',{headers:auth()}); assert.equal(g.status,200); const dg=(await g.json()).data; assert.equal(dg.version,3); assert.equal(dg.policies.length,1);
    const p=await fetch(s.base+'/memory-policies',{method:'PUT',headers:auth({'content-type':'application/json','idempotency-key':'p1'}),body:JSON.stringify({policies:[{key:'retention',value:'7d'}],expectedVersion:3})}); assert.equal(p.status,200); assert.equal((await p.json()).data.version,4);}finally{await s.close();}
});
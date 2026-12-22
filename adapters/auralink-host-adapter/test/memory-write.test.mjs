import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='write-token-0123456789';
const auth=(e={})=>({Authorization:'Bearer '+TOKEN,'X-Contract-Version':'1.2',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:'http://127.0.0.1:'+port+'/host-adapter/v1',close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'write'}],services});
test('未注入 memoryWriteProvider：PUT /memories/{id} 503 NO_PROVIDER', async()=>{
  const s=await start(make({}));
  try{const r=await fetch(s.base+'/memories/m1',{method:'PUT',headers:auth({'content-type':'application/json'}),body:JSON.stringify({content:'x',expectedVersion:0})}); assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');}finally{await s.close();}
});
test('PUT 缺 expectedVersion → 400 EXPECTED_VERSION_REQUIRED', async()=>{
  const s=await start(make({memoryWriteProvider:{put:async()=>({id:'m1',version:1})}}));
  try{const r=await fetch(s.base+'/memories/m1',{method:'PUT',headers:auth({'content-type':'application/json','idempotency-key':'k1'}),body:JSON.stringify({content:'x'})}); assert.equal(r.status,400); assert.equal((await r.json()).error.details.reason,'EXPECTED_VERSION_REQUIRED');}finally{await s.close();}
});
test('PUT 缺 Idempotency-Key → 400 IDEMPOTENCY_KEY_REQUIRED', async()=>{
  const s=await start(make({memoryWriteProvider:{put:async()=>({id:'m1',version:1})}}));
  try{const r=await fetch(s.base+'/memories/m1',{method:'PUT',headers:auth({'content-type':'application/json'}),body:JSON.stringify({content:'x',expectedVersion:0})}); assert.equal(r.status,400); assert.equal((await r.json()).error.details.reason,'IDEMPOTENCY_KEY_REQUIRED');}finally{await s.close();}
});
test('PUT 成功并幂等重放', async()=>{
  let puts=0;
  const s=await start(make({memoryWriteProvider:{put:async(a)=>{puts++;assert.equal(a.id,'m1');return {id:'m1',version:1,updatedAt:'2026-12-22T00:00:00Z'};}}}));
  const body=JSON.stringify({content:'改后',expectedVersion:0});
  const h=auth({'content-type':'application/json','idempotency-key':'k2'});
  try{const r1=await fetch(s.base+'/memories/m1',{method:'PUT',headers:h,body}); assert.equal(r1.status,200); const d=(await r1.json()).data; assert.equal(d.id,'m1'); assert.equal(d.version,1);
    const r2=await fetch(s.base+'/memories/m1',{method:'PUT',headers:h,body}); assert.equal(r2.status,200); assert.equal(r2.headers.get('idempotency-replayed'),'true'); assert.equal(puts,1);}finally{await s.close();}
});
test('PUT 版本冲突 → 409 VERSION_CONFLICT', async()=>{
  const s=await start(make({memoryWriteProvider:{put:async()=>{const e=new Error('stale');e.code='VERSION_CONFLICT';throw e;}}}));
  try{const r=await fetch(s.base+'/memories/m1',{method:'PUT',headers:auth({'content-type':'application/json','idempotency-key':'k3'}),body:JSON.stringify({content:'x',expectedVersion:3})}); assert.equal(r.status,409); assert.equal((await r.json()).error.details.reason,'VERSION_CONFLICT');}finally{await s.close();}
});
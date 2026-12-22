import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='write-token-0123456789';
const auth=(e={})=>({Authorization:'Bearer '+TOKEN,'X-Contract-Version':'1.2',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:'http://127.0.0.1:'+port+'/host-adapter/v1',close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'write'}],services});
test('未注入 memoryImportProvider：POST /memories/import 503 NO_PROVIDER', async()=>{
  const s=await start(make({}));
  try{const r=await fetch(s.base+'/memories/import',{method:'POST',headers:auth({'content-type':'application/json'}),body:JSON.stringify({records:[{content:'x'}]})}); assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');}finally{await s.close();}
});
test('缺 Idempotency-Key → 400 IDEMPOTENCY_KEY_REQUIRED', async()=>{
  const s=await start(make({memoryImportProvider:{import:async()=>({written:1})}}));
  try{const r=await fetch(s.base+'/memories/import',{method:'POST',headers:auth({'content-type':'application/json'}),body:JSON.stringify({records:[{content:'x'}]})}); assert.equal(r.status,400); assert.equal((await r.json()).error.details.reason,'IDEMPOTENCY_KEY_REQUIRED');}finally{await s.close();}
});
test('records 空 → 400 INVALID_BODY', async()=>{
  const s=await start(make({memoryImportProvider:{import:async()=>({written:1})}}));
  try{const r=await fetch(s.base+'/memories/import',{method:'POST',headers:auth({'content-type':'application/json','idempotency-key':'k1'}),body:JSON.stringify({records:[]})}); assert.equal(r.status,400); assert.equal((await r.json()).error.details.reason,'INVALID_BODY');}finally{await s.close();}
});
test('导入成功并幂等重放', async()=>{
  let calls=0;
  const s=await start(make({memoryImportProvider:{import:async(a)=>{calls++;assert.equal(a.records.length,2);return {written:2,skipped:[{index:1,reason:'dup'}]};}}}));
  const body=JSON.stringify({records:[{content:'a'},{content:'b'}],scope:'s1'});
  const h=auth({'content-type':'application/json','idempotency-key':'k2'});
  try{const r1=await fetch(s.base+'/memories/import',{method:'POST',headers:h,body}); assert.equal(r1.status,200); const d=(await r1.json()).data; assert.equal(d.written,2); assert.equal(d.skipped.length,1);
    const r2=await fetch(s.base+'/memories/import',{method:'POST',headers:h,body}); assert.equal(r2.status,200); assert.equal(r2.headers.get('idempotency-replayed'),'true'); assert.equal(calls,1);}finally{await s.close();}
});
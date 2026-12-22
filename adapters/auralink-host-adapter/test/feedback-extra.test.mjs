import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='read-token-0123456789'; const WT='write-token-0123456789';
const auth=(t=WT,e={})=>({Authorization:`Bearer ${t}`,'X-Contract-Version':'1.0',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:`http://127.0.0.1:${port}/host-adapter/v1`,close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'read'},{token:WT,scope:'write'}],services});
const sha='a'.repeat(64);

test('POST /feedback/attachments：read 403；缺幂等 400；缺 provider 503；成功 201 + 重放', async()=>{
  const nop=await start(make({}));
  try{const r=await fetch(nop.base+'/feedback/attachments',{method:'POST',headers:auth(WT,{'Idempotency-Key':'k'}),body:JSON.stringify({ticketId:'t',fileName:'a',size:1,sha256:sha})}); assert.equal(r.status,503);}finally{await nop.close();}
  let calls=0;
  const s=await start(make({feedbackProvider:{get:async()=>({}),attach:async(i)=>{calls++;return{attachmentId:'AT-1'};}}}));
  try{
    const r403=await fetch(s.base+'/feedback/attachments',{method:'POST',headers:auth(TOKEN,{'Idempotency-Key':'k'}),body:JSON.stringify({ticketId:'t',fileName:'a',size:1,sha256:sha})}); assert.equal(r403.status,403);
    const r400=await fetch(s.base+'/feedback/attachments',{method:'POST',headers:auth(),body:JSON.stringify({ticketId:'t',fileName:'a',size:1,sha256:sha})}); assert.equal(r400.status,400); assert.equal((await r400.json()).error.details.reason,'IDEMPOTENCY_KEY_REQUIRED');
    const body=JSON.stringify({ticketId:'t',fileName:'a',size:1,sha256:sha});
    const ok=await fetch(s.base+'/feedback/attachments',{method:'POST',headers:auth(WT,{'Idempotency-Key':'kk'}),body}); assert.equal(ok.status,201); assert.equal((await ok.json()).data.attachmentId,'AT-1');
    const rp=await fetch(s.base+'/feedback/attachments',{method:'POST',headers:auth(WT,{'Idempotency-Key':'kk'}),body}); assert.equal(rp.status,201); assert.equal(rp.headers.get('idempotency-replayed'),'true'); assert.equal(calls,1);
  }finally{await s.close();}
});

test('POST /diagnostics/export：缺 provider 503；缺 scope 400；成功 201', async()=>{
  const nop=await start(make({}));
  try{const r=await fetch(nop.base+'/diagnostics/export',{method:'POST',headers:auth(WT,{'Idempotency-Key':'k'}),body:JSON.stringify({scope:'feedback'})}); assert.equal(r.status,503);}finally{await nop.close();}
  const s=await start(make({diagnosticsProvider:{export:async(i)=>({exportId:'DG-1',status:'ok'})}}));
  try{
    const r400=await fetch(s.base+'/diagnostics/export',{method:'POST',headers:auth(WT,{'Idempotency-Key':'k'}),body:JSON.stringify({})}); assert.equal(r400.status,400); assert.equal((await r400.json()).error.details.reason,'SCOPE_REQUIRED');
    const ok=await fetch(s.base+'/diagnostics/export',{method:'POST',headers:auth(WT,{'Idempotency-Key':'kk'}),body:JSON.stringify({scope:'feedback'})}); assert.equal(ok.status,201); const d=(await ok.json()).data; assert.equal(d.exportId,'DG-1'); assert.equal(d.status,'ok');
  }finally{await s.close();}
});

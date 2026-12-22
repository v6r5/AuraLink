import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const WT='write-token-0123456789'; const RT='read-token-0123456789';
const auth=(t=WT,e={})=>({Authorization:`Bearer ${t}`,'X-Contract-Version':'1.0',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:`http://127.0.0.1:${port}/host-adapter/v1`,close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:RT,scope:'read'},{token:WT,scope:'write'}],services});
test('POST /feedback/tickets/{id}/comments：read 403；缺幂等 400；缺 provider 503；成功 201 + 重放', async()=>{
  const nop=await start(make({}));
  try{const r=await fetch(nop.base+'/feedback/tickets/FB-1/comments',{method:'POST',headers:auth(WT,{'Idempotency-Key':'k'}),body:JSON.stringify({text:'hi'})}); assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');}finally{await nop.close();}
  let calls=0;
  const s=await start(make({feedbackProvider:{get:async()=>({}),addComment:async(i)=>{calls++;return{commentId:'C-1'};}}}));
  try{
    const r403=await fetch(s.base+'/feedback/tickets/FB-1/comments',{method:'POST',headers:auth(RT,{'Idempotency-Key':'k'}),body:JSON.stringify({text:'hi'})}); assert.equal(r403.status,403);
    const r400=await fetch(s.base+'/feedback/tickets/FB-1/comments',{method:'POST',headers:auth(WT),body:JSON.stringify({text:'hi'})}); assert.equal(r400.status,400); assert.equal((await r400.json()).error.details.reason,'IDEMPOTENCY_KEY_REQUIRED');
    const body=JSON.stringify({text:'hi'});
    const ok=await fetch(s.base+'/feedback/tickets/FB-1/comments',{method:'POST',headers:auth(WT,{'Idempotency-Key':'kk'}),body}); assert.equal(ok.status,201); assert.equal((await ok.json()).data.commentId,'C-1');
    const rp=await fetch(s.base+'/feedback/tickets/FB-1/comments',{method:'POST',headers:auth(WT,{'Idempotency-Key':'kk'}),body}); assert.equal(rp.status,201); assert.equal(rp.headers.get('idempotency-replayed'),'true'); assert.equal(calls,1);
  }finally{await s.close();}
});

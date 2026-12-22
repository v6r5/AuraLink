import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='read-token-0123456789'; const WT='write-token-0123456789';
const auth=(t=WT,e={})=>({Authorization:`Bearer ${t}`,'X-Contract-Version':'1.0',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:`http://127.0.0.1:${port}/host-adapter/v1`,close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'read'},{token:WT,scope:'write'}],services});

test('POST /feedback/tickets：read token 403；缺 provider 503；缺幂等键 400；缺 title 400', async()=>{
  const s=await start(make({feedbackProvider:{get:async()=>({items:[{id:'x'}]}),create:async(i)=>({id:'FB-9',...i})}}));
  try{
    const r1=await fetch(s.base+'/feedback/tickets',{method:'POST',headers:auth(TOKEN,{'Idempotency-Key':'k'}),body:JSON.stringify({type:'Bug',title:'t'})});
    assert.equal(r1.status,403);
    const r2=await fetch(s.base+'/feedback/tickets',{method:'POST',headers:auth(),body:JSON.stringify({type:'Bug',title:'t'})});
    assert.equal(r2.status,400); assert.equal((await r2.json()).error.details.reason,'IDEMPOTENCY_KEY_REQUIRED');
    const r3=await fetch(s.base+'/feedback/tickets',{method:'POST',headers:auth(WT,{'Idempotency-Key':'k'}),body:JSON.stringify({type:'Bug'})});
    assert.equal(r3.status,400); assert.equal((await r3.json()).error.details.reason,'TITLE_REQUIRED');
  }finally{await s.close();}
  const nop=await start(make({}));
  try{const r=await fetch(nop.base+'/feedback/tickets',{method:'POST',headers:auth(WT,{'Idempotency-Key':'k'}),body:JSON.stringify({type:'Bug',title:'t'})});
    assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');}finally{await nop.close();}
});

test('POST /feedback/tickets：201 建单 + 同键重放；provider 不回 id → 502', async()=>{
  let calls=0;
  const s=await start(make({feedbackProvider:{get:async()=>({items:[]}),create:async(i)=>{calls++;return{id:'FB-1',status:'新受理',...i};}}}));
  try{
    const body=JSON.stringify({type:'Bug',title:'崩溃',description:'d'});
    const r=await fetch(s.base+'/feedback/tickets',{method:'POST',headers:auth(WT,{'Idempotency-Key':'kk'}),body});
    assert.equal(r.status,201); assert.equal((await r.json()).data.id,'FB-1');
    const rp=await fetch(s.base+'/feedback/tickets',{method:'POST',headers:auth(WT,{'Idempotency-Key':'kk'}),body});
    assert.equal(rp.status,201); assert.equal(rp.headers.get('idempotency-replayed'),'true'); assert.equal(calls,1);
  }finally{await s.close();}
  const bad=await start(make({feedbackProvider:{get:async()=>({items:[]}),create:async()=>({})}}));
  try{const r=await fetch(bad.base+'/feedback/tickets',{method:'POST',headers:auth(WT,{'Idempotency-Key':'z'}),body:JSON.stringify({type:'Bug',title:'t'})});
    assert.equal(r.status,502);}finally{await bad.close();}
});

import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='read-token-0123456789';
const auth=(e={})=>({Authorization:`Bearer ${TOKEN}`,'X-Contract-Version':'1.0',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:`http://127.0.0.1:${port}/host-adapter/v1`,close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'read'}],services});

test('/feedback/tickets/{id}：无 provider 503；provider get 归一化；不存在 404', async()=>{
  const nop=await start(make({}));
  try{const r=await fetch(nop.base+'/feedback/tickets/FB-1',{headers:auth()}); assert.equal(r.status,503);}finally{await nop.close();}
  const s=await start(make({feedbackProvider:{get:async(id)=>{ if(id==='missing'){const e=new Error('x');e.code='NOT_FOUND';throw e;} return {id,title:'崩溃',type:'Bug',status:'处理中',description:'d'}; }}}));
  try{
    const ok=await fetch(s.base+'/feedback/tickets/FB-1',{headers:auth()});
    assert.equal(ok.status,200); const d=(await ok.json()).data;
    assert.equal(d.id,'FB-1'); assert.equal(d.title,'崩溃'); assert.equal(d.description,'d');
    const nf=await fetch(s.base+'/feedback/tickets/missing',{headers:auth()}); assert.equal(nf.status,404);
  }finally{await s.close();}
});

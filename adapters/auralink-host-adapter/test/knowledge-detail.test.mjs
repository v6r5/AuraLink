import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='read-token-0123456789';
const auth=(e={})=>({Authorization:`Bearer ${TOKEN}`,'X-Contract-Version':'1.0',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:`http://127.0.0.1:${port}/host-adapter/v1`,close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'read'}],services});
test('/knowledge-bases/{id}：无 provider 503；provider get 归一化；NOT_FOUND 404', async()=>{
  const nop=await start(make({}));
  try{const r=await fetch(nop.base+'/knowledge-bases/kb1',{headers:auth()}); assert.equal(r.status,503);}finally{await nop.close();}
  const s=await start(make({knowledgeProvider:{get:async(id)=>{ if(id==='missing'){const e=new Error('x');e.code='NOT_FOUND';throw e;} return {id,name:'手册',documents:3,chunks:9,description:'d'}; }}}));
  try{const ok=await fetch(s.base+'/knowledge-bases/kb1',{headers:auth()}); assert.equal(ok.status,200); const d=(await ok.json()).data; assert.equal(d.id,'kb1'); assert.equal(d.documents,3);
    const nf=await fetch(s.base+'/knowledge-bases/missing',{headers:auth()}); assert.equal(nf.status,404);}finally{await s.close();}
});

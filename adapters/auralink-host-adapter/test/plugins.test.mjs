import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='read-token-0123456789';
const auth=(e={})=>({Authorization:`Bearer ${TOKEN}`,'X-Contract-Version':'1.0',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:`http://127.0.0.1:${port}/host-adapter/v1`,close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'read'}],services});
test('未注入 pluginsProvider：/plugins 503', async()=>{
  const s=await start(make({}));
  try{const r=await fetch(s.base+'/plugins',{headers:auth()}); assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');}finally{await s.close();}
});
test('注入后 /plugins 归一化，能力 ready', async()=>{
  const s=await start(make({pluginsProvider:{get:async()=>({items:[{id:'p1',name:'记忆',version:'1.2.0',status:'enabled',enabled:true},{version:'x'}]})}}));
  try{const r=await fetch(s.base+'/plugins',{headers:auth()}); assert.equal(r.status,200); const d=(await r.json()).data; assert.equal(d.items.length,1); assert.equal(d.items[0].id,'p1'); assert.equal(d.items[0].enabled,true);}finally{await s.close();}
});

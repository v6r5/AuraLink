import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='read-token-0123456789';
const auth=(e={})=>({Authorization:`Bearer ${TOKEN}`,'X-Contract-Version':'1.1',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:`http://127.0.0.1:${port}/host-adapter/v1`,close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'read'}],services});
test('未注入 backupProvider：/maintenance/backups 503', async()=>{
  const s=await start(make({}));
  try{const r=await fetch(s.base+'/maintenance/backups',{headers:auth()}); assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');}finally{await s.close();}
});
test('注入后 /maintenance/backups 归一化，能力 ready', async()=>{
  const s=await start(make({backupProvider:{get:async()=>({items:[{id:'b1',createdAt:'2026-12-22T00:00:00Z',size:1024,status:'ok'},{size:1}]})}}));
  try{const r=await fetch(s.base+'/maintenance/backups',{headers:auth()}); assert.equal(r.status,200); const d=(await r.json()).data; assert.equal(d.items.length,1); assert.equal(d.items[0].id,'b1'); assert.equal(d.items[0].size,1024);}finally{await s.close();}
});

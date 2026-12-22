import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='write-token-0123456789';
const auth=(e={})=>({Authorization:'Bearer '+TOKEN,'X-Contract-Version':'1.2',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:'http://127.0.0.1:'+port+'/host-adapter/v1',close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'write'}],services});
test('未注入 notificationSettingsProvider：/notification-settings 503 NO_PROVIDER', async()=>{
  const s=await start(make({}));
  try{const r=await fetch(s.base+'/notification-settings',{headers:auth()}); assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');}finally{await s.close();}
});
test('GET 归一化 categories/dnd/sound', async()=>{
  const s=await start(make({notificationSettingsProvider:{get:async()=>({categories:[{key:'system',label:'系统',enabled:true},{enabled:false}],dnd:{enabled:true,startMinute:1320,endMinute:420},sound:true,version:3}),put:async()=>({})}}));
  try{const r=await fetch(s.base+'/notification-settings',{headers:auth()}); assert.equal(r.status,200); const d=(await r.json()).data; assert.equal(d.categories.length,1); assert.equal(d.categories[0].key,'system'); assert.equal(d.dnd.startMinute,1320); assert.equal(d.sound,true); assert.equal(d.version,3);}finally{await s.close();}
});
test('PUT 缺 Idempotency-Key → 400 IDEMPOTENCY_KEY_REQUIRED', async()=>{
  const s=await start(make({notificationSettingsProvider:{get:async()=>({}),put:async()=>({version:1})}}));
  try{const r=await fetch(s.base+'/notification-settings',{method:'PUT',headers:auth({'content-type':'application/json'}),body:JSON.stringify({expectedVersion:0})}); assert.equal(r.status,400); assert.equal((await r.json()).error.details.reason,'IDEMPOTENCY_KEY_REQUIRED');}finally{await s.close();}
});
test('PUT 成功 + 幂等重放', async()=>{
  let puts=0;
  const s=await start(make({notificationSettingsProvider:{get:async()=>({}),put:async()=>{puts++;return {categories:[{key:'system',enabled:false}],version:1};}}}));
  const body=JSON.stringify({categories:[{key:'system',enabled:false}],expectedVersion:0});
  const h=auth({'content-type':'application/json','idempotency-key':'k-1'});
  try{const r1=await fetch(s.base+'/notification-settings',{method:'PUT',headers:h,body}); assert.equal(r1.status,200); assert.equal(puts,1);
    const r2=await fetch(s.base+'/notification-settings',{method:'PUT',headers:h,body}); assert.equal(r2.status,200); assert.equal(r2.headers.get('idempotency-replayed'),'true'); assert.equal(puts,1);}finally{await s.close();}
});
test('PUT 版本冲突 → 409 VERSION_CONFLICT', async()=>{
  const s=await start(make({notificationSettingsProvider:{get:async()=>({}),put:async()=>{const e=new Error('stale');e.code='VERSION_CONFLICT';throw e;}}}));
  const body=JSON.stringify({sound:false,expectedVersion:5});
  try{const r=await fetch(s.base+'/notification-settings',{method:'PUT',headers:auth({'content-type':'application/json','idempotency-key':'k-2'}),body}); assert.equal(r.status,409); assert.equal((await r.json()).error.details.reason,'VERSION_CONFLICT');}finally{await s.close();}
});
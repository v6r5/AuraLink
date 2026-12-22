import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='read-token-0123456789';
const auth=(e={})=>({Authorization:'Bearer '+TOKEN,'X-Contract-Version':'1.1',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:'http://127.0.0.1:'+port+'/host-adapter/v1',close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'read'}],services});
test('未注入 libraryProvider：/library/items 503', async()=>{
  const s=await start(make({}));
  try{const r=await fetch(s.base+'/library/items',{headers:auth()}); assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');}finally{await s.close();}
});
test('注入后 /library/items 归一化（id/itemId/name、title/name、type/kind、size）', async()=>{
  const s=await start(make({libraryProvider:{get:async()=>({items:[{id:'d1',title:'手册',type:'doc',size:2048},{name:'笔记'},{kind:'img',itemId:'i2'},{size:9}]})}}));
  try{const r=await fetch(s.base+'/library/items',{headers:auth()}); assert.equal(r.status,200); const d=(await r.json()).data; assert.equal(d.items.length,3); assert.deepEqual(d.items[0],{id:'d1',title:'手册',type:'doc',size:2048}); assert.equal(d.items[1].id,'笔记'); assert.equal(d.items[1].title,'笔记'); assert.equal(d.items[2].id,'i2'); assert.equal(d.items[2].type,'img');}finally{await s.close();}
});
test('条目不合法（全部无 id）：/library/items 502', async()=>{
  const s=await start(make({libraryProvider:{get:async()=>({items:[{size:9}]})}}));
  try{const r=await fetch(s.base+'/library/items',{headers:auth()}); assert.equal(r.status,502);}finally{await s.close();}
});
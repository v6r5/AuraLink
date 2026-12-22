import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='read-token-0123456789';
const auth=(e={})=>({Authorization:`Bearer ${TOKEN}`,'X-Contract-Version':'1.0',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:`http://127.0.0.1:${port}/host-adapter/v1`,close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'read'}],services});

test('未注入 feedbackProvider：/feedback/tickets 503 NO_PROVIDER，能力 unavailable', async()=>{
  const s=await start(make({}));
  try{const r=await fetch(s.base+'/feedback/tickets',{headers:auth()});
    assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');
    const meta=await(await fetch(s.base+'/meta',{headers:auth()})).json();
    assert.equal(meta.data.capabilities.feedback.status,'unavailable');
  }finally{await s.close();}
});

test('注入后：/feedback/tickets 归一化（丢弃无 id），能力 ready', async()=>{
  const s=await start(make({feedbackProvider:{get:async()=>({items:[
    {id:'FB-1',title:'崩溃',type:'Bug',status:'处理中',severity:'高'},{title:'no-id'}
  ]})}}));
  try{const r=await fetch(s.base+'/feedback/tickets',{headers:auth()});
    assert.equal(r.status,200);
    const d=(await r.json()).data;
    assert.equal(d.items.length,1);
    assert.deepEqual(d.items[0],{id:'FB-1',title:'崩溃',type:'Bug',status:'处理中',severity:'高'});
    const meta=await(await fetch(s.base+'/meta',{headers:auth()})).json();
    assert.equal(meta.data.capabilities.feedback.status,'ready');
  }finally{await s.close();}
});

test('注入后：provider 空对象判非法 502', async()=>{
  const s=await start(make({feedbackProvider:{get:async()=>({})}}));
  try{const r=await fetch(s.base+'/feedback/tickets',{headers:auth()}); assert.equal(r.status,502);}finally{await s.close();}
});

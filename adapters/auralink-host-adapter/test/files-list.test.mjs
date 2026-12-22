import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='read-token-0123456789';
const auth=(e={})=>({Authorization:`Bearer ${TOKEN}`,'X-Contract-Version':'1.0',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:`http://127.0.0.1:${port}/host-adapter/v1`,close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'write'}],services});

test('/files/list 无 filesProvider → 503 NO_PROVIDER', async()=>{
  const s=await start(make({}));
  try{const r=await fetch(s.base+'/files/list?root=/sdcard/dsh&path=',{headers:auth()});
    assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');
  }finally{await s.close();}
});

test('/files/list 缺 root → 400；root 不在允许根 → 403', async()=>{
  const s=await start(make({filesProvider:{list:async()=>({entries:[]}),roots:()=>['/sdcard/dsh']}}));
  try{
    const noRoot=await fetch(s.base+'/files/list?path=',{headers:auth()});
    assert.equal(noRoot.status,400);
    const bad=await fetch(s.base+'/files/list?root=/etc&path=',{headers:auth()});
    assert.equal(bad.status,403);
  }finally{await s.close();}
});

test('/files/list 注入 + 合法 root → 归一化 entries', async()=>{
  const s=await start(make({filesProvider:{roots:()=>['/sdcard/dsh'],list:async({root,path})=>({entries:[
    {name:'a.txt',path:root+'/a.txt',type:'file',size:12},{path:'/x'}
  ],nextCursor:'c2'})}}));
  try{const r=await fetch(s.base+'/files/list?root=/sdcard/dsh&path=',{headers:auth()});
    assert.equal(r.status,200);
    const d=(await r.json()).data;
    assert.equal(d.entries.length,2);
    assert.deepEqual(d.entries[0],{name:'a.txt',path:'/sdcard/dsh/a.txt',type:'file',size:12});
    assert.equal(d.nextCursor,'c2');
  }finally{await s.close();}
});

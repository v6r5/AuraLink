import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='read-token-0123456789';
const auth=(e={})=>({Authorization:`Bearer ${TOKEN}`,'X-Contract-Version':'1.0',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:`http://127.0.0.1:${port}/host-adapter/v1`,close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'write'}],services});

test('/files/content 无 filesProvider → 503 NO_PROVIDER', async()=>{
  const s=await start(make({}));
  try{const r=await fetch(s.base+'/files/content?root=/sdcard/dsh&path=a.txt',{headers:auth()});
    assert.equal(r.status,503);
    assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');
  }finally{await s.close();}
});

test('/files/content 缺 root → 400 INVALID_PATH；root 不在允许根 → 403 INVALID_PATH', async()=>{
  const s=await start(make({filesProvider:{roots:()=>['/sdcard/dsh'],list:async()=>({entries:[]}),read:async()=>({content:'x'})}}));
  try{
    const noRoot=await fetch(s.base+'/files/content?path=a.txt',{headers:auth()});
    assert.equal(noRoot.status,400);
    assert.equal((await noRoot.json()).error.details.reason,'INVALID_PATH');
    const bad=await fetch(s.base+'/files/content?root=/etc&path=a.txt',{headers:auth()});
    assert.equal(bad.status,403);
    assert.equal((await bad.json()).error.details.reason,'INVALID_PATH');
  }finally{await s.close();}
});

test('/files/content 有 filesProvider 但无 read 函数 → 503 NO_PROVIDER', async()=>{
  const s=await start(make({filesProvider:{roots:()=>['/sdcard/dsh'],list:async()=>({entries:[]})}}));
  try{const r=await fetch(s.base+'/files/content?root=/sdcard/dsh&path=a.txt',{headers:auth()});
    assert.equal(r.status,503);
    assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');
  }finally{await s.close();}
});

test('/files/content read 抛 NOT_FOUND → 404', async()=>{
  const s=await start(make({filesProvider:{roots:()=>['/sdcard/dsh'],list:async()=>({entries:[]}),read:async()=>{const e=new Error('no');e.code='NOT_FOUND';throw e;}}}));
  try{const r=await fetch(s.base+'/files/content?root=/sdcard/dsh&path=none.txt',{headers:auth()});
    assert.equal(r.status,404);
  }finally{await s.close();}
});

test('/files/content read 抛其它异常 → 502', async()=>{
  const s=await start(make({filesProvider:{roots:()=>['/sdcard/dsh'],list:async()=>({entries:[]}),read:async()=>{const e=new Error('boom');e.code='IO_ERROR';throw e;}}}));
  try{const r=await fetch(s.base+'/files/content?root=/sdcard/dsh&path=a.txt',{headers:auth()});
    assert.equal(r.status,502);
    assert.equal((await r.json()).error.details.reason,'IO_ERROR');
  }finally{await s.close();}
});

test('/files/content 成功 → 200 content/truncated/encoding', async()=>{
  let seen;
  const s=await start(make({filesProvider:{roots:()=>['/sdcard/dsh'],list:async()=>({entries:[]}),read:async({root,path})=>{seen={root,path};return{content:'hello',truncated:true,encoding:'utf-8'};}}}));
  try{const r=await fetch(s.base+'/files/content?root=/sdcard/dsh&path=a.txt',{headers:auth()});
    assert.equal(r.status,200);
    assert.deepEqual(seen,{root:'/sdcard/dsh',path:'a.txt'});
    const d=(await r.json()).data;
    assert.deepEqual(d,{content:'hello',truncated:true,encoding:'utf-8'});
  }finally{await s.close();}
});

test('/files/content content 非字符串 → 502', async()=>{
  const s=await start(make({filesProvider:{roots:()=>['/sdcard/dsh'],list:async()=>({entries:[]}),read:async()=>({content:123})}}));
  try{const r=await fetch(s.base+'/files/content?root=/sdcard/dsh&path=a.txt',{headers:auth()});
    assert.equal(r.status,502);
  }finally{await s.close();}
});

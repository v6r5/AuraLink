import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='read-token-0123456789';
const auth=(e={})=>({Authorization:`Bearer ${TOKEN}`,'X-Contract-Version':'1.0',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:`http://127.0.0.1:${port}/host-adapter/v1`,close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'read'}],services});

test('无 filesProvider：/meta.files.roots 为空数组（不伪造）', async()=>{
  const s=await start(make({}));
  try{const meta=await(await fetch(s.base+'/meta',{headers:auth()})).json();
    assert.deepEqual(meta.data.files.roots,[]);
  }finally{await s.close();}
});

test('filesProvider.roots() 声明允许根：/meta.files.roots 透出', async()=>{
  const s=await start(make({filesProvider:{list:async()=>({entries:[]}),roots:()=>['/sdcard/dsh','/root']}}));
  try{const meta=await(await fetch(s.base+'/meta',{headers:auth()})).json();
    assert.deepEqual(meta.data.files.roots,['/sdcard/dsh','/root']);
  }finally{await s.close();}
});

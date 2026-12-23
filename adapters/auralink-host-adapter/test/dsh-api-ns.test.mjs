import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='write-token-0123456789';
const auth=(e={})=>({Authorization:'Bearer '+TOKEN,'X-Contract-Version':'1.2',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:'http://127.0.0.1:'+port+'/host-adapter/v1',close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'write'}],services});
test('no provider -> 503 NO_PROVIDER', async()=>{
  const s=await start(make({}));
  try{const r=await fetch(s.base+'/dsh-api/namespaces',{headers:auth()}); assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');}finally{await s.close();}
});
test('provider without namespaces() -> 503 NO_PROVIDER', async()=>{
  const s=await start(make({dshApiProvider:{call:async()=>({})}}));
  try{const r=await fetch(s.base+'/dsh-api/namespaces',{headers:auth()}); assert.equal(r.status,503);}finally{await s.close();}
});
test('namespaces passthrough -> 200', async()=>{
  const s=await start(make({dshApiProvider:{call:async()=>({}),namespaces:async()=>[{namespace:'sessions',methods:['list','get']}]}}));
  try{const r=await fetch(s.base+'/dsh-api/namespaces',{headers:auth()}); assert.equal(r.status,200); const d=(await r.json()).data; assert.equal(d.namespaces.length,1); assert.equal(d.namespaces[0].namespace,'sessions'); assert.deepEqual(d.namespaces[0].methods,['list','get']);}finally{await s.close();}
});
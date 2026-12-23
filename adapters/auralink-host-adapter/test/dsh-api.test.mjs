import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { createAdapterHandler } from '../lib/handler.js';
const TOKEN='write-token-0123456789';
const auth=(e={})=>({Authorization:'Bearer '+TOKEN,'X-Contract-Version':'1.2',...e});
async function start(h){const s=http.createServer(h);await new Promise(r=>s.listen(0,'127.0.0.1',r));const{port}=s.address();return{base:'http://127.0.0.1:'+port+'/host-adapter/v1',close:()=>new Promise(r=>s.close(r))};}
const make=(services={})=>createAdapterHandler({hostId:'h',hostName:'H',dshVersion:'x',adapterVersion:'1.0.0',tokens:[{token:TOKEN,scope:'write'}],services});
test('no dshApiProvider -> 503 NO_PROVIDER', async()=>{
  const s=await start(make({}));
  try{const r=await fetch(s.base+'/dsh-api/call',{method:'POST',headers:auth({'content-type':'application/json'}),body:JSON.stringify({namespace:'sessions',method:'list',args:{}})}); assert.equal(r.status,503); assert.equal((await r.json()).error.details.reason,'NO_PROVIDER');}finally{await s.close();}
});
test('missing namespace/method -> 400 INVALID_BODY', async()=>{
  const s=await start(make({dshApiProvider:{call:async()=>({ok:true})}}));
  try{const r=await fetch(s.base+'/dsh-api/call',{method:'POST',headers:auth({'content-type':'application/json'}),body:JSON.stringify({namespace:'',method:''})}); assert.equal(r.status,400); assert.equal((await r.json()).error.details.reason,'INVALID_BODY');}finally{await s.close();}
});
test('provider ok -> 200 result passthrough', async()=>{
  const s=await start(make({dshApiProvider:{call:async(ns,m,args)=>{assert.equal(ns,'sessions');assert.equal(m,'list');assert.deepEqual(args,{limit:1});return {items:[{id:'s1'}]};}}}));
  try{const r=await fetch(s.base+'/dsh-api/call',{method:'POST',headers:auth({'content-type':'application/json'}),body:JSON.stringify({namespace:'sessions',method:'list',args:{limit:1}})}); assert.equal(r.status,200); const d=(await r.json()).data; assert.deepEqual(d.result,{items:[{id:'s1'}]});}finally{await s.close();}
});
test('session/not-found -> 404', async()=>{
  const s=await start(make({dshApiProvider:{call:async()=>{const e=new Error('nf');e.code='session/not-found';throw e;}}}));
  try{const r=await fetch(s.base+'/dsh-api/call',{method:'POST',headers:auth({'content-type':'application/json'}),body:JSON.stringify({namespace:'sessions',method:'get'})}); assert.equal(r.status,404);}finally{await s.close();}
});
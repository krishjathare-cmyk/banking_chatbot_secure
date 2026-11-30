import test from 'node:test';
import assert from 'node:assert/strict';
import { createBankGateway } from '../src/worker.js';
const origin='https://bank.test', token='a'.repeat(43);
const gateway=createBankGateway('https://api.bank.test');
const env={ASSETS:{fetch:async()=>new Response('asset')}};
const request=(path,method='GET',headers={},body)=>new Request(origin+path,{method,headers,body:body===undefined?undefined:JSON.stringify(body)});
const writeHeaders={'Origin':origin,'Content-Type':'application/json'};
function mock(t,handler) { const original=globalThis.fetch; globalThis.fetch=handler; t.after(()=>{globalThis.fetch=original;}); }

test('static assets do not invoke the bank API',async t=>{
  mock(t,()=>{throw new Error('Unexpected API call');});
  assert.equal(await (await gateway.fetch(request('/cards'),env)).text(),'asset');
});
test('successful login hides the bearer token and creates a secure host-only cookie',async t=>{
  mock(t,async(url,init)=>{
    assert.equal(String(url),'https://api.bank.test/api/auth/login');
    assert.equal(init.headers.has('Cookie'),false); assert.equal(init.headers.has('Authorization'),false);
    return Response.json({accessToken:token,expiresAt:new Date(Date.now()+600000).toISOString(),user:{id:1,username:'demo'}},{headers:{'Content-Length':'99999','Connection':'keep-alive'}});
  });
  const response=await gateway.fetch(request('/api/auth/login','POST',writeHeaders,{username:'demo',password:'fake-only'}),env);
  assert.equal(response.status,200);
  assert.equal(response.headers.get('Content-Length'),null);
  assert.equal(response.headers.get('Connection'),null);
  const cookie=response.headers.get('Set-Cookie');
  for(const part of ['__Host-sb_session='+token,'HttpOnly','Secure','SameSite=Lax','Path=/']) assert.ok(cookie.includes(part));
  assert.equal(cookie.includes('Domain='),false);
  const body=await response.json(); assert.equal(body.accessToken,undefined); assert.equal(body.user.username,'demo');
});
test('the session cookie becomes an upstream bearer without forwarding arbitrary cookies or credentials',async t=>{
  mock(t,async(url,init)=>{
    assert.equal(new URL(url).hostname,'api.bank.test');
    assert.equal(init.headers.get('Authorization'),'Bearer '+token);
    assert.equal(init.headers.has('Cookie'),false); assert.equal(init.headers.has('Origin'),false);
    assert.equal(init.headers.get('Idempotency-Key'),'request-1234567890');
    return Response.json({status:'ACTIVE'});
  });
  const response=await gateway.fetch(request('/api/cards/card-id/status','PATCH',{...writeHeaders,Cookie:'other=secret; __Host-sb_session='+token,Authorization:'Basic should-not-pass','Idempotency-Key':'request-1234567890'},{status:'FROZEN',confirmed:true}),env);
  assert.equal(response.status,200);
});
test('cross-origin and missing-origin writes fail before contacting the bank',async t=>{
  mock(t,()=>{throw new Error('Must not reach bank');});
  for(const headers of [{'Content-Type':'application/json'},{'Origin':'https://evil.test','Content-Type':'application/json'}]) {
    assert.equal((await gateway.fetch(request('/api/auth/login','POST',headers,{}),env)).status,403);
  }
});
test('form submissions and oversized requests are rejected',async t=>{
  mock(t,()=>{throw new Error('Must not reach bank');});
  assert.equal((await gateway.fetch(request('/api/auth/login','POST',{'Origin':origin,'Content-Type':'text/plain'},{}),env)).status,415);
  assert.equal((await gateway.fetch(request('/api/auth/login','POST',{...writeHeaders,'Content-Length':'20000'},{}),env)).status,413);
});
test('logout and password change clear the browser session cookie',async t=>{
  mock(t,async()=>Response.json({message:'Done'}));
  for(const path of ['/api/auth/logout','/api/auth/password']) {
    const response=await gateway.fetch(request(path,'POST',writeHeaders,{}),env);
    assert.ok(response.headers.get('Set-Cookie').includes('Max-Age=0'));
  }
});
test('invalid sessions clear the cookie and responses cannot set backend cookies or wildcard CORS',async t=>{
  mock(t,async()=>Response.json({message:'Expired'},{status:401,headers:{'Set-Cookie':'untrusted=value','Access-Control-Allow-Origin':'*'}}));
  const response=await gateway.fetch(request('/api/cards','GET',{Cookie:'__Host-sb_session='+token}),env);
  assert.equal(response.status,401); assert.ok(response.headers.get('Set-Cookie').includes('Max-Age=0'));
  assert.equal(response.headers.get('Access-Control-Allow-Origin'),null);
});
test('upstream redirects are not followed with customer credentials',async t=>{
  mock(t,async(_url,init)=>{assert.equal(init.redirect,'manual');return new Response(null,{status:302,headers:{Location:'https://evil.test'}});});
  assert.equal((await gateway.fetch(request('/api/cards'),env)).status,502);
});
test('invalid login responses do not establish a session',async t=>{
  mock(t,async()=>Response.json({accessToken:'invalid',expiresAt:new Date().toISOString()}));
  const response=await gateway.fetch(request('/api/auth/login','POST',writeHeaders,{}),env);
  assert.equal(response.status,502); assert.equal(response.headers.get('Set-Cookie'),null);
});
test('network failures return a generic service error without internal details',async t=>{
  mock(t,async()=>{throw new Error('private-database-and-secret');});
  const response=await gateway.fetch(request('/api/cards'),env);
  assert.equal(response.status,503); assert.equal((await response.text()).includes('secret'),false);
});


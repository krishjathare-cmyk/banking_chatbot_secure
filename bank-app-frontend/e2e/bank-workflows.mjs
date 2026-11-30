import { chromium } from 'playwright';
import fs from 'node:fs/promises';
import assert from 'node:assert/strict';

const UI=process.env.BANK_UI_ORIGIN || 'http://localhost:8081';
const API=process.env.BANK_API_ORIGIN || 'http://backend:8080';
for (const value of [UI,API]) { if (!['localhost','127.0.0.1','api','backend'].includes(new URL(value).hostname)) throw new Error('Use an isolated local banking stack.'); }
const accounts=JSON.parse(await fs.readFile('/artifacts/local-demo-accounts.json','utf8')).customers;
let user=accounts[0];
const peer=accounts[1];
const report={checks:[],pageErrors:[],serverErrors:[]};
const browser=await chromium.launch({headless:true,args:['--no-sandbox']});
const context=await browser.newContext({viewport:{width:1440,height:1040}});
const page=await context.newPage();
page.on('pageerror',error=>report.pageErrors.push(error.message));
page.on('response',response=>{if(response.status()>=500) report.serverErrors.push(response.status()+' '+new URL(response.url()).pathname);});
await page.route('**/*',route=>{
  const host=new URL(route.request().url()).hostname;
  return host===new URL(UI).hostname?route.continue():route.abort();
});
async function check(name,callback) { await callback(); report.checks.push(name); console.log('PASS '+name); }
async function uiApi(path,method='GET',body) {
  const response=await page.request.fetch(UI+'/api'+path,{method,headers:method==='GET'?{}:{Origin:UI,'Content-Type':'application/json','Idempotency-Key':crypto.randomUUID()},data:body});
  if(!response.ok()) throw new Error('Gateway API '+path+' returned '+response.status());
  return response.json();
}
async function navigate(path) {
  await page.goto(UI+path);
  await page.locator('.page-heading').waitFor({state:'visible'});
  await page.locator('.loading-line').waitFor({state:'hidden',timeout:45000});
}
async function confirmAction() {
  const dialog=page.getByRole('dialog');
  await dialog.waitFor({state:'visible'});
  await dialog.getByRole('button',{name:'Confirm request'}).click();
  await dialog.waitFor({state:'hidden',timeout:45000});
}
async function login(account=user,expected='/dashboard') {
  await page.getByLabel('Username',{exact:true}).fill(account.username);
  await page.getByLabel('Password',{exact:true}).fill(account.password);
  const responsePromise=page.waitForResponse(response=>response.url().endsWith('/api/auth/login') && response.request().method()==='POST');
  await page.getByRole('button',{name:/Sign in securely/}).click();
  const response=await responsePromise;
  const data=await response.json();
  assert.equal(response.status(),200);
  assert.equal(data.accessToken,undefined);
  await page.waitForURL(UI+expected);
  await page.locator('.page-heading').waitFor({state:'visible'});
  await page.locator('.loading-line').waitFor({state:'hidden'});
}
const cash=async()=>Number((await uiApi('/accounts/me')).balance);
try {
  await check('bank login loads its layout under the deployed security policy without external assets',async()=>{
    const response=await page.goto(UI+'/login');
    assert.match(response.headers()['content-security-policy'] || '', /script-src 'self'/);
    await page.getByLabel('Username',{exact:true}).waitFor();
    assert.equal(await page.locator('.auth-layout').evaluate(element=>getComputedStyle(element).display),'grid');
    assert.ok(await page.getByRole('button',{name:/Sign in securely/}).evaluate(element=>parseFloat(getComputedStyle(element).minHeight)>=44));
    await page.screenshot({path:'/artifacts/login-desktop.png',fullPage:true});
  });
  await check('hosted login uses an HttpOnly cookie and exposes no bearer token',async()=>{
    await login();
    const cookie=(await context.cookies(UI)).find(cookie=>cookie.name==='__Host-sb_session');
    assert.ok(cookie?.httpOnly); assert.ok(cookie.secure); assert.equal(cookie.sameSite,'Lax');
    const storage=await page.evaluate(()=>({local:JSON.stringify(localStorage),session:JSON.stringify(sessionStorage)}));
    assert.equal(storage.local,'{}'); assert.equal(storage.session,'{}');
    await page.screenshot({path:'/artifacts/dashboard-desktop.png',fullPage:true});
  });
  await check('refresh preserves the authenticated session',async()=>{
    await page.reload(); await page.locator('.page-heading').waitFor();
    await page.locator('.loading-line').waitFor({state:'hidden'});
    assert.equal((await uiApi('/auth/me')).username,user.username);
  });
  await check('customer cannot read another customer account',async()=>{
    assert.equal((await page.request.get(UI+'/api/accounts/'+peer.accountId)).status(),403);
  });
  await check('cross-origin cookie-authenticated mutations are rejected',async()=>{
    const response=await page.request.post(UI+'/api/cards',{headers:{Origin:'https://evil.test','Content-Type':'application/json'},data:{type:'DEBIT',confirmed:true}});
    assert.equal(response.status(),403);
  });
  await check('banking workflow checks use a fresh isolated customer',async()=>{
    await page.getByRole('button',{name:'Sign out',exact:true}).click();
    await page.waitForURL(UI+'/login');
    user={username:'taylor.reed.'+crypto.randomUUID().slice(0,8),password:'Local!Browser'+crypto.randomUUID()};
    const registration=await fetch(API+'/api/auth/register',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({...user,email:user.username+'@example.test'})});
    assert.equal(registration.status,201);
    await login();
    await uiApi('/demo/portfolio','POST',{confirmed:true});
  });
  await check('debit card freeze, unfreeze and a purchase work through confirmation',async()=>{
    await navigate('/cards');
    await page.getByRole('button',{name:/Select debit card ending/}).click();
    await page.getByLabel('Amount · USD',{exact:true}).fill('12.50');
    await page.getByRole('button',{name:/Freeze card/}).click(); await confirmAction();
    assert.ok(await page.getByRole('button',{name:/Review simulated purchase/}).isDisabled());
    await page.getByRole('button',{name:/Unfreeze card/}).click(); await confirmAction();
    const before=await cash();
    await page.getByRole('button',{name:/Review simulated purchase/}).click(); await confirmAction();
    assert.equal(Math.round((before-await cash())*100),1250);
    await page.screenshot({path:'/artifacts/cards-desktop.png',fullPage:true});
  });
  await check('credit card repayment reduces cash and card debt',async()=>{
    await page.getByRole('button',{name:/Select credit card ending/}).click();
    const outstandingBefore=Number((await uiApi('/cards')).find(card=>card.type==='CREDIT').outstanding);
    const before=await cash();
    await page.getByLabel('Amount from cash account · USD').fill('25');
    await page.getByRole('button',{name:/Review payment/}).click(); await confirmAction();
    assert.equal(Math.round((before-await cash())*100),2500);
    const card=(await uiApi('/cards')).find(card=>card.type==='CREDIT');
    assert.equal(Number(card.outstanding),outstandingBefore-25);
  });
  await check('loan estimate, application, simulated decision, repayment and schedule work',async()=>{
    await navigate('/loans');
    await page.getByLabel('What is your plan?').fill('Browser verification plan');
    await page.getByRole('button',{name:'Calculate estimate'}).click();
    await page.locator('.quote-value').waitFor();
    await page.getByRole('button',{name:/Review application/}).click(); await confirmAction();
    const record=page.locator('.record-card').filter({hasText:'Browser verification plan'});
    const before=await cash();
    await record.getByRole('button',{name:/Run simulated review/}).click(); await confirmAction();
    assert.equal(Math.round((await cash()-before)*100),250000);
    await record.getByRole('button',{name:/Pay next instalment/}).click(); await confirmAction();
    const loan=(await uiApi('/loans')).find(loan=>loan.purpose==='Browser verification plan');
    assert.equal(loan.paymentsMade,1);
    await record.getByRole('button',{name:'View repayment schedule'}).click();
    await page.getByRole('heading',{name:'Repayment schedule',exact:true}).waitFor();
    assert.equal(await page.locator('.table-scroll tbody tr').count(),12);
    await page.screenshot({path:'/artifacts/loans-desktop.png',fullPage:true});
  });
  await check('savings opening and early closure preserve principal',async()=>{
    await navigate('/savings');
    const before=await cash();
    await page.getByLabel('Amount to set aside · USD').fill('800');
    await page.getByRole('button',{name:/Review savings deposit/}).click(); await confirmAction();
    assert.equal(Math.round((before-await cash())*100),80000);
    const record=page.locator('.record-card').filter({hasText:'$800.00'});
    await record.getByRole('button',{name:/Review closure/}).click(); await confirmAction();
    assert.equal(Math.round((await cash()-before)*100),0);
  });
  await check('transfers update balances and appear in the ledger',async()=>{
    await navigate('/transactions');
    const before=await cash();
    await page.getByLabel('Recipient account ID').fill(String(peer.accountId));
    await page.getByLabel('Amount · USD',{exact:true}).fill('35.25');
    await page.getByLabel('Reference',{exact:true}).fill('Browser verified transfer');
    await page.getByRole('button',{name:/Review transfer/}).click(); await confirmAction();
    assert.equal(Math.round((before-await cash())*100),3525);
    await page.getByRole('cell',{name:/Browser verified transfer/}).waitFor();
  });
  await check('support requests can be opened and closed',async()=>{
    await navigate('/support');
    await page.getByLabel('Subject',{exact:true}).fill('Browser verified support request');
    await page.getByLabel('Tell us a little more').fill('A fictional request used to verify this local banking workspace.');
    await page.getByRole('button',{name:/Review support request/}).click(); await confirmAction();
    const record=page.locator('.record-card').filter({hasText:'Browser verified support request'});
    await record.getByRole('button',{name:'Close request',exact:true}).click(); await confirmAction();
    await record.getByText('CLOSED',{exact:true}).waitFor();
  });
  await check('notification read updates and product terms work',async()=>{
    await navigate('/notifications');
    const buttons=page.getByRole('button',{name:'Mark read',exact:true});
    const before=await buttons.count();
    if(before){await buttons.first().click();await confirmAction();assert.equal(await buttons.count(),before-1);}
    await navigate('/products');
    assert.equal(await page.locator('.product-card').count(),6);
    await page.getByText('Read product terms',{exact:true}).first().click();
    await page.screenshot({path:'/artifacts/products-desktop.png',fullPage:true});
  });
  await check('security activity is visible and logout revokes the browser session',async()=>{
    await navigate('/security');
    await page.getByRole('heading',{name:'Account activity trail'}).waitFor();
    await page.getByRole('button',{name:'Sign out',exact:true}).click();
    await page.waitForURL(UI+'/login');
    assert.equal((await page.request.get(UI+'/api/auth/me')).status(),401);
  });
  await check('protected routes return to the requested bank page after login',async()=>{
    await page.goto(UI+'/cards');
    await page.waitForURL(url=>url.pathname==='/login' && url.searchParams.get('returnUrl')==='/cards');
    await login(user,'/cards');
  });
  await check('mobile navigation and layouts fit a 390px viewport',async()=>{
    await page.setViewportSize({width:390,height:844});
    await navigate('/dashboard');
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));
    await page.screenshot({path:'/artifacts/dashboard-mobile.png',fullPage:true});
    await page.getByRole('button',{name:'Open navigation',exact:true}).click();
    await page.getByRole('link',{name:'Cards',exact:true}).click();
    await page.waitForURL(UI+'/cards');
    await page.locator('.loading-line').waitFor({state:'hidden'});
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));
    await page.screenshot({path:'/artifacts/cards-mobile.png',fullPage:true});
    for(const path of ['/loans','/savings','/transactions','/support','/security']) {
      await navigate(path);
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),'Overflow on '+path);
    }
  });
  assert.deepEqual(report.pageErrors,[]);
  assert.deepEqual(report.serverErrors,[]);
  report.success=true;
} catch(error) {
  report.success=false; report.error=error.message;
  await page.screenshot({path:'/artifacts/failure.png',fullPage:true}).catch(()=>{});
  console.error(error.message);
  process.exitCode=1;
} finally {
  await fs.writeFile('/artifacts/browser-report.json',JSON.stringify(report,null,2));
  await browser.close();
}


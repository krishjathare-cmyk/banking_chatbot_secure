import { BANK_API_ORIGIN } from '../.cloudflare/backend.mjs';

const SESSION_COOKIE = '__Host-sb_session';
const SESSION_PATTERN = /^[A-Za-z0-9_-]{43}$/;
const json = (body, status = 200) => new Response(JSON.stringify(body), {status, headers: {'Content-Type':'application/json','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
const clearCookie = () => SESSION_COOKIE + '=; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age=0';

export function createBankGateway(bankOrigin) {
  const bank = new URL(bankOrigin);
  if (!['https:','http:'].includes(bank.protocol) || bank.pathname !== '/' || bank.username || bank.password || bank.search || bank.hash) throw new Error('Configure a bank API origin.');
  return {
    async fetch(request, env) {
      const url = new URL(request.url);
      if (!url.pathname.startsWith('/api/')) return env.ASSETS.fetch(request);
      if (!['GET','POST','PUT','PATCH','DELETE','OPTIONS'].includes(request.method)) return json({message:'Method not supported.'},405);
      const writes = !['GET','OPTIONS'].includes(request.method);
      // The gateway uses ambient cookies, so every write requires an exact same-origin browser request.
      if (writes && request.headers.get('Origin') !== url.origin) return json({message:'Request origin is not allowed.'},403);
      if (writes && !request.headers.get('Content-Type')?.toLowerCase().startsWith('application/json')) return json({message:'Use application/json.'},415);
      if (Number(request.headers.get('Content-Length') || '0') > 16384) return json({message:'Request is too large.'},413);
      const headers = new Headers();
      for (const name of ['Content-Type','Accept','Idempotency-Key','X-Request-ID']) {
        const value = request.headers.get(name); if (value) headers.set(name,value);
      }
      const cookie = (request.headers.get('Cookie') || '').split(';').map(part => part.trim()).find(part => part.startsWith(SESSION_COOKIE+'='))?.slice(SESSION_COOKIE.length+1);
      const login = url.pathname === '/api/auth/login';
      const register = url.pathname === '/api/auth/register';
      if (!login && !register && cookie && SESSION_PATTERN.test(cookie)) headers.set('Authorization','Bearer '+cookie);
      let response;
      try {
        response = await fetch(new URL(url.pathname+url.search,bank), {
          method:request.method, headers, body: ['GET','HEAD'].includes(request.method) ? undefined : request.body,
          redirect:'manual', duplex:'half'
        });
      } catch { return json({message:'The bank is temporarily unavailable. Please retry.'},503); }
      if (response.status >= 300 && response.status < 400) return json({message:'Unexpected response from the bank.'},502);
      const outgoing = new Headers(response.headers);
      for (const header of ['Content-Length','Content-Encoding','Transfer-Encoding','Connection','Keep-Alive','Proxy-Authenticate','Proxy-Authorization','TE','Trailer','Upgrade']) outgoing.delete(header);
      outgoing.delete('Set-Cookie'); outgoing.delete('Access-Control-Allow-Origin'); outgoing.delete('Access-Control-Allow-Credentials');
      outgoing.set('Cache-Control','no-store'); outgoing.set('X-Content-Type-Options','nosniff');
      if (login && response.ok) {
        const data = await response.json().catch(() => null);
        if (!data || !SESSION_PATTERN.test(data.accessToken || '')) return json({message:'Invalid sign-in response.'},502);
        const maxAge = Math.max(0,Math.min(1800,Math.floor((Date.parse(data.expiresAt)-Date.now())/1000)));
        if (!maxAge) return json({message:'The session has already expired.'},502);
        outgoing.set('Set-Cookie',SESSION_COOKIE+'='+data.accessToken+'; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age='+maxAge);
        return new Response(JSON.stringify({user:data.user,expiresAt:data.expiresAt}),{status:200,headers:outgoing});
      }
      if (response.status === 401 || (response.ok && ['/api/auth/logout','/api/auth/password'].includes(url.pathname))) outgoing.set('Set-Cookie',clearCookie());
      return new Response(response.body,{status:response.status,headers:outgoing});
    }
  };
}
export default createBankGateway(BANK_API_ORIGIN);

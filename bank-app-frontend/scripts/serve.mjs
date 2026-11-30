// Local preview of the same gateway used on Cloudflare. No external runtime packages.
import http from 'node:http';
import { readFile, stat } from 'node:fs/promises';
import { resolve, extname, sep } from 'node:path';
import { createBankGateway } from '../src/worker.js';
import { BANK_API_ORIGIN } from '../.cloudflare/backend.mjs';
const root = resolve('dist/bank-app-frontend');
const gateway = createBankGateway(process.env.BANK_API_ORIGIN || BANK_API_ORIGIN);
// Match the deployed asset security headers, including the CSP, during local checks.
const headerRules = [];
for (const line of (await readFile(resolve(root,'_headers'),'utf8')).split(/\r?\n/)) {
  if (!line.trim() || line.trimStart().startsWith('#')) continue;
  if (line.startsWith('/')) headerRules.push({path:line.trim(),headers:[]});
  else {
    const header = line.match(/^\s+([^:]+):\s*(.*)$/);
    if (header && headerRules.length) headerRules.at(-1).headers.push([header[1],header[2]]);
  }
}
const mime = {'.html':'text/html','.js':'text/javascript','.css':'text/css','.svg':'image/svg+xml','.ico':'image/x-icon','.json':'application/json','.txt':'text/plain'};
const env = {ASSETS:{async fetch(request) {
  let path;
  try { path = resolve(root,'.'+decodeURIComponent(new URL(request.url).pathname)); }
  catch { return new Response('Bad path',{status:400}); }
  if (!path.startsWith(root+sep) && path !== root) return new Response('Not found',{status:404});
  let file = path;
  try { if (!(await stat(file)).isFile()) file=resolve(root,'index.html'); }
  catch { if (extname(path)) return new Response('Not found',{status:404}); file=resolve(root,'index.html'); }
  const headers = new Headers({'Content-Type':mime[extname(file)] || 'application/octet-stream','Cache-Control':'no-store'});
  const pathname = new URL(request.url).pathname;
  for (const rule of headerRules) {
    if (rule.path.endsWith('*') ? pathname.startsWith(rule.path.slice(0,-1)) : pathname === rule.path) {
      for (const [name,value] of rule.headers) headers.set(name,value);
    }
  }
  return new Response(await readFile(file),{headers});
}}};
http.createServer(async (incoming,outgoing) => {
  try {
    const url = (process.env.PUBLIC_ORIGIN || 'http://'+incoming.headers.host)+incoming.url;
    const request = new Request(url,{method:incoming.method,headers:incoming.headers,body:['GET','HEAD'].includes(incoming.method) ? undefined : incoming,duplex:'half'});
    const response = await gateway.fetch(request,env);
    outgoing.writeHead(response.status,Object.fromEntries(response.headers));
    outgoing.end(Buffer.from(await response.arrayBuffer()));
  } catch { outgoing.writeHead(500,{'Content-Type':'text/plain'}); outgoing.end('Local preview failed.'); }
}).listen(Number(process.env.PORT || 8081),'0.0.0.0',()=>console.log('Bank preview listening.'));

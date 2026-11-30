const { writeFileSync, mkdirSync } = require('node:fs');
const { join } = require('node:path');

const value = process.env.API_BASE_URL;
if (!value) throw new Error('Set API_BASE_URL to your HTTPS Render backend origin, without /api.');
const backend = new URL(value);
if (backend.protocol !== 'https:' || backend.pathname !== '/' || backend.search || backend.hash || backend.username || backend.password) {
  throw new Error('API_BASE_URL must be an HTTPS origin without a path or credentials.');
}
// Browser traffic stays on the bank website; the Worker forwards /api to Render.
writeFileSync(join(__dirname,'../dist/bank-app-frontend/assets/config.js'),'window.bankAppConfig = {"apiUrl":""};\n');
mkdirSync(join(__dirname,'../.cloudflare'),{recursive:true});
writeFileSync(join(__dirname,'../.cloudflare/backend.mjs'),'export const BANK_API_ORIGIN = '+JSON.stringify(backend.origin)+';\n');
console.log('Configured same-origin bank gateway to: '+backend.origin);

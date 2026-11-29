const { writeFileSync } = require('node:fs');
const { join } = require('node:path');

// Public browser configuration only. Database credentials never belong here.
const value = process.env.API_BASE_URL;
if (!value) {
  throw new Error('Set API_BASE_URL in the Cloudflare build settings to the HTTPS Render backend origin, without /api.');
}
const backend = new URL(value);
if (backend.protocol !== 'https:' || backend.pathname !== '/' || backend.search || backend.hash || backend.username || backend.password) {
  throw new Error('API_BASE_URL must be an HTTPS origin such as https://bank-a-backend.onrender.com, without /api or credentials.');
}
writeFileSync(join(__dirname, '../dist/bank-app-frontend/assets/config.js'),
  `window.bankAppConfig = ${JSON.stringify({ apiUrl: backend.origin })};\n`);
console.log(`Configured frontend API origin: ${backend.origin}`);

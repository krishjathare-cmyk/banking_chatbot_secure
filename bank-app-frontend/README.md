# SecureBank frontend

Angular 22 with a standalone, zoneless application. No Bootstrap, NgRx, external fonts or third-party browser scripts are loaded.

- npm ci installs the locked toolchain. Use Node 22.22.3 or a compatible newer release.
- npm start runs Angular with a development proxy to localhost:8080.
- npm run build:cloudflare builds the site and configures the session gateway from API_BASE_URL.
- npm run test:gateway checks authentication cookies, token redaction, CSRF, forwarding and failure behaviour.
- npm run check:cloudflare validates the deployable Worker and assets without publishing.
- npm run preview starts the local Node preview; BANK_API_ORIGIN may select a local backend.

Hosted sessions use an HttpOnly cookie through src/worker.js. Browser JavaScript does not receive or persist the bank's access token. Development-mode direct API tokens exist only in memory.

See ../docs/API.md, ../SECURITY.md and ../DEPLOYMENT.md.

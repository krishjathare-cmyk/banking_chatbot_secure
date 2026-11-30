# Deploy and upgrade the bank simulation

The frontend runs on Cloudflare Workers with static assets and a small same-origin API gateway. Java remains on Render; PostgreSQL remains on Neon. No AI service is included.

## Existing hosted installation

This release changes authentication and monetary storage. The new frontend and backend must be deployed together. Old Basic-auth clients need to adopt the new login response and Bearer sessions.

1. Snapshot or branch the Neon database before changes.
2. Review and test database/upgrade-money.sql on a copy. It checks legacy balances/transactions and case-insensitive identities, rounds old floating-point amounts to numeric(19,2), and preserves all rows and IDs.
3. With the old backend stopped, apply that script to the intended demo database. Do not execute old balance-reset SQL.
4. Deploy the new backend, retaining existing datasource secrets. The new product tables are added by Hibernate update, and six fictional catalogue entries are inserted only if their codes do not already exist. Existing customers and transfers remain.
5. Deploy the new frontend using the settings below. Refresh old browser tabs; the old password-containing localStorage entry is removed.
6. Verify existing demo sign-in, a card workflow, transfer, loan quote and logout revocation.

The code does not execute this script against Neon automatically. No remote database migration or cloud deployment occurs during local verification.

## Render backend

| Setting | Value |
| --- | --- |
| Runtime | Docker |
| Root directory | Repository root |
| Dockerfile | ./Dockerfile |
| Health check | /api/health |
| SERVER_PORT | 10000 |
| JAVA_TOOL_OPTIONS | -Xmx256m |
| SPRING_DATASOURCE_URL | jdbc:postgresql://<neon-host>:5432/<database>?sslmode=require |
| SPRING_DATASOURCE_USERNAME | Neon role |
| SPRING_DATASOURCE_PASSWORD | Enter directly in Render |
| CORS_ALLOWED_ORIGINS | Exact trusted frontend origin, without a trailing slash |

Optional environment variables: APP_DEMO_ENABLED=false disables explicit sample portfolio, synthetic purchases and loan decisions. APP_SECURITY_SESSION_MINUTES changes the direct API session duration; the hosted cookie is capped at 30 minutes. SPRINGDOC_API_DOCS_ENABLED=false hides the public OpenAPI document.

The gateway strips the browser Origin before its server-to-server request, so hosted browser calls are same-origin. Keep strict CORS for any direct browser access to Render. The backend accepts Bearer headers and does not use browser authentication cookies.

The Docker build runs the backend tests against isolated H2. It never needs a Neon password. Existing BCrypt hashes work; successful logins upgrade older BCrypt costs.

## Cloudflare frontend

Use the existing banking-chatbot-secure Worker project.

| Setting | Value |
| --- | --- |
| Branch | main |
| Root directory | bank-app-frontend |
| Build command | npm run build:cloudflare |
| Deploy command | npx wrangler deploy |
| Build variable NODE_VERSION | 22.22.3 or a compatible newer Node 22 release |
| Build variable API_BASE_URL | https://banking-chatbot-secure.onrender.com |

API_BASE_URL is the PUBLIC backend origin, not a secret and not a database URL. The build generates the gateway's fixed upstream configuration. Browser assets use relative /api paths and never receive the raw login token.

Wrangler uploads the Angular assets and src/worker.js. Only /api/* invokes the Worker first. Static files and SPA routes remain asset-served. Static-only Pages deployment is not interchangeable with this setup because the HttpOnly session gateway is required.

The gateway:
- Restricts writes to same-origin JSON browser requests.
- Forwards the HttpOnly cookie as a Bearer header to the fixed bank API.
- Removes the token from login JSON and clears the cookie on logout, password change or 401.
- Prevents credential forwarding to redirects and suppresses sensitive response caching.

Dynamic API proxy requests count toward the Workers plan's request/CPU limits; static assets have separate free handling. See [Cloudflare billing](https://developers.cloudflare.com/workers/static-assets/billing-and-limitations/). No paid plan or domain is provisioned by this repository.

## Local development and review

Docker Compose runs PostgreSQL, the Java backend and a Node preview of the same gateway in separate containers. The database is not exposed on a host port. Copy .env.example to .env and set LOCAL_DB_PASSWORD, then:

    docker compose up --build -d

Default UI: http://localhost:8081. Direct API: http://localhost:8080. Use localhost for the UI so the secure host-only preview cookie works. For remote/custom hostnames use HTTPS and configure PUBLIC_ORIGIN for the local preview server.

For Angular hot reload, run npm ci and npm start inside bank-app-frontend while the local backend listens on 8080. This development proxy uses a memory-only token, so refreshing requires a new sign-in. It does not weaken the hosted HttpOnly flow.

Backend checks:

    docker build -t bank-a-backend-check .

Frontend checks:

    docker build -t bank-a-frontend-check ./bank-app-frontend

The frontend image build compiles Angular, runs gateway tests and validates Wrangler without publishing.

## Deployment boundaries

Free-tier hosting is for this demo. It does not provide production banking availability, horizontal scaling, backups or distributed rate limiting. OIDC/MFA, real financial integrations and a full versioned schema migration strategy remain separate work. See SECURITY.md for the precise scope.

# Deploy the synthetic banking demo

This setup hosts the Java backend on Render, PostgreSQL on Neon, and the
Angular frontend on Cloudflare Workers Static Assets or Pages. Use synthetic data and test passwords.
It is a learning environment; it is not a production banking system.

## Backend: Render

Use your GitHub fork, branch `main`, repository root, runtime **Docker**, and
the **Free** instance type. Dockerfile path: `./Dockerfile`. Health check:
`/api/health`. Keep the default Docker command. The Docker build compiles the
application and runs its tests against an isolated H2 database; it does not
need Neon credentials during the build.

For an existing Render service, update its Environment settings. `render.yaml`
also provides a Blueprint for creating a new service; creating a second service
is unnecessary when one already exists.

| Environment variable | Value |
| --- | --- |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://<neon-host>:5432/neondb?sslmode=require` |
| `SPRING_DATASOURCE_USERNAME` | The role shown in Neon Connect, such as `neondb_owner` |
| `SPRING_DATASOURCE_PASSWORD` | The database password; enter directly in Render |
| `SERVER_PORT` | `10000` |
| `JAVA_TOOL_OPTIONS` | `-Xmx256m` |
| `CORS_ALLOWED_ORIGINS` | Your exact Cloudflare frontend origin |

Use the actual database name from Neon if it differs from `neondb`. The hostname
may include `-pooler`; preserve the complete hostname. Do not put the username
and password inside the JDBC URL. For JDBC, Neon's optional `channel_binding`
parameter is spelled `channelBinding`; it requires a driver version that
supports that option. The URL above enables TLS with `sslmode=require`.

`PORT` is also supported; an explicit `SERVER_PORT` overrides it. Docker's
`EXPOSE 8080` is metadata and does not override the actual server port.
`CORS_ALLOWED_ORIGINS` accepts comma-separated exact origins without trailing
slashes. Initially it defaults to local development origins. Add the Cloudflare
production origin after Cloudflare assigns it, then redeploy the backend.

The application creates/updates its demo tables using Hibernate on startup.
Flyway is disabled; the old SQL migrations are not automatically executed.
The PostgreSQL role must be allowed to create the demo tables. Do not use
`create` or `create-drop` against the hosted database.

After deployment, open `https://<render-service>.onrender.com/api/health`.
A `200` with `status: UP` confirms the API is running. This is a liveness
endpoint, not a continuous database connectivity probe. Register a test
customer and verify a row in `auth` and `account` to check database access.

## Frontend: Cloudflare Workers Static Assets

The current dashboard's GitHub import flow creates a Workers project. It can
serve this application's compiled frontend directly using the committed
`bank-app-frontend/wrangler.jsonc`; no application server runs on Cloudflare.

| Setting | Value |
| --- | --- |
| Project name | `banking-chatbot-secure` (matches `wrangler.jsonc`) |
| Production branch | `main` |
| Root directory | `bank-app-frontend` |
| Build command | `npm run build:cloudflare` |
| Deploy command | `npx wrangler deploy` |
| Environment variable `NODE_VERSION` | `22` |
| Environment variable `API_BASE_URL` | `https://banking-chatbot-secure.onrender.com` |

Wrangler is installed as a locked development dependency. The configuration
uploads `dist/bank-app-frontend` as static assets and enables Angular SPA
routing, including refreshes of `/login` and `/dashboard`. Requests served as
static assets are free; this setup does not include Worker application code.

Use the resulting `https://<worker>.<subdomain>.workers.dev` origin as Render's
`CORS_ALLOWED_ORIGINS`, then redeploy the backend. Copy the actual Cloudflare
URL rather than guessing the account subdomain.

`npm run check:cloudflare` validates the built asset configuration without
deploying it. Build the frontend first and provide `API_BASE_URL`.

## Alternative frontend: Cloudflare Pages

Connect your GitHub fork to **Pages**, then use:

| Setting | Value |
| --- | --- |
| Production branch | `main` |
| Root directory | `bank-app-frontend` |
| Build command | `npm run build:cloudflare` |
| Build output directory | `dist/bank-app-frontend` |
| Environment variable `NODE_VERSION` | `22` |
| Environment variable `API_BASE_URL` | Your HTTPS Render origin, without `/api` |

Example `API_BASE_URL`: `https://my-bank-backend.onrender.com`.
This address is public browser configuration. Database credentials belong only
in Render. The build fails with a clear error when the API origin is missing,
contains credentials, or includes an API path. The generated
`assets/config.js` supplies the address to the browser before Angular starts.

The production build replaces the development environment correctly. There
is no localhost API address in the production configuration, and services add
`/api` exactly once. Pages supplies the SPA fallback for `/login`, `/dashboard`,
and other Angular routes when there is no top-level `404.html`.

Node 22 is used by the deployment toolchain. This inherited Angular 15
application is out of support; upgrading Angular remains a separate
prerequisite for a maintained production application.

The preparation-time dependency audit found 12 production advisories (4 high
and 8 moderate), with major Angular/NgRx upgrades proposed by npm. The full
dependency tree also includes vulnerable build tooling. No forced major
dependency update was applied to this inherited application. A successful demo
build is not a dependency security clearance.

## Verify the deployment

1. Confirm Render deployed the commit containing these changes.
2. Confirm `/api/health` returns `200` and the four banking tables exist in Neon.
3. Open the Cloudflare site and register two synthetic customers.
4. Log in, read the account balance, and open notifications. Refresh the page.
5. Check the browser Network tab: requests must go to your Render hostname.
6. Confirm one customer receives `403` when requesting the other customer's
   account or notifications; unauthenticated protected requests receive `401`.

The app still uses HTTP Basic authentication over HTTPS. Its demo frontend
keeps the Basic credential in local storage. Logging out clears that browser's
copy; it does not revoke credentials held elsewhere. Rate limiting, production
authentication/session design, dependency upgrades, monetary precision,
concurrent transfer correctness, backups, and versioned migrations remain
required work before real banking use. Free Render services also sleep when
idle and do not provide horizontal scaling.

## Local build check

Run `docker build -t bank-a-backend .` from the repository root. This runs the
unit and HTTP/database integration tests. Tests never write to Neon.

To verify the Cloudflare build using the compatible Node environment:

```powershell
docker build --target build --build-arg API_BASE_URL=https://example-backend.onrender.com -t bank-a-frontend-check ./bank-app-frontend
```

Do not commit `.env` files, database passwords, or generated build outputs.

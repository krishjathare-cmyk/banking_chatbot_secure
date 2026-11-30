# Validation of the banking simulation

These results cover the local bank application. All writes used isolated Docker PostgreSQL and fictional customers. The deployed Render service, Cloudflare Worker and Neon database were not changed. AI_chatbot was not modified.

## Results

| Check | Result | Coverage |
| --- | --- | --- |
| Maven verification | 24 tests passed | Authentication, expiry/revocation, ownership, validation, exact money, idempotency, concurrent transfers, cards, loans, savings and HTTP security |
| Gateway unit tests | 10 tests passed | Token redaction, cookie flags, CSRF, header forwarding, redirect rejection, size bounds and upstream failures |
| Browser workflows | 16 checks passed | Login layout under the deployed CSP, desktop/mobile login, session restore, ownership, CSRF, transfers, card controls/purchases/repayment, loan lifecycle, savings, support, notifications, terms, audit and logout |
| Actual PostgreSQL API checks | 5 checks passed | Concurrent overspending, concurrent idempotent retries, opposite-direction transfers, customer isolation and logout revocation |
| Legacy money migration rehearsal | Passed | Float-to-numeric conversion and backend restart preserved account, identity and transaction fingerprints and product record counts |
| Frontend production build | Passed | Angular AOT build; approximately 399.18 kB initial raw output, 102.33 kB estimated transfer |
| Cloudflare packaging | Passed | Wrangler 4.169.1 deployment dry run with the ASSETS binding |
| npm dependency audit | 0 known vulnerabilities reported | The installed frontend dependency tree at validation time |

The final browser report contained no browser page errors and no HTTP 5xx responses. Browser tests use a fresh customer for financial workflows, so repeated runs do not consume the six seeded customers' portfolios.

The preview now applies the asset headers from the built _headers file, including the same Content Security Policy as Cloudflare. The login check verifies computed layout and button styling while this policy is active. Production critical-CSS inlining is disabled so stylesheet activation does not depend on an inline script blocked by script-src 'self'. The remaining CSS and JavaScript optimizations stay enabled.

The PostgreSQL checks caught an ORM locking issue that the H2 tests did not expose. Locking an identity through an eager entity relationship also locked its account before the intended account order. The corrected mutation boundary explicitly locks only the identity row; transfers then lock accounts in account-ID order. The regression checks passed on PostgreSQL after the correction.

The migration rehearsal converted a local legacy-shaped fixture containing nine customers/accounts and 93 transfers. Account balances, transaction amounts, identities and existing portfolio records survived conversion and an application restart. This is a rehearsal, not a substitute for backing up and reviewing the actual deployment database.

## Reproduce locally

From the repository root, copy .env.example to .env, choose a local-only database password, and start the isolated stack:

```powershell
docker compose up --build -d
```

The backend Docker build runs Maven verification. For a Java 17/Maven installation, the equivalent command is:

```powershell
mvn --batch-mode --no-transfer-progress verify
```

Frontend checks, from bank-app-frontend, require Node 22.22.3 or later:

```powershell
npm ci
npm run build:cloudflare
npm run test:gateway
npm run check:cloudflare
```

The final command packages a deployment dry run; it does not deploy the Worker.

Populate the local stack and run the actual PostgreSQL API checks from the repository root:

```powershell
python scripts/seed_local_demo.py --base-url http://127.0.0.1:8080 --manifest .local-tools/review/local-demo-accounts.json --execute
python scripts/verify_local_api.py --base-url http://127.0.0.1:8080 --execute
```

Both scripts accept loopback API addresses only. Without --execute they describe the work without writing records. The verifier creates two additional synthetic customers; keep it on a disposable local stack.

For browser verification, build the checked-in runner and attach it to the frontend container's network. The following PowerShell commands assume the standard Compose service names and ports:

```powershell
docker build -t bank-browser-check:local bank-app-frontend/e2e
$frontendContainer = docker compose ps -q frontend
$artifactPath = (Resolve-Path .local-tools/review).Path
docker run --rm --shm-size=256m --memory=1g --network "container:$frontendContainer" -e BANK_UI_ORIGIN=http://localhost:8081 -e BANK_API_ORIGIN=http://backend:8080 --mount "type=bind,source=$artifactPath,target=/artifacts" bank-browser-check:local
```

The runner requires the generated local-demo-accounts.json fixture in the mounted artifact directory. It saves browser-report.json and desktop/mobile screenshots there. Generated passwords and reports stay in ignored .local-tools and must not be committed.

For the money conversion, use database/upgrade-money.sql only on an appropriate legacy PostgreSQL schema after reviewing [the upgrade instructions](../DEPLOYMENT.md). The validation rehearsal compared record counts and fingerprints before conversion, after conversion and after backend startup. Do not execute migration rehearsal scripts against Neon.

## Practical limits of these results

An idle local measurement was approximately 273 MiB for Java, 35 MiB for PostgreSQL and 27 MiB for the frontend preview. These observations are not load-test results or capacity guarantees. High request volumes, distributed rate limiting, failover, backup recovery and a production migration strategy require separate validation. Remaining identity and financial-system limitations are documented in [SECURITY.md](../SECURITY.md).

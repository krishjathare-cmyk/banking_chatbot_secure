# SecureBank — synthetic banking workspace

A Java 17 / Spring Boot 3.5.16 API and Angular 22 application for learning integrations against realistic, fictional banking workflows. This repository implements the bank application only. AI agents, orchestration and MCP tooling belong to your separate AI_chatbot project.

## What customers can do

- View account balances, cash flow and paginated transaction history; transfer funds to another existing demo account.
- Issue synthetic debit/credit cards, freeze/unfreeze them, set daily limits, simulate purchases and repay credit balances.
- Compare loan products, calculate repayment estimates, apply, run a fictional affordability review and repay instalments.
- Open term deposits, inspect maturity and projected interest, and close deposits with explicit early-closure rules.
- Read versioned product terms, open/close support requests, read notifications and inspect their activity trail.
- Change their password and sign out of revocable sessions.

Every financial action has a review step in the UI. The API validates ownership, limits, state transitions and money precision, and uses idempotency receipts and database locks.

The hosted browser keeps its session in an HttpOnly cookie through a small Cloudflare gateway; the Java API uses expiring random Bearer tokens. Passwords and tokens are never persisted in browser localStorage/sessionStorage.

## Run locally

Copy .env.example to .env and choose a local-only database password, then run:

    docker compose up --build -d

Open http://localhost:8081 and create a demo account. Each account begins with USD 5,000 in fictional funds. The database is local to Docker; it is not Neon.

For a richer local dataset:

    python scripts/seed_local_demo.py --base-url http://127.0.0.1:8080 --manifest .local-tools/demo-8080.json --execute

The script accepts loopback addresses only, defaults to a preview without --execute, and saves generated credentials under ignored .local-tools. It creates six customers, sixty transfers, cards, loans, savings and support records. Requests have stable keys so a retry does not duplicate successful actions.

## Reference

- [API contracts and simulation rules](docs/API.md)
- [Security review and remaining limitations](SECURITY.md)
- [Deployment and upgrade instructions](DEPLOYMENT.md)
- [Validation results](docs/VALIDATION.md)

GET /api/openapi exposes the generated OpenAPI schema. GET /api/health is public liveness. The application is a simulation with fictional money and products, not a production banking or financial-advice system.

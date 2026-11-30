# SecureBank simulation API

The Java backend is the source of truth for customer identity, account permissions, money and product state. No agents, model calls, MCP servers or chatbot code are implemented here.

## Authentication

- POST /api/auth/register: username (3-40 letters/digits/dot/underscore/hyphen, starting with a letter/digit), email and password. Passwords require at least 12 characters and at most 72 UTF-8 bytes. Creates a USER with a synthetic USD 5,000 opening balance; returns a profile with no password.
- POST /api/auth/login: username and password. Returns accessToken, tokenType=Bearer, expiresAt and user (id, username, email, role, accountId).
- GET /api/auth/me: verifies the supplied Bearer session and returns the profile. This is the identity-verification endpoint for future integrations.
- POST /api/auth/logout: revokes the current token.
- POST /api/auth/password: currentPassword and newPassword. Revokes every session after a successful change.

Direct API clients send Authorization: Bearer <accessToken>. Tokens are random 256-bit values; only their SHA-256 hashes are stored. Sessions expire after 30 minutes by default, survive backend restarts, and are limited to five per customer.

The hosted Angular site calls its own /api paths. A Cloudflare Worker forwards those calls to Render, stores the token in an HttpOnly, Secure, SameSite=Lax host-only cookie, and removes accessToken from the browser login response. It validates the exact Origin and JSON content type on every write. It never forwards arbitrary cookies or caller-supplied authorization to the bank.

The Angular development proxy uses a memory-only Bearer token. Refreshing that development session requires signing in again. The hosted gateway and Docker preview preserve sessions across refreshes.

HTTP Basic and the old password-containing localStorage entry are retired. OIDC and MFA are not implemented.

## Write contract

Every domain mutation requires Idempotency-Key: a unique 16-80 character identifier containing letters, digits, underscores or hyphens. A UUID works. Reuse the SAME key and payload when retrying a request with an uncertain result. Successful results are retained in the database; a different payload or operation using the same key returns 409. Authentication endpoints and read-only loan quotes do not use this header.

Financial and card-control request bodies require confirmed=true. The web UI presents a review dialog before sending them. This boolean is an API contract, not independent proof of a human approval.

Amounts are positive decimal numbers with at most two fractional digits. The backend uses BigDecimal and database numeric(19,2) columns. Transactions, notifications, audit records and idempotency receipts commit atomically.

## Accounts and transfers

| Method | Path | Purpose |
| --- | --- | --- |
| GET | /api/dashboard | Account, savings, credit and loan summaries; current-month cash flow; recent transactions; demo flags |
| GET | /api/accounts/me | Current customer's account |
| GET | /api/accounts/{id} | Own account only |
| GET | /api/transactions?limit=50&offset=0 | Own ledger; limit 1-100, offset 0-10000 |
| GET | /api/transactions/{id} | Transaction involving own account |
| POST | /api/transactions/transfer | Transfer between existing accounts |

Transfer body: fromAccountId, toAccountId, amount, description (1-140 characters), confirmed. The source must belong to the authenticated customer. Same-account transfers and insufficient funds are rejected. Transfers are capped at USD 10,000 per operation and per UTC day. Account locks are acquired in ID order; balances are refreshed under the lock.

Transaction responses expose account IDs, amount, direction, timestamp, description and status. They never embed either customer's account balance. UTC timestamps are used throughout.

Unrestricted customer deposits, withdrawals, balance resets, public role assignment and the old global user/notification listings are not exposed.

## Cards

| Method | Path | Body / result |
| --- | --- | --- |
| GET | /api/cards | Own debit and credit cards |
| GET | /api/cards/{id} | Own card |
| POST | /api/cards | type=DEBIT or CREDIT, confirmed |
| PATCH | /api/cards/{id}/status | status=ACTIVE or FROZEN, confirmed |
| PATCH | /api/cards/{id}/limit | spendingLimit, confirmed |
| GET | /api/cards/{id}/activity | Last 100 purchases/payments |
| POST | /api/cards/{id}/simulate-purchase | merchant, amount, confirmed |
| POST | /api/cards/{id}/payments | amount, confirmed; credit cards only |

One card of each type per customer. Only four synthetic digits are stored; there is no PAN, CVV or payment-network integration. Debit purchases debit cash; credit purchases increase card debt. Frozen cards cannot purchase, but credit debt can still be repaid.

Credit limit is USD 2,500. Daily spending limit starts at USD 1,000, is capped at USD 5,000 for debit, and cannot exceed the credit limit for credit. Daily limits include purchases made earlier in the same UTC day, even after changing the limit. Payments cannot exceed outstanding debt or cash. Credit interest, fees and billing cycles are deliberately not simulated.

## Loans

| Method | Path | Purpose |
| --- | --- | --- |
| POST | /api/loans/quote | productCode, amount, months; read-only repayment estimate |
| GET | /api/loans | Last 100 own applications/loans |
| GET | /api/loans/{id} | Own application or loan |
| POST | /api/loans | productCode, amount, months, monthlyIncome, purpose, confirmed |
| POST | /api/loans/{id}/simulate-review | confirmed |
| GET | /api/loans/{id}/schedule | Original projected amortization and actual payments |
| POST | /api/loans/{id}/payments | confirmed; pays the next instalment |

States: PENDING_REVIEW -> ACTIVE or DECLINED; ACTIVE -> REPAID. Review can run only once. Approval atomically credits principal to cash and records the same loan liability. Rejected applications never credit funds.

Fictional policy SIM-2026-01 requires combined active-loan instalments plus the proposed instalment to fit 35% of declared monthly income, and requested principal to fit 12 months of income. Up to three pending/active loans are allowed. Product-specific amount and term bounds are enforced server-side.

Payments use a fixed nominal annual rate, monthly interest on remaining principal, and two-decimal rounding. The last instalment settles rounding differences. Early instalments are allowed; no prepayment fees, credit bureau, document verification or real underwriting exists. Income is unverified demo input.

## Savings and products

| Method | Path | Purpose |
| --- | --- | --- |
| GET | /api/products | Public fictional product catalogue |
| GET | /api/products/{code} | Public terms, bounds, policy version and effective date |
| GET | /api/deposits | Last 100 own deposits |
| GET | /api/deposits/{id} | Own deposit |
| POST | /api/deposits | productCode, amount, confirmed |
| POST | /api/deposits/{id}/close | confirmed |

Six- and twelve-month term deposits debit cash at opening. Projected simple interest is principal × annual rate × months / 1200. Closing before maturity returns principal only; closing at/after maturity returns principal and projected interest. The same deposit cannot settle twice. Maximum ten active deposits. There is no scheduled payout or automatic renewal.

Products are seeded by code without overwriting existing catalogue records. Loans and deposits snapshot their rate and policy version. Every listed rate, product and eligibility rule is fictional.

## Support and activity

| Method | Path | Purpose |
| --- | --- | --- |
| GET | /api/support/tickets | Last 100 own support requests |
| GET | /api/support/tickets/{id} | Own support request |
| POST | /api/support/tickets | category, subject (1-120 chars), message (1-2000 chars) |
| POST | /api/support/tickets/{id}/close | confirmed |
| GET | /api/notifications/me | Last 100 own in-app notifications |
| PUT | /api/notifications/{id}/read | Own notification; send an empty JSON object through the gateway |
| GET | /api/audit | Last 100 own security/banking events |
| POST | /api/demo/portfolio | confirmed; one-time sample card setup |

Support categories: CARD, TRANSFER, LOAN, SAVINGS, GENERAL. Maximum 20 open requests. Customers can close their own requests; no human support team is contacted and no external email is sent.

The explicit demo portfolio operation creates missing debit/credit cards and, for an unused credit card, three purchases totalling USD 135.50. It changes card debt rather than cash. Set APP_DEMO_ENABLED=false to disable portfolio loading, simulated card purchases and simulated loan decisions.

## Errors and API schema

JSON errors contain status and message, with field messages on validation failures. Responses include X-Request-ID. Statuses: 400 invalid input, 401 missing/expired authentication, 403 forbidden ownership/origin, 404 missing resource, 409 conflicting state/insufficient funds/reused request key, 413 oversized body, 429 rate limit, 500 generic internal error.

GET /api/health is public liveness. GET /api/openapi returns the generated OpenAPI document. Set SPRINGDOC_API_DOCS_ENABLED=false if a deployment should hide its API schema.

Authorization is evaluated for every resource lookup and mutation. Untrusted userId, role or account objects in request bodies never grant access.

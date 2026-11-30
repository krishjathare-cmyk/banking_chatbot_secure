# Security review of the synthetic bank

This application is a learning simulation, not a system for real accounts, payment cards, deposits or lending.

## Findings addressed

| Previous finding | Change |
| --- | --- |
| Reusable Basic credentials persisted in browser localStorage | Expiring random Bearer sessions; hosted gateway keeps them in an HttpOnly, Secure, host-only cookie; inherited storage entry is removed |
| Logout did not revoke copied credentials | Database-backed revocation and expiry; password changes revoke every session; five-session limit |
| Caller-controlled entity input | Validated request records; registration owns role, identity and starting balance |
| Counterparty accounts embedded in transaction responses | Explicit ledger views expose no counterparty balances or passwords |
| Unrestricted customer funding endpoints | Removed; demo opening funds, loan disbursements, savings settlements and repayments follow explicit audited workflows |
| Floating-point money and unprotected concurrent transfers | BigDecimal/numeric money, ordered account locks, balance refresh under lock and atomic transactions |
| Retried writes could execute twice | Per-customer database receipts, request fingerprints and stable idempotency keys |
| Weak validation and internal exception messages | Length/type/range/precision checks, explicit state transitions, 16 KB request bound and generic server errors |
| Credential and notification contents printed in application logs | Removed; persisted in-app notifications and customer-scoped audit events |
| Unbounded full-table notification/transaction reads | Customer-filtered bounded queries and indexed transaction lookups |
| Old Angular dependencies and remote script/style CDNs | Angular 22 toolchain, removed unused NgRx/Bootstrap and external assets; CSP and response headers |
| No request throttling | Bounded in-process ingress, per-customer and authentication attempt limits |

The gateway validates an exact same-origin Origin header and application/json on writes, and strips upstream cookies, caller authorization and hop-by-hop response headers. The Java API accepts explicit Bearer headers and no browser authentication cookies; its CSRF middleware is therefore disabled. Cookie-based browser CSRF protection is enforced at the gateway.

Opaque tokens have 256 random bits; only SHA-256 token hashes are persisted. Passwords use BCrypt cost 12. Password length is bounded by UTF-8 bytes because BCrypt accepts at most 72 bytes. Secrets are not included in profiles, audit details or browser storage.

## Verification

The backend integration suite exercises real HTTP handlers and database transactions, including revocation, expiry, privilege forgery, access to another customer's resources, exact money, idempotency, concurrent overspending, card restrictions, repayment, savings settlement, CORS and malformed requests. Gateway tests cover token redaction, cookie attributes, CSRF, header forwarding, redirect rejection and failure responses. See docs/VALIDATION.md for final results.

## Limits that remain

- OIDC, MFA, email verification, account recovery and production identity-provider integration are not implemented.
- The process-local rate limiter is not a distributed limiter. Multiple replicas and a trusted client-IP strategy at the deployment edge require additional design. Untrusted forwarded IP headers are ignored.
- Existing legacy BCrypt hashes remain compatible. The database and TLS endpoint must remain protected.
- The database still uses Hibernate update for this small demo. A reviewed money-conversion SQL script is provided; a production migration/baseline strategy, backups and recovery drills remain necessary.
- Financial operations use an account ledger and product state, not a complete double-entry general ledger, reconciliation system or core-banking implementation.
- No real card issuance, fraud system, credit assessment, external payments, regulated disclosures or financial compliance is represented.
- The simulator intentionally permits customer-triggered fictional credit decisions and purchases when demo operations are enabled.
- Idempotency receipts currently have no automatic retention cleanup. Storage growth and the replay retention contract need planning for long-lived workloads.
- Frontend development mode stores a token only in memory and requires a new sign-in after refresh. Hosted mode uses the HttpOnly gateway cookie.
- A zero-finding dependency scan describes that scan's results; it is not a security certification.

Report vulnerabilities privately through the repository owner. Do not send customer information or credentials in public issues.

References: [OWASP session management](https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html), [Spring Security passwords](https://docs.spring.io/spring-security/reference/servlet/authentication/passwords/password-encoder.html).

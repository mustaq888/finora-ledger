# Finora Ledger

AI-assisted Java and PostgreSQL practice project demonstrating transactional ledger concepts; not a real banking service.

[Developer portfolio](https://github.com/mustaq888) · [Source repository](https://github.com/mustaq888/finora-ledger)

## Project documentation

[Open the live demo](https://finora-mustaq888.vercel.app)

A Java 21 and PostgreSQL portfolio exercise built with AI assistance. Fictional balances only. No bank connections or real payments. The free Render database is scheduled to expire on 11 January 2027. The free Java server may take time to wake up.

## Try it

Start with ₹32,500 cash and ₹8,000 saved. Move ₹500 to the travel fund, refresh and look for ₹32,000 and ₹8,500. Move it back or send a simulated payment to a contact. Print the most recent 100 entries using the browser PDF option.

## Architecture

Browser HTML and vanilla JS → Vercel rewrite → Render Java HttpServer → PostgreSQL via JDBC. The browser stores a random wallet access key and any pending request. PostgreSQL stores balances and entries. Each browser profile gets a separate wallet. Losing the key loses access. This sandbox lacks user accounts, recovery, rate limits and production controls. Do not use personal or financial data.

## API

- GET /health on Render returns true for process liveness.
- GET /api/ledger with X-Wallet set to a random UUID initializes or reads a wallet. Treat the UUID as private.
- POST /api/ledger uses the same header and a text/plain body with three comma-separated fields. Send a unique UUID, route number and positive integer paise. Route 0 saves, 1 and 2 simulate external payments and 3 withdraws savings. Example body for ₹500 is 35c7b980-6b68-490a-b03c-14d4f5e49b96,0,50000.
- Both ledger endpoints return [cashPaise,savingsPaise,[[route,paise,epochMillis,reference],...]]. HTTP 400 indicates invalid input or conflicting reference, 409 insufficient funds and 503 temporary failure. Retry uncertain writes with the same reference.

## Reproduce

Use JDK 21 and download [H2 2.3.232](https://repo.maven.apache.org/maven2/com/h2database/h2/2.3.232/h2-2.3.232.jar) as h2.jar. Run `java -cp h2.jar Finora.java test`. The tests use H2 in PostgreSQL compatibility mode. The deployed smoke test separately verified a transfer and reload against PostgreSQL.

For hosting use render.yaml with a unique service name and a free database if available. Review pricing before deploying. Render injects DATABASE_URL internally. Never commit credentials. Deploy dashboard/ as a static Vercel project with the rewrite pointing at your Java service. The current dashboard was uploaded manually. Redeploy it after frontend changes.

## Interview practice

1. Why store paise? Integer arithmetic keeps fractional rupees exact.
2. Why lock the wallet? SELECT FOR UPDATE serializes simultaneous writes to that wallet. The next payment reads the committed balance.
3. What if the server commits but the response disappears? Retrying the same reference finds the recorded transfer and returns the current balance without a second debit.
4. What if the entry insert fails? The transaction rolls back both the wallet update and the insert.
5. What would real peer transfers require? The demo contacts are simulated destinations. Real transfers need authenticated ownership, paired debit and credit entries, deterministic lock order, reconciliation and audit controls.

Practice tracing ledger() and adding a test for the savings withdrawal path before discussing your contribution in an interview.

## Verification scope

Vercel production build status was READY on December 14, 2026. A ready frontend build does not by itself establish every feature or external service is operational.

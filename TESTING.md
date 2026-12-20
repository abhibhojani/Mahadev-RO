# Testing Strategy

Tests must use synthetic data in a disposable database. Run `npm run build` from `frontend` to verify the frontend production build. Run `mvn verify` from `backend` with Java 21. For `OwnerWorkspaceTest`, provide the mapped localhost port of a fresh PostgreSQL database named `aquarent_test` with user `aquarent_test`. Set `AQUARENT_TEST_DB_PORT`, `AQUARENT_TEST_DB_PASSWORD`, and `AQUARENT_TEST_OWNER_PASSWORD` for the test process. Use a synthetic alphanumeric owner password of 12 to 60 characters. The test skips without the port variable.

Run `npm test` from `frontend` for sign-in, navigation markup, Gujarati switching, customer search, invoice preview, payment input, and IndexedDB queue behaviour. These use DOM and IndexedDB test environments.

## Backend

- Unit-test billing period calculation, month-end behavior, proration, outstanding calculation, payment allocation, deposit separation, and report totals with exact monetary assertions.
- Integration-test unique invoice/idempotency constraints, concurrent assignment, transactions, authentication, authorization, validation, and audit records against a disposable PostgreSQL instance.
- Test missed-period scheduler recovery and ensure reruns do not duplicate bills.
- Verify PDF and export output for representative records.
- The PostgreSQL workflow covers duplicate machine assignment, rental cancellation and deposit settlement, financial balances across two billing periods, payment replay, reversal and refund, invoice replacement, stock rollback, expense generation, notifications, QR labels, uploads, and exports.

## Frontend

- Test login/protected routes, customer search/forms, rental and payment workflows, invoice preview, localization switching, responsive navigation, API loading/errors, and offline queue states.
- Ensure every actionable control reaches a real supported flow; no placeholder values.

## End-to-end acceptance scenario

Create customer and machine, start rental and deposit, generate bill, record partial payment, generate next period, verify outstanding carry-forward without duplicate obligation, pay remainder, download receipt, record maintenance/part use, inspect reports, cancel rental, and settle deposit.

## Completion checks

Run the stack's build, static analysis, unit/integration tests, migrations, and responsive browser checks after each significant module. Record exact commands and results; distinguish tests not run from passing tests.

For device acceptance, use the production frontend build on HTTPS. Check desktop and phone navigation, install and launch, Gujarati invoice rendering, document sharing, and user consent before opening WhatsApp. With an existing session, queue a payment offline and reconnect. Confirm the outbox clears only after server confirmation and the receipt appears once. Repeat after signing out and signing in again, and check a deliberate synchronization conflict using synthetic data.

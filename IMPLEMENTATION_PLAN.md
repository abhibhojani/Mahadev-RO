# Implementation Plan

## Phase 0 — Planning and architecture (complete)

- [x] Inspect workspace and inherited instructions.
- [x] Create requirements, UX design, architecture, database and API design.
- [x] Record assumptions, unresolved stack conflict, and staged delivery plan.
- [x] Use the React and PostgreSQL stack from the project brief.

## Phase 1 — Foundation

- [x] Add initial React/Vite PWA shell, English/Gujarati language switching, responsive navigation, and API client.
- [x] Add Spring Boot Maven project, PostgreSQL/Flyway foundation migration, and environment-based Compose wiring.
- [x] Provision the owner and implement sign-in, session expiry, sign-out, password changes, customer registration and search, and dashboard customer counts.
- [x] Install the declared dependencies and verify the frontend build and backend packaging. Maven is on the Windows user PATH, and the Docker Desktop engine and Compose are available.
- [x] Health checks, production reverse proxy configuration, and versioned PWA icons.

## Phase 2 — Core operations

- [x] Customer profiles, editing, search, filters, call and WhatsApp links, history, and archival.
- [x] Inventory, machine records and photos, QR labels, history, exclusive rental assignment, cancellation quotes, and independent deposit transactions.

## Phase 3 — Billing and payments

- [x] Calendar and anniversary billing, month rules, proration, recovery, previews, immutable issued fields, corrections, and cancellation credits.
- [x] Payment allocation, advance credits, refunds, reversals, printable and downloadable invoices and receipts, and owner initiated file sharing.

## Phase 4 — Operations

- [x] Services, machine intervals, complaint conversion, stock movements, automatic expenses, expense corrections, attachments, and reminders.

## Phase 5 — Analytics

- [x] Database backed dashboard, charts, date and record filters, and PDF, Excel, and CSV reports.

## Phase 6 — PWA and localization

- [x] PWA manifest, service worker, install guidance, update prompt, English and Gujarati interfaces and message templates, and idempotent IndexedDB outbox.
- [ ] Verify installation, layout, offline recovery, and sharing in real Android and iOS browsers. Optional Web Push is not implemented.

## Phase 7 — Production readiness

- [x] Local workflow tests, production configuration, health checks, configurable backups, and a disposable PostgreSQL restore drill.
- [ ] Verify public HTTPS and encrypted off host backup storage in the target environment. Complete a phone pilot and production load and accessibility review.

## Delivery gate

Each phase is implemented and reviewed as a coherent unit. Do not claim downstream features complete before they exist and are verified. Update this file and `docs/CHANGELOG.md` at each phase boundary.

# Architecture

## Planned structure

```text
Browser / installed PWA
  React + Vite UI, localization, service worker, IndexedDB outbox
       | same-origin HTTPS /api/v1 (production)
Spring Boot modular monolith
  auth | customers | inventory | rentals | billing | payments | operations | reporting
       | Spring Data JPA / Flyway
PostgreSQL
```

The browser never accesses PostgreSQL directly. The backend owns validation, authorization, financial rules, transaction boundaries, audit records, and document generation. Keep module boundaries clear without introducing microservices.

## Frontend organization

`src/{assets,components,layouts,pages,features,services,hooks,context,routes,utils,locales,styles}`. Feature areas own screens/forms; shared components own visual primitives. `services` wraps versioned APIs. The offline outbox stores explicitly safe operations with client-generated idempotency keys and synchronization state.

## Backend organization

Organize by business module, each with controller, request/response DTOs, service, repository, and validation. Cross-module business operations call services within a single transaction. Expose DTOs, never JPA entities directly. Document APIs with OpenAPI. Configure a single owner account from environment variables and hash passwords with BCrypt. Use secure cookie/session or equivalent with CSRF protection where cookie auth is used, rate limiting, safe headers, and constrained CORS.

## Important consistency rules

- Active machine assignment is unique and enforced both in service logic and the database.
- Bill generation is idempotent per agreement and billing period, including scheduler recovery after downtime.
- Financial state changes and audit entries commit atomically. Payments and ledger corrections are append-only; reverse rather than delete.
- Previous dues are calculated from existing obligations and are never inserted as new charges on the next bill.
- Deposits, rent income, customer advance credit, and refunds remain distinct account categories.
- Store money as exact decimal values (Java `BigDecimal`, PostgreSQL `NUMERIC`) in accordance with the requested stack.
- Use a consistent business timezone for billing schedule boundaries and explicit date-only fields for business dates.

## Deployment shape

Compose runs frontend/reverse proxy, backend, and PostgreSQL with persistent storage and health checks. Production serves frontend and API same-origin over HTTPS and keeps PostgreSQL private. Secrets come from environment or deployment secret storage. Backups go to protected storage outside the database container.

## ER overview

```mermaid
erDiagram
  CUSTOMER ||--o{ RENTAL_AGREEMENT : signs
  MACHINE ||--o{ RENTAL_AGREEMENT : assigned_over_time
  RENTAL_AGREEMENT ||--o{ BILL : bills
  CUSTOMER ||--o{ BILL : receives
  CUSTOMER ||--o{ PAYMENT : makes
  PAYMENT ||--o{ PAYMENT_ALLOCATION : allocated_as
  BILL ||--o{ PAYMENT_ALLOCATION : settled_by
  CUSTOMER ||--o{ DEPOSIT_TRANSACTION : has
  MACHINE ||--o{ SERVICE_RECORD : serviced
  CUSTOMER ||--o{ COMPLAINT : reports
  PART ||--o{ PART_MOVEMENT : moves
  EXPENSE ||--o{ PART_MOVEMENT : may_reference
  CUSTOMER ||--o{ AUDIT_EVENT : affects
```

The detailed proposed entities and constraints are in [DATABASE.md](DATABASE.md).

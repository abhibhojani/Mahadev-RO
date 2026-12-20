# Requirements

## Users and goals

One business owner uses the system, primarily from an Android/mobile browser, with desktop support. The system must keep customer and financial history accurate, be understandable without technical training, support English and Gujarati, and remain recoverable after device or server failure.

## Functional scope

1. Secure owner login, logout, password change, and protected APIs.
2. Customer profiles, search/filter, archival, contact actions, and business history.
3. RO inventory with unique IDs, lifecycle status, service history, and exclusive active assignment.
4. Rental agreements with calendar or anniversary billing, configurable month-end behavior, optional proration, deposits, and cancellation settlement.
5. Idempotent monthly billing, missed-period recovery, manual preview/generation, invoice history and documents.
6. Append-only payment records, bill allocations, advance credits, reversals, receipts, and outstanding balances.
7. Service/maintenance schedules, complaints, parts inventory, expenses, reminders, dashboard and reports.
8. PWA installation, responsive navigation, offline-safe queued operations, English/Gujarati localization, and data export.
9. Configurable business profile, billing schedule, tax and payment instructions; deployment and recovery procedures.

## Quality requirements

- Mobile-first, accessible controls with readable text and clear loading, empty, and error states.
- Backend validation and authorization for every protected operation; no secret or customer data in logs.
- Financial operations transactional and auditable, with database-enforced idempotency.
- Use `BigDecimal` and PostgreSQL `NUMERIC` for monetary calculations per the project brief.
- Dates stored as date/time types and business scheduling performed in `Asia/Kolkata`.
- No permanent deletion of records that have financial or operational history.

## Assumptions to confirm during implementation

- Single owner account provisioned from environment variables; no public registration.
- Tax is disabled unless configured. Currency is INR.
- Due-date convention, proration formula, late fee policy, deposit deductions, and payment allocation order must be explicit settings or documented defaults.
- A missing billing day uses the final day of that month unless the owner changes the documented setting.
- Offline mode queues only safe, idempotent operations and indicates pending synchronization; it does not imply that an operation is committed until the server confirms it.
- Business identity, logo, contact details, payment instructions, and timezone are configurable.

## Scope exclusions

No multi-tenant service, employee roles, customer portal, paid external integration, or microservice decomposition.

## Implementation stack

This workspace uses React, Spring Boot, and PostgreSQL. Java uses `BigDecimal` for monetary calculations.

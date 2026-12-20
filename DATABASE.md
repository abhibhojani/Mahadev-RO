# Database Design

PostgreSQL is the source of truth. All tables use generated primary keys, creation/update timestamps as appropriate, and explicit foreign keys. Use Flyway for every schema change. Avoid hard deletes when records have history.

## Core tables

| Table | Principal fields and constraints |
| --- | --- |
| `app_user` | username unique, BCrypt password hash, active flag, failed-login/lockout state |
| `business_settings` | business name/contact/address/logo reference, timezone, locale, tax and payment instructions, billing scheduler settings |
| `customer` | generated customer code unique, name, primary/alternate phone, address fields, maps link, registration date, status, notes |
| `machine` | generated machine code unique, brand/model/serial, purchase data, condition/status, notes; serial unique when supplied |
| `rental_agreement` | unique agreement code, customer/machine FKs, dates, rent/deposit `NUMERIC`, billing model/day, proration/month-end settings, status, cancellation details |
| `bill` | unique invoice number; agreement/customer FKs; period start/end; generated/due dates; charges/discount/tax/total/paid as `NUMERIC`; status; unique agreement + billing-period key |
| `bill_line` | bill FK, description/type, quantity, unit amount and total as `NUMERIC` |
| `payment` | unique receipt number, customer FK, amount `NUMERIC`, date, method, reference, status, idempotency key unique, reversal reference/reason |
| `payment_allocation` | payment and bill FKs, amount `NUMERIC`, allocation status; append-only reversal semantics |
| `deposit_transaction` | customer/agreement FKs, amount `NUMERIC`, type (collected/refunded/deduction/reversal), date, reason, idempotency key |
| `service_record` | machine/customer/agreement links, scheduled/completed dates, type, cost, outcome, notes, status |
| `complaint` | customer/machine links, opened/closed dates, category, priority, status, notes |
| `part` | unique SKU, name, on-hand and reorder levels, unit cost as `NUMERIC` |
| `part_movement` | part FK, signed quantity, movement type, service/expense references, occurred-at timestamp |
| `expense` | category, amount `NUMERIC`, date, vendor/reference, optional machine/service reference, notes |
| `audit_event` | actor, action, entity type/id, timestamp, redacted structured details; immutable |
| `notification` | type, customer/record references, due date, state, delivery channel and outcome |

## Constraints and indexes

- Check amounts and quantities are valid; use nonnegative constraints where the business meaning requires them.
- Unique customer, machine, agreement, invoice, receipt, and idempotency identifiers.
- A partial unique index prevents more than one active/suspended agreement per machine. Agreement transitions and machine status updates share a transaction.
- Bills have a unique `(rental_agreement_id, period_start, period_end)` key to prevent duplicates, including concurrent scheduler/manual requests.
- Index customer phone/code/name, machine code/status, agreement customer/status, bill customer/due-date/status, payment customer/date, and operational task status/date.
- Store `NUMERIC(12,2)` (or a documented wider precision) for INR; never use floating-point arithmetic.

## Billing and ledger decisions

Each bill records current-period charges only. Account payable at display time is current unpaid bill amounts plus older unpaid bill balances less unapplied customer credit, according to documented allocation rules. Previous outstanding is a display component and not a new bill line. Deposit balances are separate. Corrections are reversing entries with an audit reason.

## Migration and retention

Use ordered, immutable Flyway migrations. Archive customers and retire machines instead of deleting. Financial and audit rows are retained. Backups and restore validation are described in [BACKUP_AND_RECOVERY.md](BACKUP_AND_RECOVERY.md).

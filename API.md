# API Design

Base path: `/api/v1`. Production uses same-origin HTTPS. Protected endpoints require the configured authentication mechanism; request/response DTOs are validated and documented with OpenAPI examples. Paginated list endpoints accept `page`, `size`, `sort`, and filters. Use ISO-8601 dates/timestamps in JSON and decimal strings or JSON decimal values with a documented two-decimal scale for amounts.

## Endpoint groups

| Group | Representative operations |
| --- | --- |
| `/auth` | login, logout, current session, change password |
| `/dashboard` | period summary, chart series, recent activity, today's tasks |
| `/customers` | create/list/search/detail/update/archive and customer history |
| `/machines` | create/list/detail/update, QR payload, assignment/service history |
| `/rentals` | preview/create/list/detail, activate/suspend/resume/cancel |
| `/bills` | preview, generate one/bulk, history/detail, invoice PDF, cancel with reason |
| `/payments` | preview allocations, record, list/detail, receipt PDF, reverse |
| `/deposits` | collect/refund/deduct/reverse and agreement balance |
| `/services` | schedule/list/complete and service history |
| `/complaints` | create/list/update/resolve |
| `/parts` | inventory, movements, adjustments, low-stock list |
| `/expenses` | create/list/detail/update with audit history |
| `/reports` | payment, outstanding, expense, machine and export reports |
| `/notifications` | list, acknowledge, configure reminders |
| `/settings` | read/update business profile and preferences |

## Contract rules

- Return appropriate HTTP status and a stable error object with code, safe message, field errors, and correlation ID. Never return stack traces or secrets.
- Use `If-Match`/version fields for edits where concurrent updates could lose data.
- Financial write requests accept an `Idempotency-Key`; duplicate keys return the original outcome.
- Payment reversal, bill cancellation, rental cancellation, and deposit settlement require explicit reason and confirmation in the client.
- API authorization is enforced server-side for every protected route.
- Generated documents are authenticated downloads with correct content type and safe filenames.
- OpenAPI should include request and response examples for each endpoint group.

Detailed schemas will be added alongside each implemented module so the contract matches running code.

## Owner workspace endpoints

The same-origin client gets a session CSRF header from `GET /api/v1/auth/csrf` before sending POST requests. For example, the JSON response has the shape `{"headerName":"X-CSRF-TOKEN","token":"<session token>"}`. The client must retain the session cookie and refresh the token after login or logout.

| Endpoint | Request and result |
| --- | --- |
| `POST /api/v1/auth/login` | Form fields `username` and `password`. A successful sign-in returns 204 and sets a session cookie. Invalid credentials or a temporary lock returns 401. |
| `GET /api/v1/auth/me` | Returns the signed-in owner as `{"username":"fixture-owner"}`. |
| `POST /api/v1/auth/logout` | Returns 204 after ending the session. |
| `POST /api/v1/auth/password` | JSON fields `currentPassword` and `newPassword`. Success returns 204 and requires a fresh sign-in. |
| `GET /api/v1/customers?search=Area&page=0` | Returns `{"items":[],"page":0,"hasNext":false}` when no customers match. Pages contain up to 25 customers. |
| `POST /api/v1/customers` | Requires `fullName` and a 10-digit `mobile` with an optional `+91` prefix. Optional fields are `alternateMobile`, `house`, `building`, `street`, `area`, `city`, `pinCode`, and `notes`. Returns 201 and the saved customer, including a generated `code` such as `CUS-0001` and the registration date. |
| `GET /api/v1/dashboard/summary` | Returns customer counts, for example `{"totalCustomers":1,"activeCustomers":1}`. |

The session expires after 30 minutes of inactivity. Five failed credential checks trigger a 15-minute lock for the single owner account. Passwords are stored as BCrypt hashes.

The dashboard summary also returns `lifetimeCollected`, `lifetimeCosts`, and `lifetimeProfit`. The estimate subtracts expenses and machine purchase costs from net bill allocations. A linked machine purchase expense takes precedence over the inventory purchase price. The estimate excludes refundable deposits and unapplied advances.

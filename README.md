# AquaRent

AquaRent is a single owner RO rental business management PWA. It covers customers, machines, rental agreements, monthly bills, payments, deposits, service jobs, complaints, parts, expenses, and reports in English and Gujarati.

## Stack

- React, Vite, Tailwind CSS, React Router, Axios, react-i18next, Recharts, IndexedDB, and `vite-plugin-pwa`.
- Java 21, Spring Boot, Spring Security, Spring JDBC, Flyway, PostgreSQL, PDFBox, Apache POI, and ZXing.
- Docker Compose for local operation, with an HTTPS deployment overlay and an optional backup service.

Start with **Customers** and **RO inventory**, then use **Assign RO** to create a rental and its first invoice. Use **Payments** to record collections and download receipts. **More** on phones opens the remaining modules.

## Documentation

Read [requirements](REQUIREMENTS.md), [design](DESIGN.md), [architecture](ARCHITECTURE.md), [database](DATABASE.md), [API](API.md), and [implementation plan](IMPLEMENTATION_PLAN.md). Operational guidance is in [deployment](DEPLOYMENT.md), [testing](TESTING.md), and [backup and recovery](BACKUP_AND_RECOVERY.md).

## Local startup

Copy `.env.example` to `.env` if it does not already exist. Set your own `POSTGRES_PASSWORD` and set `ADMIN_USERNAME` and `ADMIN_PASSWORD` for the first startup. Choose an owner password of at least 12 characters. Keep `.env` private.

With Docker Desktop running, run `docker compose up --build` from the project root and open `http://localhost:3000`. Sign in with the owner credentials you set. When you change the password from Settings, future sign-ins use the new password saved in the database.

For local development, Vite can run on port 5173 with the backend on port 8080. The install prompt and production service worker come from the frontend build served by Compose or Vite Preview.

## Pilot checks

Verify the installed app, offline recovery, and file sharing on the owner's actual phone. Production HTTPS and scheduled off host backups need the deployment domain and storage selected by the operator. Optional browser push is separate from the implemented in-app reminders.

## Progress

See [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md) for phase status and [docs/CHANGELOG.md](docs/CHANGELOG.md) for completed work.

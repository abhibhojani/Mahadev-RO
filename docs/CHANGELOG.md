# Changelog

## 2026-12-20 — Phase 0 planning

- Inspected the empty workspace and inherited repository instructions.
- Added product requirements, UX design, architecture, database and API proposals, implementation plan, testing strategy, deployment notes, and backup/recovery guidance.
- Recorded the requested React/PostgreSQL stack and the conflicting inherited Flutter/MongoDB instruction for resolution before implementation.
- No application code, customer data, or tests were added or run.

## 2026-12-20 — Phase 1 foundation started

- Added a responsive React/Vite shell, PWA configuration, English/Gujarati strings, login screen wiring, dashboard API wiring, and navigation.
- Added a Spring Boot 4.2.0 Java 21 Maven skeleton, PostgreSQL configuration and initial Flyway tables.
- Added Compose, frontend/backend Dockerfiles, Nginx same-origin API proxy, `.env.example`, and `.gitignore`.
- Build and tests were not run: Maven and Docker are absent. Frontend dependency installation did not finish; no lockfile was produced.
- Authentication/session, dashboard endpoint, customer operations, PWA icons, and functional business flows remain unfinished.

## 2026-12-20 — Windows development setup

- Installed Maven 3.9.16 on the Windows user PATH and installed Microsoft OpenJDK 21 alongside the existing Java 22 installation.
- Installed the frontend dependencies and generated `frontend/package-lock.json`. Cached the backend dependencies with `dependency:go-offline`.
- Started the existing Docker Desktop installation, verified Docker Engine and Compose, and pulled `postgres:17-alpine`.
- `npm run build` and offline backend packaging with Java 21 succeeded. Backend tests were skipped during packaging.

## 2026-12-20 — First owner workflow

- Added database backed owner sign-in, sign-out, password changes, session expiry, and a limit on failed attempts.
- Connected the English and Gujarati customer screens to PostgreSQL for registration and search. The dashboard shows actual customer counts.
- Updated the local startup steps and API contract. Docker builds use the frontend lockfile and exclude local dependency and build directories.
- `npm run build`, `docker compose config --quiet`, and `mvn -o verify` passed. The integration test used a disposable PostgreSQL 17 database and covered owner authentication, customer registration and search, dashboard counts, password changes, and sign-out.

## 2026-12-20 — Rental business workflows

- Added inventory, rentals, deposits, billing, payment allocation and corrections, operational records, reports, reminders, attachments, and bilingual documents and WhatsApp templates.
- Added install assets, a service worker, an offline queue, health checks, and a configurable backup service.
- Seven frontend tests and five backend tests passed. A disposable backup and restore drill preserved the exact test amount.
- An isolated Compose build stopped after a Maven download was interrupted. The revised Dockerfile caches Maven downloads and builds only the required artifacts. Full Compose startup and phone checks remain pending.

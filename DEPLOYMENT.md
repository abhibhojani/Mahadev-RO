# Deployment

## Target shape

Use a reverse proxy or equivalent same-origin arrangement for frontend and `/api/v1`. Serve all production traffic over HTTPS. Keep PostgreSQL on a private network with persistent storage. Use health checks and wait for healthy dependencies before backend startup.

## Configuration

Provide `.env.example` with names and safe example values only. Supply real database, application, and initial-admin secrets through deployment secret storage/environment. Do not commit secrets. Configure business identity, timezone (`Asia/Kolkata`), billing schedule, allowed origin, and upload limits explicitly.

## Operations

For local use, run `docker compose up --build` and open `http://localhost:3000`. Run `docker compose down` to stop the services and keep the database volume. The sample `.env` disables secure cookies for local HTTP. Set `SESSION_COOKIE_SECURE=true` and serve the app over HTTPS for deployment. Apply Flyway migrations with the application and take a verified backup before schema-changing production upgrades. Monitor health, disk space, scheduler failures, authentication lockouts, and backup outcomes without logging customer data or credentials.

## Production checklist

- HTTPS and secure headers enabled.
- Database not publicly exposed; least-privilege credentials configured.
- Initial owner password changed and rate limiting enabled.
- Persistent database and protected off-host backups configured.
- Restore procedure tested and owner contact/payment information reviewed.
- PWA manifest/icons and same-origin API verified on a mobile device.

## Start the HTTPS stack

Set `AQUARENT_DOMAIN` to the public host name. Point its DNS to the deployment server and allow incoming ports 80 and 443. Set deployment secrets and a protected backup mount as described in [BACKUP_AND_RECOVERY.md](BACKUP_AND_RECOVERY.md).

```sh
docker compose -f docker-compose.yml -f docker-compose.production.yml --profile backup up -d --build
docker compose -f docker-compose.yml -f docker-compose.production.yml ps
```

Caddy terminates HTTPS and forwards to Nginx and the API on the private Compose network. Configure `BILLING_CRON` in the backend environment to adjust the automatic schedule. The default is 02:15 in the configured business timezone, with missed periods recovered at startup. The local service ports bind to the host loopback interface.

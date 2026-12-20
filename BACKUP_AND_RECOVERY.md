# Backup and Recovery

## Backup policy

The optional Compose backup service uses PostgreSQL 17 `pg_dump` in custom format, verifies the archive index, and applies a retention period. Configure `BACKUP_INTERVAL_SECONDS` and `BACKUP_RETENTION_DAYS`. The defaults are daily backups and 14 days of retention. For production, point `AQUARENT_BACKUP_DIRECTORY` at a protected mount on a separate host with encryption at rest and in transit. The application records the most recent result in Settings and Reminders when the database is reachable. Check container logs if the database itself is down.

## Manual backup

```sh
docker compose --profile backup run --rm -e BACKUP_RUN_ONCE=true backup
```

The archive appears in the configured backup mount. Attachments and audit records are included in the database archive. Restrict the mount to the owner or operator.

## Restore

1. Stop application writes and preserve the current database for forensic recovery.
2. Provision an isolated PostgreSQL instance matching the supported version.
3. Restore the selected archive with `pg_restore` using restricted credentials.
4. Run schema and record-count/integrity checks, then verify login and sample customer, rental, bill, payment, and allocation relationships.
5. Point the application to the restored instance, resume writes, and retain the pre-restore database until the owner confirms recovery.

On the isolated restore host, use the PostgreSQL 17 client and a fresh database. Supply credentials using local PostgreSQL client configuration.

```sh
createdb aquarent_restore
pg_restore --exit-on-error --no-owner --no-privileges --dbname=aquarent_restore aquarent-YYYYMMDDTHHMMSSZ.dump
psql --dbname=aquarent_restore -c "select count(*) from customer"
psql --dbname=aquarent_restore -c "select count(*) from bill_balance where remaining < 0"
```

## Verification

Perform scheduled restore drills in an isolated environment. Record date, backup identifier, restore duration, and validation outcome. Backup success alone is not proof of recoverability.

The development restore drill exercised the actual backup script on disposable PostgreSQL, restored the archive to a fresh database, checked the exact synthetic monetary value, and verified that a successful backup event was recorded.

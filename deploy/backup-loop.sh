#!/bin/sh
set -u
umask 077

interval="${BACKUP_INTERVAL_SECONDS:-86400}"
retention="${BACKUP_RETENTION_DAYS:-14}"
case "$interval:$retention" in
    *[!0-9:]*|:*|*:) printf '%s\n' 'Invalid backup interval or retention.' >&2; exit 2 ;;
esac
if [ "$interval" -lt 60 ] || [ "$retention" -lt 1 ]; then
    printf '%s\n' 'Set a backup interval of at least 60 seconds and retain at least one day.' >&2
    exit 2
fi

backup_once() {
    name="aquarent-$(date -u +%Y%m%dT%H%M%SZ).dump"
    partial="/backups/$name.partial"
    final="/backups/$name"
    if pg_dump --no-password --format=custom --no-owner --no-privileges --file="$partial" &&
        pg_restore --list "$partial" >/dev/null && mv -- "$partial" "$final"; then
        printf '%s\n' 'AquaRent backup completed.'
        if ! find /backups -maxdepth 1 -type f -name 'aquarent-????????T??????Z.dump' -mtime "+$retention" -delete; then
            printf '%s\n' 'Could not apply backup retention.' >&2
        fi
        record SUCCESS
        return 0
    fi
    rm -f -- "$partial"
    printf '%s\n' 'AquaRent backup failed. Check database availability and the backup mount.' >&2
    record FAILED
    return 1
}

record() {
    case "$1" in
        SUCCESS) sql="insert into backup_event (status) values ('SUCCESS')" ;;
        FAILED) sql="insert into backup_event (status) values ('FAILED')" ;;
        *) return 2 ;;
    esac
    psql --no-password --quiet -v ON_ERROR_STOP=1 -c "$sql" >/dev/null ||
        printf '%s\n' 'Could not record the backup status in AquaRent.' >&2
}

if [ "${BACKUP_RUN_ONCE:-false}" = "true" ]; then
    backup_once
    exit $?
fi

while true; do
    backup_once || true
    sleep "$interval"
done

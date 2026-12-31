#!/usr/bin/env bash
# Restores an OpenReferee database dump made by backup.sh into an EMPTY database.
#
#   scripts/restore.sh backups/openreferee-20270101-031500.dump
#
# Set RESTORE_PG_CONTAINER to restore into a Docker container, or use PGHOST/PGUSER/PGDATABASE with
# a local pg_restore. Stop the application first, and start it again afterwards: Flyway checks
# the schema version on start-up. Restore into a fresh database rather than over a live one; the
# audit log refuses deletes, so a partial overwrite is not possible.
set -euo pipefail

dump="${1:?usage: restore.sh <dump-file>}"
DB="${PGDATABASE:-openreferee}"
DB_USER="${PGUSER:-openreferee}"

if [[ -n "${RESTORE_PG_CONTAINER:-}" ]]; then
    count=$(docker exec "$RESTORE_PG_CONTAINER" psql -U "$DB_USER" -d "$DB" -tAc \
        "select count(*) from information_schema.tables where table_schema = 'public'")
else
    count=$(psql -U "$DB_USER" -d "$DB" -tAc \
        "select count(*) from information_schema.tables where table_schema = 'public'")
fi
if [[ "$count" != "0" ]]; then
    echo "database $DB is not empty ($count tables); restore into a fresh database" >&2
    exit 1
fi

echo "restoring $dump into $DB"
if [[ -n "${RESTORE_PG_CONTAINER:-}" ]]; then
    docker exec -i "$RESTORE_PG_CONTAINER" pg_restore -U "$DB_USER" -d "$DB" --no-owner --exit-on-error < "$dump"
else
    pg_restore -U "$DB_USER" -d "$DB" --no-owner --exit-on-error "$dump"
fi
echo "restored"

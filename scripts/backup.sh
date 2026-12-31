#!/usr/bin/env bash
# Backs up OpenReferee: a PostgreSQL dump, and optionally a mirror of the uploaded files.
#
# Database: set BACKUP_PG_CONTAINER to dump from a Docker container (no client tools needed on the
# host), or use the standard PGHOST/PGPORT/PGUSER/PGPASSWORD/PGDATABASE variables with a local
# pg_dump. Dumps go to BACKUP_DIR (default ./backups) as openreferee-YYYYMMDD-HHMMSS.dump and are
# deleted after BACKUP_KEEP_DAYS (default 30).
#
# Files: uploaded PDFs live in object storage. Prefer the provider's versioning or replication; or
# set BACKUP_RCLONE_SOURCE and BACKUP_RCLONE_DEST (rclone remotes, e.g. s3:papers and b2:papers-copy)
# to copy new files to a second bucket on each run. Files are never deleted from the copy.
#
# Run it daily from cron, e.g.:  15 3 * * * cd /srv/openreferee && scripts/backup.sh >> backups/backup.log 2>&1
set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-./backups}"
KEEP_DAYS="${BACKUP_KEEP_DAYS:-30}"
DB="${PGDATABASE:-openreferee}"
DB_USER="${PGUSER:-openreferee}"
stamp="$(date -u +%Y%m%d-%H%M%S)"
target="$BACKUP_DIR/openreferee-$stamp.dump"

mkdir -p "$BACKUP_DIR"
echo "$(date -u +%FT%TZ) dumping database $DB to $target"
if [[ -n "${BACKUP_PG_CONTAINER:-}" ]]; then
    docker exec "$BACKUP_PG_CONTAINER" pg_dump -U "$DB_USER" -d "$DB" --format=custom --no-owner > "$target.partial"
else
    pg_dump -U "$DB_USER" -d "$DB" --format=custom --no-owner --file="$target.partial"
fi
mv "$target.partial" "$target"

if [[ ! -s "$target" ]]; then
    echo "backup is empty: $target" >&2
    exit 1
fi
echo "$(date -u +%FT%TZ) wrote $(du -h "$target" | cut -f1)"

if [[ -n "${BACKUP_RCLONE_SOURCE:-}" && -n "${BACKUP_RCLONE_DEST:-}" ]]; then
    echo "$(date -u +%FT%TZ) copying files from $BACKUP_RCLONE_SOURCE to $BACKUP_RCLONE_DEST"
    rclone copy "$BACKUP_RCLONE_SOURCE" "$BACKUP_RCLONE_DEST" --immutable
fi

find "$BACKUP_DIR" -name 'openreferee-*.dump' -mtime +"$KEEP_DAYS" -print -delete
echo "$(date -u +%FT%TZ) done"

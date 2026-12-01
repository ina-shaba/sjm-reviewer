#!/bin/bash
cd "$(dirname "$0")/.." || exit 1
. scripts/common.sh

KEEP=10

running() { [ -n "$(docker compose ps --status running --quiet "$1" 2> /dev/null)" ]; }

if ! running db || ! running app; then
  echo "SJM Reviewer is not running, so there is nothing new to back up."
  exit 0
fi
maps=$(docker compose exec -T db psql --username sjm_reviewer --dbname sjm_reviewer -tAc 'select count(*) from team_map')
if [ "${maps:-0}" = "0" ]; then
  echo "There are no maps yet, so there is nothing to back up."
  exit 0
fi

mkdir -p "$BACKUPS" || exit 1
new="$BACKUPS/.unfinished"
rm -rf "$new" && mkdir "$new" || exit 1

if ! docker compose exec -T db pg_dump --username sjm_reviewer --dbname sjm_reviewer > "$new/database.sql"; then
  echo "The backup failed: the database could not be read."
  rm -rf "$new"
  exit 1
fi
# tar exits with 1 if a file changes while it is read, the backup is still fine
if ! docker compose exec -T app sh -c 'cd /data || exit 1
    set --
    for f in maps model.json; do [ -e "$f" ] && set -- "$@" "$f"; done
    [ $# -eq 0 ] || tar --warning=no-file-changed -cf - "$@" || [ $? -eq 1 ]' > "$new/files.tar"; then
  echo "The backup failed: the map files could not be read."
  rm -rf "$new"
  exit 1
fi

newest=$(backups | tail -n 1)
if [ -n "$newest" ] && cmp -s "$new/database.sql" <(gunzip -c "$BACKUPS/$newest/database.sql.gz") \
    && cmp -s "$new/files.tar" <(gunzip -c "$BACKUPS/$newest/files.tar.gz"); then
  rm -rf "$new"
  echo "Nothing changed since the last backup ($newest)."
  exit 0
fi

gzip -n "$new/database.sql" "$new/files.tar" || { rm -rf "$new"; exit 1; }
name=$(date +%Y-%m-%d_%H-%M-%S)
while [ -e "$BACKUPS/$name" ]; do
  sleep 1
  name=$(date +%Y-%m-%d_%H-%M-%S)
done
mv "$new" "$BACKUPS/$name" || exit 1

backups | awk -v keep="$KEEP" '{ all[NR] = $0 } END { for (i = 1; i <= NR - keep; i++) print all[i] }' \
  | while read -r old; do rm -rf "${BACKUPS:?}/$old"; done
echo "Backed up to $BACKUPS/$name"

#!/bin/bash
cd "$(dirname "$0")/.." || exit 1
. scripts/common.sh

if [ $# -gt 0 ]; then
  backup="${1%/}"
else
  newest=$(backups | tail -n 1)
  if [ -z "$newest" ]; then
    echo "There is no backup in $BACKUPS."
    exit 1
  fi
  backup="$BACKUPS/$newest"
fi
if [ ! -f "$backup/database.sql.gz" ] || [ ! -f "$backup/files.tar.gz" ]; then
  echo "$backup is not a backup of SJM Reviewer."
  exit 1
fi

echo "This replaces all maps and reviews in SJM Reviewer with the backup from $(basename "$backup")."
read -r -p "Type yes to continue: " answer
if [ "$answer" != "yes" ]; then
  echo "Nothing was changed."
  exit 0
fi

copy=$(mktemp -d) || exit 1
trap 'rm -rf "$copy"' EXIT
cp "$backup/database.sql.gz" "$backup/files.tar.gz" "$copy/" || exit 1

echo "Starting SJM Reviewer ..."
docker compose up -d --build --wait || exit 1
echo "Backing up the current maps first ..."
bash scripts/backup.sh || exit 1

echo "Restoring the backup ..."
docker compose stop app || exit 1
if ! docker compose exec -T db psql --quiet --username sjm_reviewer --dbname postgres -v ON_ERROR_STOP=1 \
    -c 'DROP DATABASE IF EXISTS sjm_reviewer WITH (FORCE)' -c 'CREATE DATABASE sjm_reviewer OWNER sjm_reviewer' \
    || ! gunzip -c "$copy/database.sql.gz" | docker compose exec -T db psql --quiet --username sjm_reviewer \
      --dbname sjm_reviewer -v ON_ERROR_STOP=1 > /dev/null; then
  echo "The database could not be restored."
  exit 1
fi
extract='true'
[ -n "$(gunzip -c "$copy/files.tar.gz" 2> /dev/null | head -c 1)" ] && extract='tar -xf - -C /data'
if ! gunzip -c "$copy/files.tar.gz" | docker compose run --rm --no-deps -T --entrypoint sh app \
    -c "rm -rf /data/maps /data/model.json && $extract"; then
  echo "The map files could not be restored."
  exit 1
fi

docker compose up -d --wait || exit 1
open http://localhost:8080
echo
echo "The backup from $(basename "$backup") is back. SJM Reviewer runs at http://localhost:8080."

#!/bin/bash
cd "$(dirname "$0")" || exit 1
. scripts/common.sh

bash scripts/backup.sh || echo "No new backup this time. The maps and reviews stay in Docker for the next start."
if docker compose down; then
  echo
  echo "SJM Reviewer has stopped. The maps and reviews are kept. This window can be closed."
else
  echo
  echo "SJM Reviewer could not be stopped. Is Docker Desktop running?"
  finish 1
fi

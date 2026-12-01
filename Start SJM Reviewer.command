#!/bin/bash
cd "$(dirname "$0")" || exit 1
. scripts/common.sh
start_docker

echo "Starting SJM Reviewer ..."
if ! docker compose up -d --build --wait; then
  echo "SJM Reviewer did not start. The messages above say why."
  finish 1
fi
bash scripts/backup.sh || echo "SJM Reviewer runs, but without a new backup."
open http://localhost:8080
echo
echo "SJM Reviewer runs at http://localhost:8080. This window can be closed."

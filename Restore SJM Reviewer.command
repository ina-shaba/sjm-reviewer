#!/bin/bash
cd "$(dirname "$0")" || exit 1
. scripts/common.sh
start_docker

bash scripts/restore.sh
finish $?

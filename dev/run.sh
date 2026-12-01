#!/bin/bash
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
export APP_PYTHON="${APP_PYTHON:-$ROOT/.venv/bin/python}"
if [ ! -x "$APP_PYTHON" ]; then
  echo "No Python for the bridge at $APP_PYTHON. Create it with:"
  echo "  python3 -m venv .venv && .venv/bin/pip install -r bridge/requirements.txt"
  exit 1
fi

docker compose -f "$ROOT/dev/compose.yaml" up -d --wait || exit 1
(cd "$ROOT/server" && ./gradlew bootRun --quiet) &
SERVER=$!
trap 'kill $SERVER 2>/dev/null' EXIT
cd "$ROOT/client" || exit 1
[ -d node_modules ] || npm ci || exit 1
npm run dev -- --open

#!/usr/bin/env bash
# Serves the dashboard on http://localhost:8000
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT/frontend"
echo "Dashboard:  http://localhost:8000"
echo "Local API:  http://localhost:8000/?api=http://localhost:8080"
exec python -m http.server 8000

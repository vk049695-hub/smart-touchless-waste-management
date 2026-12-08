#!/usr/bin/env bash
# API smoke test against a running backend.
# Usage:
#   BASE_URL=http://localhost:8080 bash scripts/api-smoke-test.sh
#   BASE_URL=https://your-service.onrender.com bash scripts/api-smoke-test.sh
set -u

BASE_URL="${BASE_URL:-http://localhost:8080}"
DEVICE_ID="${DEVICE_ID:-ESP32-BIN-01}"
PASS=0
FAIL=0

say()  { printf '\n== %s ==\n' "$1"; }
ok()   { PASS=$((PASS+1)); printf 'PASS  %s\n' "$1"; }
bad()  { FAIL=$((FAIL+1)); printf 'FAIL  %s\n' "$1"; }

check_status() { # name expected actual
  if [ "$3" = "$2" ]; then ok "$1 (HTTP $3)"; else bad "$1 (expected $2, got $3)"; fi
}

say "1. Health"
code=$(curl -s -o /tmp/wms-health.json -w '%{http_code}' "$BASE_URL/api/health")
check_status "GET /api/health" 200 "$code"
cat /tmp/wms-health.json; echo

say "2. POST valid readings (crosses 75%, 90%, 100%)"
for pct in 40 76 92 99; do
  code=$(curl -s -o /tmp/wms-post.json -w '%{http_code}' -X POST "$BASE_URL/api/readings" \
    -H 'Content-Type: application/json' \
    -d "{\"deviceId\":\"$DEVICE_ID\",\"handDistance\":15.2,\"garbageDistance\":18.5,\"garbagePercentage\":$pct,\"lidStatus\":\"CLOSED\",\"wifiConnected\":true}")
  check_status "POST reading ${pct}%" 201 "$code"
done
cat /tmp/wms-post.json; echo

say "3. POST invalid data (percentage 150 -> 400)"
code=$(curl -s -o /tmp/wms-bad.json -w '%{http_code}' -X POST "$BASE_URL/api/readings" \
  -H 'Content-Type: application/json' \
  -d "{\"deviceId\":\"$DEVICE_ID\",\"garbagePercentage\":150}")
check_status "Reject invalid percentage" 400 "$code"
cat /tmp/wms-bad.json; echo

say "4. POST malformed JSON -> 400"
code=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$BASE_URL/api/readings" \
  -H 'Content-Type: application/json' -d '{not-json')
check_status "Reject malformed JSON" 400 "$code"

say "5. Latest reading"
code=$(curl -s -o /tmp/wms-latest.json -w '%{http_code}' "$BASE_URL/api/readings/latest?deviceId=$DEVICE_ID")
check_status "GET /api/readings/latest" 200 "$code"
cat /tmp/wms-latest.json; echo

say "6. History"
code=$(curl -s -o /tmp/wms-history.json -w '%{http_code}' "$BASE_URL/api/readings/history?deviceId=$DEVICE_ID&hours=24&limit=100")
check_status "GET /api/readings/history" 200 "$code"
python -c "import json;d=json.load(open('/tmp/wms-history.json'));print(f'{len(d)} points returned')" 2>/dev/null || true

say "7. Dashboard stats"
code=$(curl -s -o /tmp/wms-stats.json -w '%{http_code}' "$BASE_URL/api/dashboard/stats?deviceId=$DEVICE_ID")
check_status "GET /api/dashboard/stats" 200 "$code"
cat /tmp/wms-stats.json; echo

say "8. Device status"
code=$(curl -s -o /tmp/wms-device.json -w '%{http_code}' "$BASE_URL/api/device/status?deviceId=$DEVICE_ID")
check_status "GET /api/device/status" 200 "$code"
cat /tmp/wms-device.json; echo

printf '\n--------------------------------------------\n'
printf 'PASS: %d   FAIL: %d\n' "$PASS" "$FAIL"
[ "$FAIL" -eq 0 ]

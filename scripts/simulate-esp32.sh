#!/usr/bin/env bash
# Simulates the ESP32 sending readings, so the dashboard shows the device
# online and the charts/alerts animate. Mimics firmware behaviour:
#   - one upload every INTERVAL seconds (firmware: 10 s)
#   - garbage level creeps upward until ~92 %
#   - the lid "opens" every 6th reading (hand present for one cycle)
#
# Usage:
#   bash scripts/simulate-esp32.sh                 # 15 min, every 5 s
#   COUNT=60 INTERVAL=10 bash scripts/simulate-esp32.sh   # 10 min, every 10 s
set -euo pipefail

BASE_URL="${BASE_URL:-https://smart-waste-backend-git.onrender.com}"
DEVICE_ID="${DEVICE_ID:-ESP32-BIN-01}"
INTERVAL="${INTERVAL:-5}"
COUNT="${COUNT:-180}"

pct="${START_PCT:-55}"
echo "Simulating $DEVICE_ID against $BASE_URL ($COUNT readings, every ${INTERVAL}s)"

for i in $(seq 1 "$COUNT"); do
  if [ $((i % 8)) -lt 2 ]; then
    lid="OPEN"; hand=18
  else
    lid="CLOSED"; hand=null
  fi
  dist=$(python -c "print(round(45 - 0.37*$pct, 1))")
  body=$(printf '{"deviceId":"%s","handDistance":%s,"garbageDistance":%s,"garbagePercentage":%d,"lidStatus":"%s","wifiConnected":true}' \
    "$DEVICE_ID" "$hand" "$dist" "$pct" "$lid")

  code=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$BASE_URL/api/readings" \
    -H "Content-Type: application/json" -d "$body" || true)
  echo "[$i] $pct% lid=$lid -> HTTP $code"

  if [ "$pct" -lt 92 ]; then pct=$((pct + 1)); fi
  [ "$i" -lt "$COUNT" ] && sleep "$INTERVAL"
done
echo "Simulation finished. The device will show offline again ~30 s after the last reading."

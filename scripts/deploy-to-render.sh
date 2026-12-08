#!/usr/bin/env bash
# Creates (or finds) the Render web service running the Docker Hub image,
# sets env vars, waits for the deploy, and verifies /api/health.
#
# Usage:
#   export RENDER_API_KEY=rnd_xxxxxxxx
#   export DATABASE_URL='postgresql://user:pass@ep-xxx.aws.neon.tech/neondb?sslmode=require'
#   bash scripts/deploy-to-render.sh
#
# Optional overrides:
#   RENDER_REGION   (default: singapore)  one of: frankfurt|oregon|ohio|singapore|virginia
#   BACKEND_IMAGE   (default: docker.io/vijaykumar04695/smart-waste-backend:1.0.0)
#   SERVICE_NAME    (default: smart-waste-backend)
set -euo pipefail

: "${RENDER_API_KEY:?Set RENDER_API_KEY first (Render Dashboard -> Account Settings -> API Keys)}"
: "${DATABASE_URL:?Set DATABASE_URL first (Neon Dashboard -> Connect -> copy the connection string)}"
REGION="${RENDER_REGION:-singapore}"
IMAGE="${BACKEND_IMAGE:-docker.io/vijaykumar04695/smart-waste-backend:1.0.0}"
NAME="${SERVICE_NAME:-smart-waste-backend}"
API="https://api.render.com/v1"

auth=(-H "Authorization: Bearer $RENDER_API_KEY")

echo "== 1/4 Finding workspace (ownerId) =="
owner=$(curl -fsS "${auth[@]}" "$API/owners" | python -c "
import sys,json
d=json.load(sys.stdin)
items=[x.get('owner',x) for x in d]
print(items[0]['id'])")
echo "ownerId: $owner"

echo "== 2/4 Checking for existing service '$NAME' =="
existing=$(curl -fsS "${auth[@]}" "$API/services?name=$NAME&limit=20" | python -c "
import sys,json
d=json.load(sys.stdin)
items=[(x.get('service') or x) for x in d]
m=[s for s in items if s.get('name')=='$NAME']
print(m[0]['id'] if m else '')")

if [ -n "$existing" ]; then
  service_id="$existing"
  echo "Service already exists: $service_id"
else
  echo "Creating image-backed web service..."
  body=$(python - "$owner" "$IMAGE" "$NAME" "$REGION" <<'PY'
import json,os,sys
owner,image,name,region=sys.argv[1:5]
print(json.dumps({
  "type":"web_service",
  "name":name,
  "ownerId":owner,
  "image":{"ownerId":owner,"imagePath":image},
  "serviceDetails":{
    "runtime":"image",
    "plan":"free",
    "region":region,
    "healthCheckPath":"/api/health"
  },
  "envVars":[
    {"key":"DATABASE_URL","value":os.environ["DATABASE_URL"]},
    {"key":"CORS_ALLOWED_ORIGINS","value":"*"},
    {"key":"DEFAULT_DEVICE_ID","value":"ESP32-BIN-01"},
    {"key":"OFFLINE_THRESHOLD_SECONDS","value":"30"}
  ]
}))
PY
)
  resp=$(curl -fsS "${auth[@]}" -X POST -H "Content-Type: application/json" -d "$body" "$API/services")
  service_id=$(printf '%s' "$resp" | python -c "import sys,json;d=json.load(sys.stdin);print((d.get('service') or d)['id'])")
  echo "Created service: $service_id"
fi

echo "== 3/4 Waiting for deploy to become live (max ~10 min) =="
url=""
for i in $(seq 1 60); do
  svc=$(curl -fsS "${auth[@]}" "$API/services/$service_id")
  url=$(printf '%s' "$svc" | python -c "
import sys,json
d=json.load(sys.stdin)
s=d.get('service') or d
print((s.get('serviceDetails') or {}).get('url') or '')")
  state=$(curl -fsS "${auth[@]}" "$API/services/$service_id/deploys?limit=1" | python -c "
import sys,json
d=json.load(sys.stdin)
items=[(x.get('deploy') or x) for x in d]
print(items[0].get('status','unknown') if items else 'none')")
  echo "  [$i] deploy status: $state   url: ${url:-<pending>}"
  [ "$state" = "live" ] && break
  sleep 10
done

echo "== 4/4 Verifying /api/health =="
if [ -z "$url" ]; then
  echo "FAIL: no URL assigned yet. Check the Render dashboard." >&2
  exit 1
fi
for i in $(seq 1 30); do
  code=$(curl -s -o /tmp/wms-health.json -w "%{http_code}" "$url/api/health" || true)
  if [ "$code" = "200" ]; then
    echo "PASS: $url/api/health -> $code"
    cat /tmp/wms-health.json; echo
    echo
    echo "Render URL: $url"
    echo "Next: put this URL in frontend/config.js (API_BASE_URL) and run:"
    echo "  BASE_URL=$url bash scripts/api-smoke-test.sh"
    exit 0
  fi
  echo "  health check attempt $i: HTTP ${code:-000} (cold start can take a minute)"
  sleep 10
done
echo "FAIL: health check did not return 200. Inspect logs at https://dashboard.render.com" >&2
exit 1

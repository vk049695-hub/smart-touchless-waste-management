# API Documentation

Base URL (local): `http://localhost:8080`
Base URL (production): the Render URL, e.g. `https://smart-waste-backend-xxxx.onrender.com`

All responses are JSON. Read endpoints are read-only; the device writes through
`POST /api/readings`. Unknown device query parameters fall back to
`DEFAULT_DEVICE_ID` (default `ESP32-BIN-01`).

## Reading object

```json
{
  "id": 42,
  "deviceId": "ESP32-BIN-01",
  "handDistance": 12.4,
  "garbageDistance": 27.8,
  "garbagePercentage": 46,
  "garbageStatus": "PARTIALLY_FILLED",
  "lidStatus": "CLOSED",
  "recordedAt": "2026-12-08T10:15:30.123Z"
}
```

- `handDistance` — null when no hand/object is under the sensor.
- `garbageDistance` — null when the sensor could not measure (e.g. lid open).
- `garbageStatus` — one of `EMPTY`, `LOW`, `PARTIALLY_FILLED`, `HALF_FULL`,
  `ALMOST_FULL`, `FULL`. If the device omits it, the server derives it from the
  percentage: 0–9 EMPTY, 10–24 LOW, 25–49 PARTIALLY_FILLED, 50–74 HALF_FULL,
  75–89 ALMOST_FULL, 90–100 FULL.
- `lidStatus` — `OPEN` or `CLOSED` (defaults to `CLOSED`).

---

## POST /api/readings

Stores a sensor reading, registers the device on first contact and updates its
`last_seen`. Threshold crossings (75 %, 90 %, 100 %) create rows in
`device_events` (de-duplicated: only the crossing itself is recorded).

Request body:

```json
{
  "deviceId": "ESP32-BIN-01",
  "handDistance": 12.4,
  "garbageDistance": 27.8,
  "garbagePercentage": 46,
  "garbageStatus": "PARTIALLY_FILLED",
  "lidStatus": "CLOSED",
  "wifiConnected": true
}
```

Validation rules:

| Field | Rule |
|---|---|
| deviceId | required, 1–64 chars `[A-Za-z0-9_-]` |
| handDistance | optional, 0–1000 cm |
| garbageDistance | optional, 0–1000 cm |
| garbagePercentage | required, 0–100 |
| garbageStatus / lidStatus | optional enums (invalid values → 400) |
| wifiConnected | optional boolean, not persisted |

Responses:

- `201 Created` — body is the stored reading (with server timestamp).
- `400 Bad Request` — invalid or malformed body; field errors are included.
- `503 Service Unavailable` — database unreachable.

```bash
curl -X POST http://localhost:8080/api/readings \
  -H "Content-Type: application/json" \
  -d '{"deviceId":"ESP32-BIN-01","handDistance":15,"garbageDistance":20,"garbagePercentage":67,"lidStatus":"CLOSED","wifiConnected":true}'
```

## GET /api/readings/latest

Latest stored reading for a device.

Query: `deviceId` (optional).

- `200 OK` — reading object.
- `404 Not Found` — no readings stored yet for the device.

```bash
curl "http://localhost:8080/api/readings/latest?deviceId=ESP32-BIN-01"
```

## GET /api/readings/history

Historical readings, oldest first (for charts).

| Query | Default | Range |
|---|---|---|
| deviceId | configured default | |
| hours | 24 | clamped 1–720 |
| limit | 500 | clamped 1–2000 |

```bash
curl "http://localhost:8080/api/readings/history?deviceId=ESP32-BIN-01&hours=24&limit=500"
```

## GET /api/dashboard/stats

Aggregated numbers for the dashboard cards/labels.

```json
{
  "deviceId": "ESP32-BIN-01",
  "latestReading": { "...reading object or null..." },
  "device": { "...see /api/device/status..." },
  "totalReadings": 1234,
  "readingsLast24h": 864,
  "maxPercentageLast24h": 92,
  "averagePercentageLast24h": 61.3
}
```

## GET /api/device/status

Device connectivity. A device is **online** when its last reading is within
`OFFLINE_THRESHOLD_SECONDS` (default 30 s).

```json
{
  "deviceId": "ESP32-BIN-01",
  "deviceName": "ESP32-BIN-01",
  "location": "Unassigned",
  "online": true,
  "registered": true,
  "lastSeen": "2026-12-08T10:15:30.123Z",
  "secondsSinceLastSeen": 4,
  "backendStatus": "UP",
  "serverTime": "2026-12-08T10:15:34.500Z"
}
```

Unregistered devices return `registered: false`, `online: false`.

## GET /api/health

- `200 OK` when the backend and database are reachable.

```json
{ "status": "UP", "database": "UP", "timestamp": "2026-12-08T10:15:34.500Z", "service": "smart-waste-backend" }
```

- `503 Service Unavailable` when the database cannot be reached
  (`"status": "DEGRADED"`, `"database": "DOWN"`). Useful as Render's health check.

## Errors

All errors share this shape:

```json
{
  "timestamp": "2026-12-08T10:16:00.000Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Invalid sensor reading",
  "path": "/api/readings",
  "fieldErrors": { "garbagePercentage": "garbagePercentage must be <= 100" }
}
```

## CORS

Allowed origins are configured with `CORS_ALLOWED_ORIGINS`
(comma-separated, default `*`). Restrict it in production to the origin that
will host the dashboard (for example the future GitHub Pages origin).

## Environment variables

| Variable | Purpose | Default |
|---|---|---|
| `DATABASE_URL` | Neon/Render connection string (`postgresql://…` or `jdbc:postgresql://…`) | localhost DB |
| `DB_USERNAME` / `DB_PASSWORD` | Optional overrides if not embedded in `DATABASE_URL` | — |
| `CORS_ALLOWED_ORIGINS` | Comma-separated origins | `*` |
| `DEFAULT_DEVICE_ID` | Fallback device for dashboard endpoints | `ESP32-BIN-01` |
| `OFFLINE_THRESHOLD_SECONDS` | Offline detection window | `30` |
| `PORT` | HTTP port | `8080` |

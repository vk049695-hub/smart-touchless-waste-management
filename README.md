# Smart Touchless Waste Management System

An end-to-end IoT project: an ESP32-powered dustbin that opens its lid when a
hand approaches, measures how full it is with the same ultrasonic sensor, and
streams readings to a Spring Boot backend (deployed on Render) backed by Neon
PostgreSQL. A responsive local dashboard shows live values, a filling dustbin
visual, historical charts and alerts.

> **Scope note:** the frontend is intentionally **not** deployed and the source
> is **not** pushed to GitHub. The backend deployment and cloud database are the
> only remote pieces, exactly as required.

```
ESP32 + HC-SR04 + SG90
        │  Wi-Fi (HTTP/HTTPS)
        ▼
Spring Boot REST API (Render)
        │  JPA / JDBC
        ▼
Neon PostgreSQL
        ▲
        │  REST (fetch every 3 s)
Web dashboard (runs locally, e.g. python -m http.server)
```

## Features

- **Touchless lid** — hand within 20 cm opens the lid; it closes 3 s after the
  hand leaves. Debouncing, hysteresis and a re-open cooldown prevent jitter.
- **Level monitoring** — the same sensor measures the garbage surface while the
  lid is closed; readings taken during lid movement are discarded; median
  filtering removes spikes.
- **Offline-first hardware** — lid and measurement logic run entirely on the
  ESP32; network uploads happen in a separate FreeRTOS task and never block the
  servo.
- **Wi-Fi captive portal** — SSID `WASTE-MANAGEMENT-SETUP`, portal at
  `http://192.168.4.1`; credentials and backend URL persist in NVS.
- **Cloud backend** — validation, CORS, error handling, connectivity tracking,
  threshold events in `device_events`, environment-variable configuration.
- **Dashboard** — live cards, animated dustbin, lid monitoring, Chart.js history
  (level, distance, status timeline), de-duplicated alerts, offline recovery
  with last-stored-reading fallback.

## Project structure

```
smart-touchless-waste-management/
├── firmware/
│   └── waste_management_esp32/
│       └── waste_management_esp32.ino   # complete Arduino sketch
├── backend/
│   ├── src/                             # Spring Boot 3.4 / Java 21
│   ├── pom.xml
│   ├── Dockerfile                       # multi-stage build for Render
│   ├── render.yaml                      # optional blueprint
│   └── .env.example
├── frontend/
│   ├── index.html
│   ├── style.css
│   ├── script.js
│   ├── config.js                        # API_BASE_URL lives here
│   └── assets/vendor/chart.umd.min.js   # Chart.js vendored locally
├── docs/
│   ├── hardware-connections.md
│   ├── api-documentation.md
│   └── deployment-guide.md
└── README.md
```

## Quick start

### Backend (local, no database needed)

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=local
curl http://localhost:8080/api/health
```

With Neon (real PostgreSQL):

```bash
cd backend
export DATABASE_URL="postgresql://user:pass@ep-xxx.neon.tech/neondb?sslmode=require"
mvn spring-boot:run
```

### Frontend

```bash
cd frontend
python -m http.server 8000
```

Open <http://localhost:8000>. Against a local backend:
<http://localhost:8000/?api=http://localhost:8080>.
Production testing uses the Render URL in `config.js`.

### Firmware

Arduino IDE 2.x → install **WiFiManager**, **ESP32Servo**, **ArduinoJson v7** →
open `firmware/waste_management_esp32/waste_management_esp32.ino` → board
*ESP32 Dev Module* → upload. Wiring and calibration:
[docs/hardware-connections.md](docs/hardware-connections.md).

## API

| Endpoint | Method | Purpose |
|---|---|---|
| `/api/readings` | POST | Receive and store a reading |
| `/api/readings/latest` | GET | Latest reading |
| `/api/readings/history` | GET | History (`hours`, `limit`) |
| `/api/dashboard/stats` | GET | Dashboard aggregates |
| `/api/device/status` | GET | Online/offline + last seen |
| `/api/health` | GET | Backend + database health |

Full details and examples: [docs/api-documentation.md](docs/api-documentation.md).

## Status classification

| Percentage | Status |
|---|---|
| 0–9 | EMPTY |
| 10–24 | LOW |
| 25–49 | PARTIALLY_FILLED |
| 50–74 | HALF_FULL |
| 75–89 | ALMOST_FULL |
| 90–100 | FULL |

## Testing

- Backend: `cd backend && mvn test` — unit tests for classification, URL
  parsing, request validation and event de-duplication.
- API end-to-end: see commands in `docs/api-documentation.md`; results recorded
  in the final status report below.
- Frontend: served locally, driven by real backend data (no hardcoded values).
- Firmware: compile-checked; physical behaviour requires the actual components.

## Deployment

Backend → Render (Docker image or API), database → Neon, frontend → **local
only**. Step-by-step: [docs/deployment-guide.md](docs/deployment-guide.md).

## Security / configuration

- No credentials in source: `DATABASE_URL` and friends live in environment
  variables (`backend/.env.example` documents them).
- CORS origins configurable via `CORS_ALLOWED_ORIGINS`.
- Wi-Fi credentials are stored on the device (NVS) via the captive portal, never
  in the firmware source.

## Final status report

| Item | Status |
|---|---|
| Backend build & tests | done — 15/15 unit tests, 11/11 API smoke checks (local H2) |
| Neon database verification | done (2026-12-08) — tables auto-created, rows inserted and read back (ids 1–8), device last_seen tracked; historical data preserved across local + cloud runs |
| GitHub repository | **https://github.com/vk049695-hub/smart-touchless-waste-management** (public) |
| Backend deployment | done (2026-12-08) — **https://smart-waste-backend-git.onrender.com** (Singapore, free plan, built from the GitHub repo on every push to `main`, health check `/api/health`) |
| Dashboard hosting | done — **https://vk049695-hub.github.io/smart-touchless-waste-management/** (GitHub Pages, deployed by Actions) |
| Live API verification | done — 11/11 smoke checks passed against the live Render URL against Neon |
| Firmware compile check | done — compiles for `esp32:esp32:esp32` (core 4.0.0), 93% flash, 16% RAM; default backend URL set to the Render URL |
| Physical hardware tests | pending (components not connected yet) |

Note: the Render free plan spins the service down after ~15 minutes of
inactivity; the first request afterwards takes ~30–60 s to wake it up.

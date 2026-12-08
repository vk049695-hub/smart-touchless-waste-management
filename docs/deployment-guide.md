# Deployment Guide

The backend is deployed to Render and the database lives in Neon. The frontend
stays **local only** (no GitHub Pages, no other hosting).

---

## 0. Create the accounts (one-time, ~15 minutes)

All three services have free tiers; no credit card is required.

### 0.1 Neon (PostgreSQL database)

1. Go to <https://neon.tech> and sign up (Google/email is fine; no GitHub needed).
2. Click **Create project**.
   - Project name: `smart-waste`
   - PostgreSQL version: default (16/17)
   - Region: pick the one closest to you (e.g. `AWS ap-southeast-1`)
3. Leave **"Enable connection pooling" unticked** — simpler and fully
   compatible with Spring Boot.
4. After creation, open **Connect** (or **Connection Details**) and copy the
   **connection string** shown. It looks like:

   ```
   postgresql://neondb_owner:AbC123xyz@ep-cool-name-123456.ap-southeast-1.aws.neon.tech/neondb?sslmode=require
   ```

5. Keep it secret. This one string is everything the backend needs.

### 0.2 Render (backend hosting)

1. Go to <https://render.com> and sign up with an **email** (not GitHub — the
   source must not be linked to any GitHub repository).
2. Verify the email address.
3. Click your avatar (top-right) → **Account Settings** → **API Keys**.
4. Click **Create API Key**, name it `smart-waste`, copy the key
   (starts with `rnd_`). It is shown once — paste it somewhere safe.
5. Also note your **Workspace/owner ID**: while logged in, open
   <https://dashboard.render.com/api/v1/owners> in the browser (or I can fetch
   it with the key via `GET /v1/owners`).

### 0.3 Docker Hub (container registry for the backend image)

Render needs the backend as a container image, and the code must not be pushed
to GitHub. Docker Hub is a free image registry.

1. Go to <https://hub.docker.com> and sign up. Your **username** is your
   Docker ID (lowercase, e.g. `vijay123`) — note it down.
2. Verify the email.
3. Click your avatar → **Account settings** → **Security** →
   **New Access Token** (or *Personal access tokens* → **Generate new token**).
4. Name: `smart-waste`, permissions: **Read & Write**, expiry: 30 days.
5. **Copy the token immediately** (it is shown only once).

When the image is pushed (~180 MB upload on first push), the Render service can
pull it. Docker Desktop is **not** required on this PC — Maven Jib builds and
pushes the image.

### 0.4 What to send the developer

- Neon connection string (from 0.1 step 4)
- Render API key (from 0.2 step 4)
- Docker Hub username + access token (from 0.3)

Treat these like passwords; revoke the Render key and Docker token when the
project is finished.

---

## 1. Neon PostgreSQL

1. Create an account at <https://neon.tech> and a project (PostgreSQL 16+).
2. In the project dashboard, open **Connect** and copy the connection string:

   ```
   postgresql://<user>:<password>@<host>.neon.tech/<dbname>?sslmode=require
   ```

3. That is the only database value the backend needs (`DATABASE_URL`).
4. Tables are created automatically on first start (JPA `ddl-auto=update`):
   - `device`
   - `waste_readings`
   - `device_events`

Nothing else needs to be set up manually. Keep the string out of source files;
use environment variables only.

---

## 2. Run the backend locally

Prerequisites: JDK 21 and Maven.

```bash
cd backend
export DATABASE_URL="postgresql://user:pass@ep-xxx.neon.tech/neondb?sslmode=require"
mvn spring-boot:run
```

No database at hand? Use the in-memory profile (H2, PostgreSQL compatibility mode):

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

Verify:

```bash
curl http://localhost:8080/api/health
```

Build a jar:

```bash
mvn clean package
java -jar target/smart-waste-backend-1.0.0.jar
```

---

## 3. Deploy the backend to Render

> The project is intentionally **not** pushed to GitHub. The Render service is
> created from a Docker image built from this folder.

### Option A — Docker image (no Git provider involved)

Render cannot deploy code directly; it needs a Git repository or a container
image. Since the source must not be pushed to GitHub, the backend is shipped as
a **Docker image**. Docker Desktop is not required: the Maven **Jib** plugin
builds and pushes the image straight from the jar.

1. Create a free Docker Hub account and an **access token**
   (Docker Hub → Account settings → Personal access tokens).
2. Build and push the image:

   ```bash
   cd backend
   mvn -B clean package -DskipTests
   mvn -B jib:build -Dimage=docker.io/<dockerhub-user>/smart-waste-backend:1.0.0 \
       -Djib.to.auth.username=<dockerhub-user> \
       -Djib.to.auth.password=<access-token>
   ```

   (`jib:build` can also run after `mvn test`; it only needs the compiled classes.)

3. In Render: **New → Web Service → Deploy an existing image**, pick
   `docker.io/<dockerhub-user>/smart-waste-backend:1.0.0`, plan **Free**.
4. Set environment variables:

   | Key | Value |
   |---|---|
   | `DATABASE_URL` | Neon connection string |
   | `CORS_ALLOWED_ORIGINS` | `*` while testing; the future dashboard origin later |
   | `DEFAULT_DEVICE_ID` | `ESP32-BIN-01` |
   | `OFFLINE_THRESHOLD_SECONDS` | `30` |

5. Health check path: `/api/health`.
6. Note the public URL: `https://<service-name>.onrender.com`.

### Option B — Render API (scripted)

The included script does the whole flow in one command: finds the workspace
owner, creates (or reuses) the image-backed web service, injects the env vars,
waits for the deploy, and verifies `/api/health`.

```bash
export RENDER_API_KEY=rnd_xxxxxxxx          # Dashboard → Account Settings → API Keys
export DATABASE_URL='postgresql://user:pass@ep-xxx.aws.neon.tech/neondb?sslmode=require'
bash scripts/deploy-to-render.sh            # optional: RENDER_REGION=singapore|frankfurt|oregon|ohio|virginia
```

Under the hood it sends:

```
POST https://api.render.com/v1/services
Authorization: Bearer <RENDER_API_KEY>
Content-Type: application/json

{
  "type": "web_service",
  "name": "smart-waste-backend",
  "ownerId": "<owner id from GET /v1/owners>",
  "image": {
    "ownerId": "<same owner id>",
    "imagePath": "docker.io/vijaykumar04695/smart-waste-backend:1.0.0"
  },
  "serviceDetails": {
    "runtime": "image",
    "plan": "free",
    "region": "singapore",
    "healthCheckPath": "/api/health"
  },
  "envVars": [
    { "key": "DATABASE_URL", "value": "<neon connection string>" },
    { "key": "CORS_ALLOWED_ORIGINS", "value": "*" },
    { "key": "DEFAULT_DEVICE_ID", "value": "ESP32-BIN-01" },
    { "key": "OFFLINE_THRESHOLD_SECONDS", "value": "30" }
  ]
}
```

Env vars can also be replaced later with `PUT /v1/services/<id>/env-vars`.
`runtime: "image"` is the current field (`env: "image"` is deprecated but accepted).

### Option C — render.yaml from a Git repo

The repo now lives at **https://github.com/vk049695-hub/smart-touchless-waste-management**
(public), the backend deploys from it automatically on every push to `main`
(Render service `smart-waste-backend-git`, root directory `backend`), and the
dashboard publishes to GitHub Pages via `.github/workflows/pages.yml`.

A root-level `render.yaml` (service `smart-waste-backend-git`) is included as a
Blueprint alternative for re-creating the service from scratch.

### Verify the deployment

```bash
curl https://<service-name>.onrender.com/api/health
curl -X POST https://<service-name>.onrender.com/api/readings \
  -H "Content-Type: application/json" \
  -d '{"deviceId":"ESP32-BIN-01","handDistance":15,"garbageDistance":20,"garbagePercentage":67,"lidStatus":"CLOSED","wifiConnected":true}'
curl https://<service-name>.onrender.com/api/readings/latest
```

Free instances sleep after inactivity; the first request can take ~30 s.

---

## 4. Frontend (local, portable)

```bash
cd frontend
python -m http.server 8000
```

Open <http://localhost:8000>.

- `config.js` holds `API_BASE_URL` — set it to the Render URL for production
  testing (never `localhost` there).
- To test locally against a local backend without editing `config.js`:
  <http://localhost:8000/?api=http://localhost:8080>

### Future hosting under another GitHub profile

No architectural changes needed:

1. Upload the `frontend/` folder contents to that person's GitHub Pages repo.
2. In `config.js` set `API_BASE_URL` to the Render URL (already done).
3. Optionally set `CORS_ALLOWED_ORIGINS` on Render to
   `https://<their-username>.github.io`.

Chart.js is vendored in `assets/vendor/`, so no CDN is required.

---

## 5. ESP32 firmware

1. Install libraries in Arduino IDE (Library Manager):
   - **WiFiManager** (tzapu)
   - **ESP32Servo**
   - **ArduinoJson** (v7)
2. Open `firmware/waste_management_esp32/waste_management_esp32.ino`,
   select **ESP32 Dev Module**, upload.
3. First boot: connect your phone/laptop to Wi-Fi **`WASTE-MANAGEMENT-SETUP`**,
   open **`http://192.168.4.1`**, enter your Wi-Fi credentials **and the
   Render backend URL**, save. Credentials persist across restarts.
4. Serial Monitor (115200 baud) shows Wi-Fi, lid and upload activity.
   Commands: `c` reopen the portal, `s` print status, `r` erase saved Wi-Fi.

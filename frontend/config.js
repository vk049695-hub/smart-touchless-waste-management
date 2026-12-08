/*
 * Runtime configuration for the Smart Waste dashboard.
 * This file is the single place where the backend URL lives, so the
 * dashboard can be re-hosted anywhere without code changes.
 *
 * After the Render deployment, replace API_BASE_URL with the real URL,
 * e.g. "https://smart-waste-backend-xxxx.onrender.com".
 *
 * Local testing against the local backend without changing this file:
 *   http://localhost:8000/?api=http://localhost:8080
 */
window.WMS_CONFIG = {
  API_BASE_URL: "https://smart-waste-backend-a9u8.onrender.com",
  DEVICE_ID: "ESP32-BIN-01",
  POLL_INTERVAL_MS: 3000,
  HISTORY_REFRESH_MS: 15000,
  HISTORY_HOURS: 24,
  OFFLINE_THRESHOLD_SECONDS: 30
};

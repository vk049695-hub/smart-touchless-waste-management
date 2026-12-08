/*
 * Smart Touchless Waste Management System - ESP32 Firmware
 * ---------------------------------------------------------
 * Hardware:
 *   HC-SR04 ultrasonic  TRIG -> GPIO 5, ECHO -> GPIO 18 (through voltage divider!)
 *   SG90 servo signal   -> GPIO 19   (servo powered from external 5V, common GND)
 *
 * Behaviour:
 *   - A hand within HAND_DETECT_CM opens the lid (servo -> OPEN_ANGLE).
 *   - The lid stays open while the hand is near, then closes CLOSE_DELAY_MS
 *     after the hand leaves (servo -> CLOSE_ANGLE).
 *   - While closed, the same sensor measures the garbage level every
 *     GARBAGE_INTERVAL_MS. Readings while the lid moves are ignored.
 *   - A background task uploads readings to the Spring Boot backend; the
 *     sensing/servo loop never waits for the network.
 *   - Wi-Fi credentials are provisioned through a captive portal
 *     (SSID "WASTE-MANAGEMENT-SETUP", http://192.168.4.1) and persisted in NVS.
 *
 * Required libraries (Arduino IDE Library Manager):
 *   - WiFiManager  by tzapu            (>= 2.0.17)
 *   - ESP32Servo   by Kevin Harrington (>= 3.0.5)
 *   - ArduinoJson  by Benoit Blanchon  (>= 7.0)
 *
 * Tested target: "ESP32 Dev Module" board in Arduino IDE 2.x.
 */

#include <Arduino.h>
#include <WiFi.h>
#include <WiFiManager.h>
#include <ESP32Servo.h>
#include <HTTPClient.h>
#include <WiFiClientSecure.h>
#include <ArduinoJson.h>
#include <Preferences.h>

// ---------------------------------------------------------------------------
// Configuration (change here if needed)
// ---------------------------------------------------------------------------
#define DEVICE_ID              "ESP32-BIN-01"
#define DEFAULT_BACKEND_URL    "https://smart-waste-backend-a9u8.onrender.com"
#define WIFI_SETUP_AP          "WASTE-MANAGEMENT-SETUP"

#define TRIG_PIN               5
#define ECHO_PIN               18
#define SERVO_PIN              19

#define HAND_DETECT_CM         20.0f   // distance that triggers the lid
#define HAND_RELEASE_CM        30.0f   // hysteresis: hand considered gone beyond this
#define OPEN_ANGLE             90      // servo angle when the lid is open
#define CLOSE_ANGLE            0       // servo angle when the lid is closed
#define CLOSE_DELAY_MS         3000UL  // wait this long after the hand leaves
#define REOPEN_COOLDOWN_MS     1500UL  // ignore new hands right after closing
#define HAND_CONFIRM_SAMPLES   2       // consecutive detections required to open
#define SENSOR_SETTLE_MS       2000UL  // ignore garbage readings after lid moves

#define EMPTY_DISTANCE_CM      45.0f   // sensor to bin bottom when empty
#define FULL_DISTANCE_CM       8.0f    // sensor to garbage when full
#define MIN_VALID_CM           2.0f    // closer than this = invalid (object on sensor)
#define MAX_VALID_CM           400.0f
#define GARBAGE_INTERVAL_MS    5000UL  // how often to measure garbage level

#define UPLOAD_INTERVAL_MS     10000UL // how often the network task uploads
#define UPLOAD_TIMEOUT_MS      8000

// ---------------------------------------------------------------------------
// Shared state (updated by the sensor loop, read by the network task)
// ---------------------------------------------------------------------------
struct StateSnapshot {
  float handDistanceCm;    // -1 when no hand detected
  float garbageDistanceCm;
  int garbagePercentage;
  char garbageStatus[20];
  char lidStatus[8];
  bool wifiConnected;
};

static StateSnapshot sharedState;
static SemaphoreHandle_t stateMutex;

static Servo lidServo;
static bool lidOpen = false;
static unsigned long lastHandSeenMs = 0;
static unsigned long lastCloseMs = 0;
static unsigned long lastGarbageMeasureMs = 0;
static int handConfirmCount = 0;

static String backendUrl;
static Preferences preferences;

// ---------------------------------------------------------------------------
// Utilities
// ---------------------------------------------------------------------------
static float readDistanceOnceCm() {
  digitalWrite(TRIG_PIN, LOW);
  delayMicroseconds(2);
  digitalWrite(TRIG_PIN, HIGH);
  delayMicroseconds(10);
  digitalWrite(TRIG_PIN, LOW);

  unsigned long duration = pulseIn(ECHO_PIN, HIGH, 30000UL); // 30 ms ~ 5 m
  if (duration == 0) {
    return -1.0f;
  }
  float cm = duration / 58.0f;
  return (cm < MIN_VALID_CM || cm > MAX_VALID_CM) ? -1.0f : cm;
}

// Median of several samples: removes single-sample spikes.
static float readMedianDistanceCm(int samples) {
  float values[15];
  int count = 0;
  for (int i = 0; i < samples && count < 15; i++) {
    float d = readDistanceOnceCm();
    if (d > 0) {
      values[count++] = d;
    }
    delay(8);
  }
  if (count == 0) {
    return -1.0f;
  }
  // insertion sort (small n)
  for (int i = 1; i < count; i++) {
    float key = values[i];
    int j = i - 1;
    while (j >= 0 && values[j] > key) {
      values[j + 1] = values[j];
      j--;
    }
    values[j + 1] = key;
  }
  return values[count / 2];
}

static const char* classifyGarbage(int percentage) {
  if (percentage < 10)  return "EMPTY";
  if (percentage < 25)  return "LOW";
  if (percentage < 50)  return "PARTIALLY_FILLED";
  if (percentage < 75)  return "HALF_FULL";
  if (percentage < 90)  return "ALMOST_FULL";
  return "FULL";
}

static int distanceToPercentage(float garbageDistanceCm) {
  if (garbageDistanceCm < 0) {
    return -1;
  }
  float span = EMPTY_DISTANCE_CM - FULL_DISTANCE_CM;
  float pct = ((EMPTY_DISTANCE_CM - garbageDistanceCm) / span) * 100.0f;
  if (pct < 0) pct = 0;
  if (pct > 100) pct = 100;
  return (int)(pct + 0.5f);
}

static void publishState(float handCm, float garbageCm, int percentage, bool lidIsOpen) {
  if (xSemaphoreTake(stateMutex, pdMS_TO_TICKS(50)) == pdTRUE) {
    sharedState.handDistanceCm = handCm;
    sharedState.garbageDistanceCm = garbageCm;
    sharedState.garbagePercentage = percentage;
    strncpy(sharedState.garbageStatus, classifyGarbage(percentage),
            sizeof(sharedState.garbageStatus) - 1);
    strncpy(sharedState.lidStatus, lidIsOpen ? "OPEN" : "CLOSED",
            sizeof(sharedState.lidStatus) - 1);
    sharedState.wifiConnected = (WiFi.status() == WL_CONNECTED);
    xSemaphoreGive(stateMutex);
  }
}

// ---------------------------------------------------------------------------
// Lid control
// ---------------------------------------------------------------------------
static void openLid(float handCm) {
  lidServo.write(OPEN_ANGLE);
  lidOpen = true;
  lastHandSeenMs = millis();
  Serial.printf("[LID] Hand detected at %.1f cm -> OPEN\n", handCm);
}

static void closeLid() {
  lidServo.write(CLOSE_ANGLE);
  lidOpen = false;
  lastCloseMs = millis();
  handConfirmCount = 0;
  Serial.println("[LID] Hand gone -> CLOSED");
}

// ---------------------------------------------------------------------------
// Network upload task (pinned to core 0 - never blocks the servo loop)
// ---------------------------------------------------------------------------
static void uploadReading() {
  if (WiFi.status() != WL_CONNECTED) {
    return;
  }

  StateSnapshot snapshot;
  if (xSemaphoreTake(stateMutex, pdMS_TO_TICKS(100)) != pdTRUE) {
    return;
  }
  snapshot = sharedState;
  xSemaphoreGive(stateMutex);

  JsonDocument doc;
  doc["deviceId"] = DEVICE_ID;
  if (snapshot.handDistanceCm > 0) {
    doc["handDistance"] = round(snapshot.handDistanceCm * 10) / 10.0;
  } else {
    doc["handDistance"] = nullptr;
  }
  if (snapshot.garbageDistanceCm > 0) {
    doc["garbageDistance"] = round(snapshot.garbageDistanceCm * 10) / 10.0;
  } else {
    doc["garbageDistance"] = nullptr;
  }
  doc["garbagePercentage"] = snapshot.garbagePercentage;
  doc["garbageStatus"] = snapshot.garbageStatus;
  doc["lidStatus"] = snapshot.lidStatus;
  doc["wifiConnected"] = snapshot.wifiConnected;

  String payload;
  serializeJson(doc, payload);

  String url = backendUrl + "/api/readings";
  HTTPClient http;
  http.setTimeout(UPLOAD_TIMEOUT_MS);
  http.setConnectTimeout(UPLOAD_TIMEOUT_MS);

  bool ok;
  WiFiClientSecure secureClient;
  WiFiClient plainClient;

  if (url.startsWith("https://")) {
    secureClient.setInsecure(); // Skip certificate pinning (college project; see docs)
    ok = http.begin(secureClient, url);
  } else {
    ok = http.begin(plainClient, url);
  }
  if (!ok) {
    Serial.println("[UPLOAD] Could not start HTTP request");
    return;
  }

  http.addHeader("Content-Type", "application/json");
  int statusCode = http.POST(payload);
  if (statusCode == 201) {
    Serial.printf("[UPLOAD] OK (%d) %s\n", statusCode, payload.c_str());
  } else {
    Serial.printf("[UPLOAD] Failed (%d) %s\n", statusCode, http.getString().c_str());
  }
  http.end();
}

static void networkTask(void *parameter) {
  for (;;) {
    uploadReading();
    vTaskDelay(pdMS_TO_TICKS(UPLOAD_INTERVAL_MS));
  }
}

// ---------------------------------------------------------------------------
// Wi-Fi provisioning
// ---------------------------------------------------------------------------
static WiFiManager wifiManager;

static void connectWifi() {
  WiFi.mode(WIFI_STA);
  WiFi.setAutoReconnect(true);
  WiFi.persistent(true);

  WiFiManagerParameter apiParam("apiUrl", "Backend URL (https://...)", backendUrl.c_str(), 200);
  wifiManager.addParameter(&apiParam);
  wifiManager.setConnectTimeout(15);
  wifiManager.setConfigPortalTimeout(300); // portal closes after 5 min without input
  wifiManager.setAPCallback([](WiFiManager *wm) {
    Serial.printf("[WIFI] Setup portal started. Connect to \"%s\" and open http://%s\n",
                  WIFI_SETUP_AP, WiFi.softAPIP().toString().c_str());
  });

  // Blocks while the portal is active; opens the portal when no saved
  // network is available or the saved one cannot be reached.
  bool connected = wifiManager.autoConnect(WIFI_SETUP_AP);
  if (!connected) {
    Serial.println("[WIFI] Could not connect - restarting in 10 s (portal will reopen)");
    delay(10000);
    ESP.restart();
  }

  String entered = String(apiParam.getValue());
  if (entered.length() > 8 && entered != backendUrl) {
    backendUrl = entered;
    backendUrl.trim();
    if (backendUrl.endsWith("/")) {
      backendUrl.remove(backendUrl.length() - 1);
    }
    preferences.putString("apiUrl", backendUrl);
    Serial.printf("[WIFI] Saved backend URL: %s\n", backendUrl.c_str());
  }

  Serial.printf("[WIFI] Connected to \"%s\" - IP %s\n",
                WiFi.SSID().c_str(), WiFi.localIP().toString().c_str());
}

static void handleSerialCommands() {
  if (!Serial.available()) {
    return;
  }
  char cmd = Serial.read();
  if (cmd == 'c') {
    Serial.println("[CMD] Opening Wi-Fi setup portal...");
    WiFi.disconnect(true);
    wifiManager.startConfigPortal(WIFI_SETUP_AP);
    Serial.println("[CMD] Portal closed, resuming.");
  } else if (cmd == 's') {
    Serial.printf("[STATUS] Wi-Fi: %s  Backend: %s  Garbage: %d%%  Lid: %s\n",
                  WiFi.status() == WL_CONNECTED ? "connected" : "disconnected",
                  backendUrl.c_str(), sharedState.garbagePercentage,
                  sharedState.lidStatus);
  } else if (cmd == 'r') {
    Serial.println("[CMD] Clearing saved Wi-Fi credentials and restarting...");
    wifiManager.resetSettings();
    delay(500);
    ESP.restart();
  }
}

// ---------------------------------------------------------------------------
// Setup / loop
// ---------------------------------------------------------------------------
void setup() {
  Serial.begin(115200);
  delay(200);
  Serial.println("\n=== Smart Touchless Waste Management - ESP32 ===");

  pinMode(TRIG_PIN, OUTPUT);
  pinMode(ECHO_PIN, INPUT);

  lidServo.attach(SERVO_PIN, 500, 2400);
  lidServo.write(CLOSE_ANGLE);

  preferences.begin("waste-bin", false);
  backendUrl = preferences.getString("apiUrl", DEFAULT_BACKEND_URL);

  stateMutex = xSemaphoreCreateMutex();
  sharedState.handDistanceCm = -1;
  sharedState.garbageDistanceCm = -1;
  sharedState.garbagePercentage = 0;
  strncpy(sharedState.garbageStatus, "EMPTY", sizeof(sharedState.garbageStatus));
  strncpy(sharedState.lidStatus, "CLOSED", sizeof(sharedState.lidStatus));
  sharedState.wifiConnected = false;

  connectWifi();

  // The network task runs on core 0; the sensing/servo loop stays on core 1.
  xTaskCreatePinnedToCore(networkTask, "upload", 8192, nullptr, 1, nullptr, 0);

  lastGarbageMeasureMs = millis() - GARBAGE_INTERVAL_MS;
  Serial.println("[SYS] Ready. Serial commands: c=portal, s=status, r=reset wifi");
}

void loop() {
  handleSerialCommands();

  unsigned long now = millis();
  float distance = readDistanceOnceCm();

  if (!lidOpen) {
    bool handDetected = distance > 0 && distance <= HAND_DETECT_CM;
    if (handDetected && (now - lastCloseMs) > REOPEN_COOLDOWN_MS) {
      handConfirmCount++;
      if (handConfirmCount >= HAND_CONFIRM_SAMPLES) {
        openLid(distance);
      }
    } else if (!handDetected) {
      handConfirmCount = 0;
    }

    // Garbage measurement only while the lid is closed and settled.
    bool settled = (now - lastCloseMs) > SENSOR_SETTLE_MS;
    if (settled && (now - lastGarbageMeasureMs) >= GARBAGE_INTERVAL_MS) {
      lastGarbageMeasureMs = now;
      float garbageCm = readMedianDistanceCm(9);
      int pct = distanceToPercentage(garbageCm);
      if (pct >= 0 && garbageCm > 0) {
        float handForUpload = handDetected ? distance : -1.0f;
        publishState(handForUpload, garbageCm, pct, false);
        Serial.printf("[BIN] distance=%.1f cm  level=%d%% (%s)\n",
                      garbageCm, pct, classifyGarbage(pct));
      }
    } else if (handDetected) {
      publishState(distance, sharedState.garbageDistanceCm,
                   sharedState.garbagePercentage, false);
    }
  } else {
    bool handNear = distance > 0 && distance <= HAND_RELEASE_CM;
    if (handNear) {
      lastHandSeenMs = now;
      publishState(distance, sharedState.garbageDistanceCm,
                   sharedState.garbagePercentage, true);
    } else if ((now - lastHandSeenMs) > CLOSE_DELAY_MS) {
      closeLid();
      publishState(-1, sharedState.garbageDistanceCm,
                   sharedState.garbagePercentage, false);
    }
  }

  delay(50);
}

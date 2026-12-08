# Hardware Connections

## Components

| Component | Notes |
|---|---|
| ESP32 development board | Any standard ESP32 (38-pin or 30-pin) |
| HC-SR04 ultrasonic sensor | 5 V supply, 5 V ECHO output (needs divider) |
| SG90 / compatible servo | 4.8–6 V, ~100–250 mA when moving |
| Breadboard + jumper wires | Solder-free setup |
| External regulated 5 V supply | For the servo (≥ 1 A recommended) |
| Resistors 1 kΩ + 2 kΩ | Voltage divider for the ECHO line |

## Wiring

| HC-SR04 / Servo pin | Connects to | Notes |
|---|---|---|
| HC-SR04 VCC | ESP32 **5V** (VIN) pin | |
| HC-SR04 GND | ESP32 GND | |
| HC-SR04 TRIG | ESP32 **GPIO 5** | 3.3 V logic is fine for TRIG |
| HC-SR04 ECHO | ESP32 **GPIO 18** | **through the divider below** |
| Servo signal (orange/yellow) | ESP32 **GPIO 19** | |
| Servo VCC (red) | External **5 V supply +** | Never the ESP32 3.3 V pin |
| Servo GND (brown/black) | External **5 V supply −** | **Tied to ESP32 GND** |

### ECHO voltage divider (mandatory)

The HC-SR04 outputs 5 V on ECHO; ESP32 GPIOs are not 5 V tolerant.

```
HC-SR04 ECHO ──[ R1 1 kΩ ]──┬── ESP32 GPIO 18
                            │
                         [ R2 2 kΩ ]
                            │
                           GND
```

Vout = 5 V × 2 kΩ / (1 kΩ + 2 kΩ) = **≈ 3.3 V** — safe for the ESP32.

### Servo power

- Powering the servo from the ESP32's 3.3 V pin will brown-out the board.
- Use an external 5 V supply (USB charger breakout or bench supply).
- **All grounds must be common**: ESP32 GND ↔ servo supply GND.

## Mounting the ultrasonic sensor

- Mount the HC-SR04 at the **top center** of the dustbin, facing straight down.
- Keep the sensor 3–5 cm below the lid so the lid does not echo into the sensor cone.
- The same sensor detects hands (approaching the front) and measures the garbage
  surface. Place it near the front edge so a hand over the bin is inside its cone.

## Calibration

Open `firmware/waste_management_esp32/waste_management_esp32.ino` and adjust:

| Constant | Meaning | Default |
|---|---|---|
| `EMPTY_DISTANCE_CM` | Sensor → bin bottom, with the bin empty | 45 |
| `FULL_DISTANCE_CM` | Sensor → garbage surface when "full" | 8 |
| `HAND_DETECT_CM` | Hand distance that opens the lid | 20 |
| `HAND_RELEASE_CM` | Distance beyond which the hand is "gone" (hysteresis) | 30 |
| `OPEN_ANGLE` / `CLOSE_ANGLE` | Servo angles for open / closed | 90 / 0 |
| `CLOSE_DELAY_MS` | Delay before closing after the hand leaves | 3000 |
| `GARBAGE_INTERVAL_MS` | How often the garbage level is measured | 5000 |
| `UPLOAD_INTERVAL_MS` | How often a reading is uploaded | 10000 |

To calibrate `EMPTY_DISTANCE_CM`: with the bin empty, open the Serial Monitor
(115200 baud) and note the reported `distance=` value, then set the constant.
Do the same with the bin filled to the level you consider "full" for
`FULL_DISTANCE_CM`, keeping at least 5 cm of clearance so the sensor keeps
reading.

Percentage formula (same as the backend):

```
percentage = (EMPTY_DISTANCE - measured) / (EMPTY_DISTANCE - FULL_DISTANCE) * 100
```

clamped to 0–100.

## Power checklist

- [ ] ECHO passes through the 1 kΩ / 2 kΩ divider
- [ ] Servo powered from external 5 V (never ESP32 3.3 V)
- [ ] Servo supply GND connected to ESP32 GND
- [ ] Sensor mounted vertically, away from the lid's swing path
- [ ] USB cable connected for flashing + Serial Monitor

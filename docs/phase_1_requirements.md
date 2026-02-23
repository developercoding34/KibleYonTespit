# Phase 1 — Requirements & Constraints

> **Project:** kibleyon (Kıble Yönü Tespit Uygulaması)
> **Package:** `com.dursunkatar.kibleyon`
> **Platform:** Android (Kotlin), minSdk 36, targetSdk 36

---

## 1. Functional Requirements

### FR-001 — GPS Location Acquisition

| Field | Value |
|-------|-------|
| **Priority** | Must-have |
| **Description** | The app SHALL acquire the user's geographic location (latitude, longitude) using Google Play Services Fused Location Provider. |
| **Acceptance** | A valid `Location` object with accuracy < 100 m is obtained within 10 s of granting permission. |
| **Dependencies** | `com.google.android.gms:play-services-location` |

### FR-002 — Device Azimuth via Rotation Vector Sensor

| Field | Value |
|-------|-------|
| **Priority** | Must-have |
| **Description** | The app SHALL read the device's orientation relative to magnetic north using `TYPE_ROTATION_VECTOR` sensor and compute azimuth (0°–360°). |
| **Acceptance** | Azimuth updates at ≥ 10 Hz with < 3° jitter when device is stationary on a flat surface. |
| **Dependencies** | Android Sensor API |

### FR-003 — Qibla Bearing Calculation

| Field | Value |
|-------|-------|
| **Priority** | Must-have |
| **Description** | The app SHALL calculate the great-circle initial bearing from the user's location to the Kaaba (21.4225°N, 39.8262°E). |
| **Acceptance** | For Istanbul (41.0082°N, 28.9784°E), the bearing SHALL be ≈ 152.5° ± 1°. |
| **Dependencies** | None (pure math) |

### FR-004 — Compass Needle Pointing to Qibla

| Field | Value |
|-------|-------|
| **Priority** | Must-have |
| **Description** | The app SHALL display a compass needle that continuously rotates to point toward the Qibla direction, computed as `qiblaBearing - deviceAzimuth`. |
| **Acceptance** | The needle visually points toward the physical Kaaba direction when verified against a known reference. |
| **Dependencies** | FR-002, FR-003 |

### FR-005 — Smooth Needle Animation (Low-Pass Filter)

| Field | Value |
|-------|-------|
| **Priority** | Must-have |
| **Description** | The app SHALL apply a low-pass filter (α = 0.15) to azimuth readings before rendering, producing smooth needle movement without visible jitter. |
| **Acceptance** | Needle transitions are visually smooth; no frame-to-frame jumps > 5° during steady holding. |
| **Dependencies** | FR-002 |

### FR-006 — Runtime Permission Management

| Field | Value |
|-------|-------|
| **Priority** | Must-have |
| **Description** | The app SHALL request `ACCESS_FINE_LOCATION` at runtime. If denied, the app SHALL display a rationale dialog. If permanently denied, direct user to app settings. |
| **Acceptance** | Permission flow follows Android best practices; app never crashes on denial. |
| **Dependencies** | AndroidX Activity Result API |

### FR-007 — Magnetic Calibration Warning

| Field | Value |
|-------|-------|
| **Priority** | Should-have |
| **Description** | When sensor accuracy drops to `SENSOR_STATUS_UNRELIABLE` or `SENSOR_STATUS_ACCURACY_LOW`, the app SHALL display a calibration warning instructing the user to perform a figure-8 gesture. |
| **Acceptance** | Warning appears within 1 s of accuracy drop; disappears when accuracy improves. |
| **Dependencies** | FR-002 |

### FR-008 — Qibla Angle Display (Numeric)

| Field | Value |
|-------|-------|
| **Priority** | Nice-to-have |
| **Description** | The app SHALL display the computed Qibla bearing as a numeric degree value (e.g., "152.5°") on screen alongside the compass. |
| **Acceptance** | Displayed value matches internal calculation ± 0.1°. |
| **Dependencies** | FR-003 |

---

## 2. Non-Functional Requirements

### NFR-001 — Performance

| Field | Value |
|-------|-------|
| **Constraint** | Sensor processing loop SHALL NOT block the main thread. |
| **Metric** | Frame rate ≥ 30 fps during compass animation. |
| **Strategy** | Sensor callbacks on `SENSOR_DELAY_GAME` (~20 ms); heavy math off-main if needed. |

### NFR-002 — Battery Efficiency

| Field | Value |
|-------|-------|
| **Constraint** | Sensor listeners MUST be unregistered in `onPause()` and re-registered in `onResume()`. |
| **Metric** | Zero sensor drain when app is backgrounded. |
| **Strategy** | Lifecycle-aware sensor management via `LifecycleObserver`. |

### NFR-003 — Accuracy

| Field | Value |
|-------|-------|
| **Constraint** | Qibla bearing accuracy SHALL be ≤ 1° from the mathematically correct value. |
| **Metric** | Unit tests verify known city→Kaaba bearings within tolerance. |
| **Strategy** | Use `Double` precision; Great Circle formula with `atan2`/`sin`/`cos`. |

### NFR-004 — Accessibility

| Field | Value |
|-------|-------|
| **Constraint** | Compass view SHALL have content descriptions for screen readers. |
| **Metric** | TalkBack announces "Kıble yönü X derece" on focus. |
| **Strategy** | Set `contentDescription` dynamically on each angle update. |

### NFR-005 — Testability

| Field | Value |
|-------|-------|
| **Constraint** | Business logic (calculation, filtering) MUST be unit-testable without Android framework. |
| **Metric** | ≥ 90% branch coverage on `QiblaCalculator` and filter logic. |
| **Strategy** | Pure Kotlin modules; dependency injection for sensor/location. |

### NFR-006 — Minimum SDK & Compatibility

| Field | Value |
|-------|-------|
| **Constraint** | minSdk = 36, targetSdk = 36 |
| **Metric** | App installs and runs on API 36+ devices. |
| **Strategy** | Use only API-36-stable APIs; avoid deprecated sensor APIs. |

### NFR-007 — Security

| Field | Value |
|-------|-------|
| **Constraint** | No hard-coded API keys, secrets, or environment variables in source. |
| **Metric** | Static analysis finds zero hard-coded credentials. |
| **Strategy** | Kaaba coordinates are public constants, not secrets. Location data stays on-device. |

---

## 3. Edge Cases & Error Handling

### EC-001 — Location Permission Denied

| Trigger | App Behavior |
|---------|--------------|
| User taps "Deny" on permission dialog | Show rationale explaining why location is needed for Qibla. Offer retry button. |
| User taps "Don't ask again" | Show dialog directing user to Settings → App Permissions. |
| User revokes permission while app is running | Observe permission state; show permission-required screen. |

### EC-002 — No Rotation Vector Sensor

| Trigger | App Behavior |
|---------|--------------|
| `SensorManager.getDefaultSensor(TYPE_ROTATION_VECTOR)` returns `null` | Show full-screen error: "Bu cihazda pusula sensörü bulunamadı." Disable compass UI. |

### EC-003 — GPS Unavailable / Timeout

| Trigger | App Behavior |
|---------|--------------|
| Fused Location returns `null` or times out (> 15 s) | Show "Konum alınamıyor. GPS'inizi kontrol edin." with retry button. Use last known location as fallback if available. |

### EC-004 — Location at the Kaaba

| Trigger | App Behavior |
|---------|--------------|
| User latitude/longitude ≈ Kaaba coordinates (distance < 50 m) | Display special message: "Kabe'desiniz!" Hide compass needle. |

### EC-005 — Antipodal Point

| Trigger | App Behavior |
|---------|--------------|
| User is at exact antipode of Kaaba (~21.4225°S, 140.1738°W) | Any bearing is valid. Display bearing as 0° with note. |

### EC-006 — Sensor Accuracy Degradation

| Trigger | App Behavior |
|---------|--------------|
| `onAccuracyChanged` reports `ACCURACY_LOW` or `UNRELIABLE` | Overlay calibration banner: "Pusula kalibrasyonu gerekli. Cihazınızı 8 şeklinde hareket ettirin." |

### EC-007 — Screen Rotation

| Trigger | App Behavior |
|---------|--------------|
| Device orientation changes | Lock activity to portrait mode (`screenOrientation="portrait"` in manifest) to avoid compass confusion. |

### EC-008 — Google Play Services Unavailable

| Trigger | App Behavior |
|---------|--------------|
| `GoogleApiAvailability` check fails | Show dialog prompting user to install/update Google Play Services. |

---

## 4. Acceptance Criteria

### AC-001 — End-to-End Qibla Display
- **Given** location permission is granted and GPS has a fix
- **When** the user opens the app
- **Then** a compass appears with a needle pointing toward Qibla within 5 seconds

### AC-002 — Bearing Accuracy
- **Given** the user is in Istanbul (41.0082°N, 28.9784°E)
- **When** Qibla bearing is calculated
- **Then** the result is 152.5° ± 1°

### AC-003 — Smooth Animation
- **Given** the user slowly rotates the device 360°
- **When** observing the compass needle
- **Then** the needle moves smoothly without visible jumps or stuttering

### AC-004 — Permission Denial Handling
- **Given** the user denies location permission
- **When** the denial is detected
- **Then** a rationale message is displayed with a retry option

### AC-005 — No Sensor Handling
- **Given** the device lacks a rotation vector sensor
- **When** the app starts
- **Then** an error message is shown and the compass is disabled

### AC-006 — Battery Lifecycle
- **Given** the app is sent to background
- **When** checking sensor registrations
- **Then** all sensor listeners are unregistered (verifiable via logs)

### AC-007 — Calibration Warning
- **Given** sensor accuracy drops to LOW or UNRELIABLE
- **When** the accuracy change callback fires
- **Then** a calibration banner is displayed within 1 second

### AC-008 — At-Kaaba Detection
- **Given** user location is within 50 m of the Kaaba
- **When** distance is calculated
- **Then** the app shows "Kabe'desiniz!" and hides the compass needle

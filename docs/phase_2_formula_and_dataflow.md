# Phase 2 — Qibla Formula & Data Flow Architecture

> **Project:** kibleyon
> **Package:** `com.dursunkatar.kibleyon`

---

## 1. Qibla Bearing Calculation — Great Circle Initial Bearing

### 1.1 Mathematical Foundation

The **initial bearing** (forward azimuth) from point A to point B on a sphere is computed using the **spherical law of cosines** variant:

```
Given:
  φ₁ = user latitude  (radians)
  λ₁ = user longitude (radians)
  φ₂ = Kaaba latitude  = 21.4225° = 0.37388 rad
  λ₂ = Kaaba longitude = 39.8262° = 0.69524 rad
  Δλ = λ₂ - λ₁

Formula:
  X = cos(φ₂) × sin(Δλ)
  Y = cos(φ₁) × sin(φ₂) - sin(φ₁) × cos(φ₂) × cos(Δλ)

  bearing = atan2(X, Y)

  // Convert from radians to degrees
  bearingDegrees = bearing × (180 / π)

  // Normalize to [0, 360)
  qiblaBearing = (bearingDegrees + 360) mod 360
```

### 1.2 Verification Table

| City | Lat | Lon | Expected Bearing | Notes |
|------|-----|-----|-----------------|-------|
| Istanbul, TR | 41.0082 | 28.9784 | ~152.5° | Southeast |
| New York, US | 40.7128 | -74.0060 | ~58.5° | Northeast |
| Tokyo, JP | 35.6762 | 139.6503 | ~293.0° | West-Northwest |
| Sydney, AU | -33.8688 | 151.2093 | ~277.5° | West |
| Cape Town, ZA | -33.9249 | 18.4241 | ~27.2° | North-Northeast |
| Mecca, SA | 21.4225 | 39.8262 | N/A | At Kaaba |

### 1.3 Distance to Kaaba (Haversine — for EC-004)

```
a = sin²(Δφ/2) + cos(φ₁) × cos(φ₂) × sin²(Δλ/2)
c = 2 × atan2(√a, √(1-a))
distance = R × c    where R = 6371000 m (Earth's mean radius)
```

Used only for the "at Kaaba" edge case detection (distance < 50 m).

---

## 2. Low-Pass Filter for Azimuth Smoothing

### 2.1 Formula

```
filteredValue = α × newValue + (1 - α) × previousFilteredValue

Where:
  α = smoothing factor = 0.15  (configurable, not hard-coded)
  Higher α = more responsive, less smooth
  Lower α  = smoother, more lag
```

### 2.2 Circular Angle Handling

Standard low-pass filter breaks at the 0°/360° boundary. The filter MUST handle circular wrap-around:

```
delta = newAngle - previousAngle

// Normalize delta to [-180, 180]
if delta > 180:
    delta = delta - 360
if delta < -180:
    delta = delta + 360

filteredAngle = previousAngle + α × delta

// Normalize result to [0, 360)
filteredAngle = (filteredAngle + 360) mod 360
```

### 2.3 Verification Cases

| Previous | New | α | Expected Filtered | Notes |
|----------|-----|---|-------------------|-------|
| 10° | 15° | 0.15 | 10.75° | Normal case |
| 350° | 5° | 0.15 | 352.25° | Wraps across 0° boundary |
| 5° | 350° | 0.15 | 2.75° | Wraps in reverse |
| 180° | 180° | 0.15 | 180° | No change |

---

## 3. Needle Rotation Computation

### 3.1 Formula

```
needleRotation = qiblaBearing - deviceAzimuth

// Normalize to [0, 360)
needleRotation = (needleRotation + 360) mod 360
```

The compass view rotates its Qibla indicator by `needleRotation` degrees clockwise from screen-top.

### 3.2 Visual Mapping

- `needleRotation = 0°` → Qibla is directly ahead (screen top)
- `needleRotation = 90°` → Qibla is to the right
- `needleRotation = 180°` → Qibla is behind
- `needleRotation = 270°` → Qibla is to the left

---

## 4. Data Flow Architecture

### 4.1 High-Level Pipeline

```
┌─────────────────────┐
│  Rotation Vector     │
│  Sensor (Hardware)   │
└──────────┬──────────┘
           │ SensorEvent (quaternion)
           ▼
┌─────────────────────┐
│ CompassSensorManager │
│  • getRotationMatrix │
│  • getOrientation    │
│  • azimuth (rad→deg) │
│  • low-pass filter   │
│  • accuracy tracking │
└──────────┬──────────┘
           │ filteredAzimuth: Float
           │ sensorAccuracy: Int
           ▼
┌─────────────────────┐     ┌─────────────────────┐
│  QiblaViewModel      │◄────│  LocationProvider    │
│  • combine azimuth + │     │  • Fused Location    │
│    location          │     │  • lastKnownLocation │
│  • compute qibla     │     │  • requestUpdates    │
│    bearing           │     └─────────────────────┘
│  • compute needle    │
│    rotation          │     ┌─────────────────────┐
│  • emit UI state     │────►│  QiblaCalculator     │
└──────────┬──────────┘     │  • calculateBearing  │
           │                 │  • calculateDistance │
           │ QiblaUiState    └─────────────────────┘
           ▼
┌─────────────────────┐
│  CompassView         │
│  (Custom View)       │
│  • draw compass rose │
│  • rotate needle     │
│  • animate smoothly  │
└─────────────────────┘
```

### 4.2 State Object

```
QiblaUiState:
    needleRotation: Float       // 0-360, angle for compass needle
    qiblaBearing: Float         // 0-360, absolute bearing to Kaaba
    deviceAzimuth: Float        // 0-360, current filtered azimuth
    isLocationAvailable: Boolean
    isSensorAvailable: Boolean
    needsCalibration: Boolean
    isAtKaaba: Boolean
    errorMessage: String?       // null when no error
```

### 4.3 Event Flow Timeline

```
Time ──────────────────────────────────────────────►

t=0   App starts
      ├── MainActivity.onCreate()
      ├── Check/request location permission
      └── Initialize ViewModel

t=1   Permission granted
      ├── LocationProvider.startUpdates()
      └── CompassSensorManager.start()

t=2   First location received
      ├── ViewModel receives (lat, lon)
      └── QiblaCalculator.calculateBearing(lat, lon) → qiblaBearing

t=3   Sensor events stream in (~50/sec)
      ├── CompassSensorManager filters azimuth
      ├── ViewModel computes needleRotation = qiblaBearing - azimuth
      └── Emits QiblaUiState to UI

t=4   CompassView observes state
      └── Animates needle to needleRotation

t=∞   Continuous loop of t=3 → t=4

onPause:
      ├── CompassSensorManager.stop()
      └── LocationProvider.stopUpdates()

onResume:
      ├── CompassSensorManager.start()
      └── LocationProvider.startUpdates()
```

### 4.4 Module Dependency Graph

```
MainActivity
    ├── QiblaViewModel
    │       ├── QiblaCalculator (pure, no deps)
    │       ├── CompassSensorManager (Android Sensor API)
    │       └── LocationProvider (Google Play Services)
    └── CompassView (Android Canvas API)
```

### 4.5 Threading Model

| Component | Thread | Rationale |
|-----------|--------|-----------|
| `CompassSensorManager.onSensorChanged` | Main (UI) | Android delivers sensor events on main; processing is < 1 ms |
| `QiblaCalculator.calculateBearing` | Main | Pure math, < 0.01 ms |
| `LocationProvider` callbacks | Main | FusedLocationProvider delivers on main looper |
| `CompassView.onDraw` | Main | Canvas drawing must be on UI thread |
| Low-pass filter | Main | Inline in sensor callback, trivial cost |

All operations are lightweight enough for main thread. No background threading required.

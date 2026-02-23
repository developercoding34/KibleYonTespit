# Kıble Yönü Tespit Uygulaması — Master Specification

> **Project:** kibleyon
> **Package:** `com.dursunkatar.kibleyon`
> **Platform:** Android (Kotlin), minSdk 36, targetSdk 36
> **Date:** 2026-02-23

---

## Document Index

| Phase | File | Contents |
|-------|------|----------|
| 1 | [phase_1_requirements.md](phase_1_requirements.md) | Functional requirements (FR-001–FR-008), Non-functional requirements (NFR-001–NFR-007), Edge cases (EC-001–EC-008), Acceptance criteria (AC-001–AC-008) |
| 2 | [phase_2_formula_and_dataflow.md](phase_2_formula_and_dataflow.md) | Great Circle bearing formula, Haversine distance, Low-pass filter math, Data flow architecture, State object, Threading model |
| 3 | [phase_3_pseudocode_core.md](phase_3_pseudocode_core.md) | Pseudocode + TDD anchors for: QiblaCalculator, CompassSensorManager, LocationProvider |
| 4 | [phase_4_pseudocode_ui.md](phase_4_pseudocode_ui.md) | Pseudocode + TDD anchors for: QiblaViewModel, CompassView, MainActivity, ViewModelFactory |

---

## Technology Decisions

| Concern | Decision | Rationale |
|---------|----------|-----------|
| Orientation Sensor | `TYPE_ROTATION_VECTOR` | Fuses accelerometer + gyroscope + magnetometer; most accurate azimuth |
| Location | Fused Location Provider (Google Play Services) | Battery-efficient, best accuracy trade-off |
| Smoothing | Low-pass filter (α=0.15, circular) | Simple, effective jitter reduction; handles 0°/360° wrap |
| Architecture | MVVM with StateFlow | Lifecycle-aware, testable, unidirectional data flow |
| Kaaba Coordinates | 21.4225°N, 39.8262°E | Well-known public geodetic coordinates |
| Bearing Formula | Great Circle Initial Bearing (atan2) | Standard spherical geometry; accurate for any distance |

---

## Module Map

```
com.dursunkatar.kibleyon/
├── QiblaCalculator.kt          // Pure math: bearing + distance
├── CompassSensorManager.kt     // Sensor lifecycle + low-pass filter
├── LocationProvider.kt          // Fused Location wrapper
├── QiblaViewModel.kt           // MVVM ViewModel + StateFlow
├── QiblaViewModelFactory.kt    // DI factory for ViewModel
├── CompassView.kt              // Custom View: compass drawing
└── MainActivity.kt             // Lifecycle, permissions, UI binding
```

---

## TDD Anchor Summary

| Module | Test Count | Type |
|--------|-----------|------|
| QiblaCalculator | 12 | Pure unit (JVM) |
| CompassSensorManager | 16 | Unit + mock SensorManager |
| LocationProvider | 8 | Unit + mock FusedClient |
| QiblaViewModel | 18 | Unit + mock dependencies |
| CompassView | 8 | Unit (animation math) + screenshot |
| MainActivity | 8 | Instrumented (Espresso) |
| **Total** | **70** | |

---

## Quick Reference: Key Formulas

### Qibla Bearing (Great Circle)

```
X = cos(φ_kaaba) × sin(Δλ)
Y = cos(φ_user) × sin(φ_kaaba) − sin(φ_user) × cos(φ_kaaba) × cos(Δλ)
bearing = (atan2(X, Y) × 180/π + 360) mod 360
```

### Low-Pass Filter (Circular)

```
delta = normalize_to_±180(newAngle − previousAngle)
filtered = (previousAngle + α × delta + 360) mod 360
```

### Needle Rotation

```
needleRotation = (qiblaBearing − deviceAzimuth + 360) mod 360
```

---

## Constraints & Non-Negotiables

- ❌ No hard-coded secrets, API keys, or environment variables
- ❌ No background threading (all ops are < 1 ms on main thread)
- ✅ Sensor listeners unregistered in `onPause`, re-registered in `onResume`
- ✅ All business logic unit-testable without Android framework
- ✅ Portrait orientation locked
- ✅ Graceful degradation for missing sensor/GPS/permissions

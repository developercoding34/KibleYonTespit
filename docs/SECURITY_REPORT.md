# 🔒 Security Report — kibleyon (Android / Kotlin)

**Package:** `com.dursunkatar.kibleyon`  
**Audit Date:** 2026-02-23  
**Auditor:** Security Reviewer (SPARC)  
**Scope:** Static code audit — permissions, data handling, input validation, memory safety, Android hardening, dependency hygiene  

---

## Executive Summary

The application is a privacy-respecting, offline Qibla-direction tool with **no network calls**, **no persistence of GPS data**, and **no third-party analytics**. The threat surface is very small. Six issues were identified, none critical. All issues have been **remediated** in this audit.

| Severity | Count | Status |
|----------|-------|--------|
| CRITICAL | 0 | — |
| HIGH | 1 | ✅ Fixed |
| MEDIUM | 3 | ✅ Fixed |
| LOW | 2 | ✅ Fixed |
| INFO | 3 | ℹ️ Notes only |

---

## Findings

---

### SEC-01 · Release Build Has Minification Disabled

| Field | Value |
|-------|-------|
| **Severity** | HIGH |
| **OWASP** | A05 – Security Misconfiguration |
| **CWE** | CWE-693 – Protection Mechanism Failure |
| **File** | [`app/build.gradle.kts`](../app/build.gradle.kts) |

**Description:**  
`isMinifyEnabled = false` in the `release` build type. Without R8/ProGuard, the release APK contains full class names, method signatures, and string literals. An attacker with the APK can trivially reverse-engineer business logic, identify entry points, and craft targeted attacks.

**Impact:**  
- Full reverse-engineering of release APK
- Class/method names expose internal architecture
- No dead-code elimination — larger APK surface

**Fix Applied:**  
Enabled `isMinifyEnabled = true` and `isShrinkResources = true` for the `release` build type, with an explicit `debug` block that leaves minification off for development builds.

```kotlin
// app/build.gradle.kts — after fix
release {
    isMinifyEnabled = true
    isShrinkResources = true
    proguardFiles(...)
}
debug {
    isMinifyEnabled = false
}
```

---

### SEC-02 · NaN / Infinity Not Guarded in Input Validation

| Field | Value |
|-------|-------|
| **Severity** | MEDIUM |
| **OWASP** | A03 – Injection / Improper Input Handling |
| **CWE** | CWE-20 – Improper Input Validation |
| **File** | [`app/src/main/java/com/dursunkatar/kibleyon/calculator/QiblaCalculator.kt`](../app/src/main/java/com/dursunkatar/kibleyon/calculator/QiblaCalculator.kt) |

**Description:**  
`validateCoordinates()` only checked range bounds (`lat in -90.0..90.0`). `Double.NaN` and `Double.POSITIVE_INFINITY` pass the Kotlin range check because `NaN` comparisons always return `false` and `Infinity` comparisons are mathematically consistent with IEEE 754. Downstream `sin()` / `cos()` / `atan2()` calls would return `NaN`, propagating silently through the bearing/distance calculations and producing invalid UI state.

Additionally, the original error message included the raw coordinate value (`"was $lat"`), leaking user input back into exception messages.

**Fix Applied:**

```kotlin
// QiblaCalculator.kt — validateCoordinates() after fix
private fun validateCoordinates(lat: Double, lon: Double) {
    require(!lat.isNaN() && !lat.isInfinite()) { "Latitude must be a finite number" }
    require(!lon.isNaN() && !lon.isInfinite()) { "Longitude must be a finite number" }
    require(lat in -90.0..90.0) { "Latitude out of valid range [-90, 90]" }
    require(lon in -180.0..180.0) { "Longitude out of valid range [-180, 180]" }
}
```

---

### SEC-03 · Permission Rationale Dialog Missing

| Field | Value |
|-------|-------|
| **Severity** | MEDIUM |
| **OWASP** | A07 – Identification and Authentication Failures |
| **CWE** | CWE-285 – Improper Authorization |
| **File** | [`app/src/main/java/com/dursunkatar/kibleyon/MainActivity.kt`](../app/src/main/java/com/dursunkatar/kibleyon/MainActivity.kt) |

**Description:**  
`checkAndRequestPermissions()` did not call `shouldShowRequestPermissionRationale()` before re-requesting `ACCESS_FINE_LOCATION`. Android guidelines require displaying an explanation when the user has previously denied the permission. Without this:
- The system will silently drop subsequent requests after two denials (Android 11+)
- Users are given no context for why location access is needed
- Users may permanently deny via "Don't ask again", leaving the app non-functional without an explanation path

**Fix Applied:**  
Added an `AlertDialog` shown when `shouldShowRequestPermissionRationale()` returns `true`, with strings in `strings.xml` (Turkish) explaining the purpose of location access (offline Qibla calculation only). The dialog allows the user to either grant or consciously decline.

---

### SEC-04 · Internal Exception Message Leaked to UI

| Field | Value |
|-------|-------|
| **Severity** | MEDIUM |
| **OWASP** | A09 – Security Logging and Monitoring Failures |
| **CWE** | CWE-209 – Information Exposure Through Error Messages |
| **File** | [`app/src/main/java/com/dursunkatar/kibleyon/location/LocationProvider.kt`](../app/src/main/java/com/dursunkatar/kibleyon/location/LocationProvider.kt) |

**Description:**  
In `requestSingleLocation()`, the `addOnFailureListener` forwarded `exception.message` directly to the UI listener:

```kotlin
// Before fix — leaks system-level error details
listener?.onLocationError(exception.message ?: "Konum alınamadı")
```

GMS `Task` failure exceptions can contain internal service messages, API version strings, or stack metadata that should not be surfaced to end users or appear in UI text (where they could be captured in screenshots/logs).

**Fix Applied:**  
The raw exception message is discarded; a static, sanitized Turkish error string is returned instead.

---

### SEC-05 · `android:allowBackup="true"` with Undefined Rules

| Field | Value |
|-------|-------|
| **Severity** | LOW |
| **OWASP** | A05 – Security Misconfiguration |
| **CWE** | CWE-312 – Cleartext Storage of Sensitive Information |
| **File** | [`app/src/main/AndroidManifest.xml`](../app/src/main/AndroidManifest.xml) |

**Description:**  
`android:allowBackup="true"` was set while `backup_rules.xml` and `data_extraction_rules.xml` contained only commented-out templates. Even though this app currently persists no sensitive data, enabling backup without explicit rules is a hygiene risk: future feature additions (e.g. stored preferences) could be silently backed up to Google Drive and transferred to other devices without review. Additionally, `allowBackup=true` enables `adb backup` on non-production devices, allowing extraction of the app's private data directory.

**Fix Applied:**  
Changed `android:allowBackup="false"`. The application has no data that requires cloud backup.

---

### SEC-06 · ProGuard Rules Empty

| Field | Value |
|-------|-------|
| **Severity** | LOW |
| **OWASP** | A05 – Security Misconfiguration |
| **CWE** | CWE-693 – Protection Mechanism Failure |
| **File** | [`app/proguard-rules.pro`](../app/proguard-rules.pro) |

**Description:**  
`proguard-rules.pro` contained only commented-out template boilerplate. Now that `isMinifyEnabled = true` is enabled (SEC-01), the absence of keep rules would cause R8 to strip or rename classes referenced via reflection (GMS Location, ViewModel factory, coroutines), resulting in `ClassNotFoundException` / `NoSuchMethodException` at runtime.

**Fix Applied:**  
Added targeted keep rules for:
- `com.google.android.gms.location.**` (FusedLocationProviderClient, referenced by Play Services at runtime)
- `androidx.lifecycle.ViewModel` and `ViewModelProvider.Factory` implementations
- `kotlinx.coroutines` internal dispatcher infrastructure
- `com.dursunkatar.kibleyon.model.**` data classes (used in StateFlow)
- `SourceFile`/`LineNumberTable` attributes with source-file renaming for crash-report readability

---

## Informational Notes

### INFO-01 · No Hard-Coded Secrets Found

A full grep across all Kotlin source files found zero occurrences of API keys, tokens, passwords, or hard-coded credentials. ✅

### INFO-02 · No GPS Data Persistence or Network Transmission

The full data-flow audit confirms:
- GPS coordinates are used only in-memory for bearing/distance calculation
- No `SharedPreferences`, `Room`, file I/O, or network calls reference location data
- `FusedLocationProviderClient` is used for single-shot acquisition only (`setMaxUpdates(1)`, `setDurationMillis(15_000)`)

The app is fully offline-capable and location-privacy-safe. ✅

### INFO-03 · Context Leak in `QiblaViewModelFactory` — Non-Issue

`QiblaViewModelFactory` stores a `Context` reference. This is safe because:
1. `applicationContext` (not Activity context) is passed from [`MainActivity.kt:51`](../app/src/main/java/com/dursunkatar/kibleyon/MainActivity.kt)
2. The factory is a one-shot object used only during ViewModel creation; it is not retained by the ViewModel itself
3. `QiblaViewModel` holds no `Context` reference at all

No leak risk present. ✅

---

## Memory & Lifecycle Safety Summary

| Component | Listener Cleanup | Verdict |
|-----------|-----------------|---------|
| `CompassSensorManager` | `stop()` → `unregisterListener()` | ✅ |
| `LocationProvider` | `stopUpdates()` → `removeLocationUpdates()` | ✅ |
| `QiblaViewModel` | `onCleared()` → `stopSensors()` | ✅ |
| `MainActivity` | `onPause()` → `viewModel.stopSensors()` | ✅ |
| `StateFlow` observation | `repeatOnLifecycle(STARTED)` — auto-cancelled | ✅ |

---

## Dependency Audit

| Library | Version | Status |
|---------|---------|--------|
| `androidx.core:core-ktx` | 1.17.0 | ✅ Current |
| `androidx.appcompat` | 1.7.1 | ✅ Current |
| `androidx.lifecycle-viewmodel-ktx` | 2.9.0 | ✅ Current |
| `androidx.lifecycle-runtime-ktx` | 2.9.0 | ✅ Current |
| `kotlinx-coroutines-android` | 1.10.1 | ✅ Current |
| `play-services-location` | 21.3.0 | ✅ Current |
| `com.google.android.material` | 1.13.0 | ✅ Current |
| `kotlin` | 2.1.0 | ✅ Current |
| `agp` | 9.0.1 | ✅ Current |
| `mockito-core` | 5.11.0 | ✅ Current |

No known CVEs found in declared dependency versions.

---

## Changes Made (Summary)

| File | Change |
|------|--------|
| [`app/build.gradle.kts`](../app/build.gradle.kts) | Enabled `isMinifyEnabled=true` + `isShrinkResources=true` for release |
| [`app/proguard-rules.pro`](../app/proguard-rules.pro) | Added keep rules for GMS, ViewModel, coroutines, model classes |
| [`app/src/main/AndroidManifest.xml`](../app/src/main/AndroidManifest.xml) | Set `android:allowBackup="false"` |
| [`app/src/main/java/.../calculator/QiblaCalculator.kt`](../app/src/main/java/com/dursunkatar/kibleyon/calculator/QiblaCalculator.kt) | Added NaN/Infinity guards; removed raw value from error messages |
| [`app/src/main/java/.../location/LocationProvider.kt`](../app/src/main/java/com/dursunkatar/kibleyon/location/LocationProvider.kt) | Sanitized exception message; no longer leaks `exception.message` to UI |
| [`app/src/main/java/.../MainActivity.kt`](../app/src/main/java/com/dursunkatar/kibleyon/MainActivity.kt) | Added `shouldShowRequestPermissionRationale()` check + rationale `AlertDialog` |
| [`app/src/main/res/values/strings.xml`](../app/src/main/res/values/strings.xml) | Added rationale dialog string resources |

---

## Bill of Health

```
✅ No hard-coded secrets or API keys
✅ No network transmission of location data
✅ No disk persistence of sensitive data
✅ Minimum SDK 26 — no legacy permission bypass vectors
✅ ACCESS_BACKGROUND_LOCATION NOT requested
✅ android:exported correctly set on MainActivity (launcher + MAIN/LAUNCHER)
✅ Sensor listeners unregistered on pause/stop
✅ ViewModel onCleared() cleans up all resources
✅ Location acquired single-shot only (maxUpdates=1)
✅ All dependencies current, no known CVEs
✅ R8 minification enabled for release (SEC-01 fixed)
✅ NaN/Infinity guarded in QiblaCalculator (SEC-02 fixed)
✅ Permission rationale dialog implemented (SEC-03 fixed)
✅ Exception messages sanitized before UI exposure (SEC-04 fixed)
✅ android:allowBackup=false (SEC-05 fixed)
✅ ProGuard rules populated for all reflected classes (SEC-06 fixed)
```

**Overall risk level after remediation: LOW** — The application has a minimal attack surface, handles no sensitive user data beyond ephemeral GPS coordinates, and all identified issues have been resolved.

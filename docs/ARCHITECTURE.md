# Kıble Yönü Tespit Uygulaması — Architecture Document

> **Project:** kibleyon  
> **Package:** `com.dursunkatar.kibleyon`  
> **Platform:** Android (Kotlin), minSdk 24, targetSdk 34  
> **Pattern:** MVVM + StateFlow (unidirectional data flow)  
> **Date:** 2026-02-23  

---

## Table of Contents

1. [Package Structure](#1-package-structure)
2. [Component Diagram](#2-component-diagram)
3. [Dependency Matrix](#3-dependency-matrix)
4. [Interface Definitions](#4-interface-definitions)
5. [Threading Model](#5-threading-model)
6. [Gradle Dependencies](#6-gradle-dependencies)
7. [Permissions & Feature Declarations](#7-permissions--feature-declarations)
8. [Resource Files](#8-resource-files)

---

## 1. Package Structure

```
app/src/main/java/com/dursunkatar/kibleyon/
│
├── calculator/
│   └── QiblaCalculator.kt          # Pure math: bearing (Great Circle) + distance (Haversine)
│
├── sensor/
│   └── CompassSensorManager.kt     # TYPE_ROTATION_VECTOR lifecycle, low-pass filter, accuracy
│
├── location/
│   └── LocationProvider.kt          # FusedLocationProviderClient wrapper
│
├── viewmodel/
│   ├── QiblaViewModel.kt           # MVVM ViewModel: combines sensor + location → UI state
│   └── QiblaViewModelFactory.kt    # ViewModelProvider.Factory for dependency injection
│
├── ui/
│   └── CompassView.kt              # Custom View: compass rose + animated Qibla needle
│
├── model/
│   └── QiblaUiState.kt             # Immutable data class: UI state snapshot
│
└── MainActivity.kt                  # Entry point: lifecycle, permissions, UI binding
```

### Package Responsibilities

| Package | Responsibility | Android Dependency |
|---------|---------------|-------------------|
| `calculator` | Qibla bearing & distance math | ❌ None (pure Kotlin) |
| `sensor` | Rotation vector sensor lifecycle & filtering | ✅ `android.hardware.SensorManager` |
| `location` | GPS location acquisition | ✅ Google Play Services Location |
| `viewmodel` | State management, data combination | ✅ `androidx.lifecycle.ViewModel` |
| `ui` | Compass rendering & animation | ✅ `android.view.View`, `Canvas` |
| `model` | Shared data transfer objects | ❌ None (pure Kotlin) |
| *(root)* | Activity lifecycle & permission flow | ✅ `AppCompatActivity` |

---

## 2. Component Diagram

### 2.1 Mermaid — System Component Diagram

```mermaid
graph TD
    subgraph Hardware
        HW_SENSOR["📡 Rotation Vector Sensor<br/>(TYPE_ROTATION_VECTOR)"]
        HW_GPS["📍 GPS / Network Provider"]
    end

    subgraph Android Framework
        SM["SensorManager"]
        FLC["FusedLocationProviderClient"]
    end

    subgraph "com.dursunkatar.kibleyon"
        subgraph "sensor/"
            CSM["CompassSensorManager<br/>• registerListener<br/>• low-pass filter<br/>• accuracy tracking"]
        end

        subgraph "location/"
            LP["LocationProvider<br/>• lastLocation<br/>• requestUpdates<br/>• stopUpdates"]
        end

        subgraph "calculator/"
            QC["QiblaCalculator<br/>• calculateBearing<br/>• calculateDistance<br/>• isAtKaaba"]
        end

        subgraph "viewmodel/"
            VM["QiblaViewModel<br/>• combine azimuth + location<br/>• compute needle rotation<br/>• emit QiblaUiState"]
        end

        subgraph "model/"
            STATE["QiblaUiState<br/>• needleRotation<br/>• qiblaBearing<br/>• deviceAzimuth<br/>• flags & errors"]
        end

        subgraph "ui/"
            CV["CompassView<br/>• compass rose<br/>• tick marks<br/>• Qibla needle<br/>• animation"]
        end

        MA["MainActivity<br/>• lifecycle<br/>• permissions<br/>• UI binding"]
    end

    HW_SENSOR --> SM
    HW_GPS --> FLC

    SM -->|"SensorEvent"| CSM
    FLC -->|"Location"| LP

    CSM -->|"filteredAzimuth: Float<br/>accuracy: Int"| VM
    LP -->|"lat: Double, lon: Double"| VM
    VM -->|"calls"| QC
    VM -->|"emits"| STATE
    STATE -->|"collected by"| MA
    MA -->|"updates"| CV

    MA -->|"creates & owns"| VM
    MA -->|"onResume/onPause"| CSM
    MA -->|"start/stop"| LP

    style QC fill:#e8f5e9,stroke:#4caf50,stroke-width:2px
    style STATE fill:#e8f5e9,stroke:#4caf50,stroke-width:2px
    style CSM fill:#fff3e0,stroke:#ff9800,stroke-width:2px
    style LP fill:#fff3e0,stroke:#ff9800,stroke-width:2px
    style VM fill:#e3f2fd,stroke:#2196f3,stroke-width:2px
    style CV fill:#fce4ec,stroke:#e91e63,stroke-width:2px
    style MA fill:#f3e5f5,stroke:#9c27b0,stroke-width:2px
```

**Legend:**
- 🟢 Green = Pure Kotlin (no Android deps, fully unit-testable)
- 🟠 Orange = Android sensor/location dependency
- 🔵 Blue = ViewModel layer
- 🔴 Pink = UI / View layer
- 🟣 Purple = Activity (composition root)

### 2.2 Data Flow Sequence

```mermaid
sequenceDiagram
    participant HW as Hardware Sensors
    participant CSM as CompassSensorManager
    participant LP as LocationProvider
    participant VM as QiblaViewModel
    participant QC as QiblaCalculator
    participant UI as CompassView
    participant MA as MainActivity

    MA->>VM: onCreate → create with factory
    MA->>MA: checkLocationPermission()

    rect rgb(232, 245, 233)
        Note over MA: Permission Granted
        MA->>VM: startSensors()
        VM->>CSM: start()
        CSM->>HW: registerListener(ROTATION_VECTOR)
        MA->>VM: requestLocation()
        VM->>LP: requestSingleLocation()
        LP->>HW: getLastLocation / requestUpdates
    end

    LP-->>VM: onLocationReceived(lat, lon)
    VM->>QC: calculateBearing(lat, lon)
    QC-->>VM: qiblaBearing: Double
    VM->>QC: isAtKaaba(lat, lon)
    QC-->>VM: Boolean

    loop Every ~20ms (SENSOR_DELAY_GAME)
        HW-->>CSM: SensorEvent (rotation vector)
        CSM->>CSM: getRotationMatrix → getOrientation
        CSM->>CSM: applyLowPassFilter(rawAzimuth)
        CSM-->>VM: onAzimuthChanged(filteredAzimuth)
        VM->>VM: needleRotation = (qiblaBearing - azimuth + 360) % 360
        VM-->>MA: QiblaUiState via StateFlow
        MA->>UI: setQiblaRotation(needleRotation)
        UI->>UI: animateToTarget → invalidate → onDraw
    end

    rect rgb(255, 243, 224)
        Note over MA: onPause
        MA->>VM: stopSensors()
        VM->>CSM: stop()
        CSM->>HW: unregisterListener
        MA->>VM: stopLocation()
        VM->>LP: stopUpdates()
    end
```

---

## 3. Dependency Matrix

### 3.1 Module Dependencies

| Module | Depends On | Pure? | Testability |
|--------|-----------|-------|-------------|
| `QiblaCalculator` | `kotlin.math` only | ✅ Yes | JVM unit test — no mocks |
| `QiblaUiState` | Nothing | ✅ Yes | Data class — no logic |
| `CompassSensorManager` | `android.hardware.SensorManager` | ❌ No | Unit test with mock SensorManager |
| `LocationProvider` | `FusedLocationProviderClient` | ❌ No | Unit test with mock FusedClient |
| `QiblaViewModel` | `CompassSensorManager`, `LocationProvider`, `QiblaCalculator` | ❌ No | Unit test with mock sensor/location |
| `QiblaViewModelFactory` | `CompassSensorManager`, `LocationProvider` | ❌ No | Trivial — factory only |
| `CompassView` | `android.view.View`, `Canvas` | ❌ No | Screenshot test (Paparazzi) |
| `MainActivity` | `QiblaViewModel`, `CompassView`, AndroidX Activity | ❌ No | Instrumented test (Espresso) |

### 3.2 Dependency Graph (Acyclic)

```
                    ┌──────────────┐
                    │ MainActivity │
                    └──────┬───────┘
                           │
               ┌───────────┼───────────┐
               │           │           │
               ▼           ▼           ▼
        ┌──────────┐ ┌──────────┐ ┌──────────┐
        │CompassView│ │ViewModel │ │UiState   │
        └──────────┘ └────┬─────┘ └──────────┘
                          │
              ┌───────────┼───────────┐
              │           │           │
              ▼           ▼           ▼
      ┌────────────┐ ┌─────────┐ ┌──────────────┐
      │CompassSensor│ │Location │ │QiblaCalculator│
      │  Manager    │ │Provider │ │   (pure)      │
      └────────────┘ └─────────┘ └──────────────┘
              │           │
              ▼           ▼
      ┌────────────┐ ┌─────────────────┐
      │SensorManager│ │FusedLocation    │
      │ (Android)   │ │Client (GPlay)   │
      └────────────┘ └─────────────────┘
```

**Key invariant:** No circular dependencies. Data flows downward; callbacks flow upward via listener interfaces.

---

## 4. Interface Definitions

### 4.1 `QiblaCalculator` — [`calculator/QiblaCalculator.kt`](../app/src/main/java/com/dursunkatar/kibleyon/calculator/QiblaCalculator.kt)

```kotlin
object QiblaCalculator {
    const val KAABA_LATITUDE: Double = 21.4225
    const val KAABA_LONGITUDE: Double = 39.8262
    const val EARTH_RADIUS_METERS: Double = 6_371_000.0
    const val AT_KAABA_THRESHOLD_METERS: Double = 50.0

    /** Great Circle initial bearing from user to Kaaba. Returns [0, 360). */
    fun calculateBearing(userLat: Double, userLon: Double): Double

    /** Haversine distance from user to Kaaba in meters. */
    fun calculateDistance(userLat: Double, userLon: Double): Double

    /** True if user is within 50m of the Kaaba. */
    fun isAtKaaba(userLat: Double, userLon: Double): Boolean
}
```

### 4.2 `CompassSensorManager` — [`sensor/CompassSensorManager.kt`](../app/src/main/java/com/dursunkatar/kibleyon/sensor/CompassSensorManager.kt)

```kotlin
class CompassSensorManager(
    sensorManager: SensorManager,
    smoothingFactor: Float = DEFAULT_SMOOTHING_FACTOR
) : SensorEventListener {

    companion object {
        const val DEFAULT_SMOOTHING_FACTOR: Float = 0.15f
    }

    interface Listener {
        fun onAzimuthChanged(azimuth: Float)    // [0, 360)
        fun onAccuracyChanged(accuracy: Int)
    }

    fun setListener(listener: Listener)

    /** Register sensor listener. Returns false if sensor unavailable. */
    fun start(): Boolean

    /** Unregister sensor listener and reset filter state. */
    fun stop()

    /** True if current accuracy is UNRELIABLE or LOW. */
    fun needsCalibration(): Boolean
}
```

### 4.3 `LocationProvider` — [`location/LocationProvider.kt`](../app/src/main/java/com/dursunkatar/kibleyon/location/LocationProvider.kt)

```kotlin
class LocationProvider(
    fusedClient: FusedLocationProviderClient
) {
    companion object {
        const val LOCATION_INTERVAL_MS: Long = 10_000L
        const val FASTEST_INTERVAL_MS: Long = 5_000L
        const val LOCATION_TIMEOUT_MS: Long = 15_000L
    }

    interface Listener {
        fun onLocationReceived(latitude: Double, longitude: Double)
        fun onLocationError(message: String)
    }

    fun setListener(listener: Listener)

    /** Request single location: tries lastLocation first, then fresh. */
    fun requestSingleLocation()

    /** Remove active location callback. Safe to call when idle. */
    fun stopUpdates()
}
```

### 4.4 `QiblaUiState` — [`model/QiblaUiState.kt`](../app/src/main/java/com/dursunkatar/kibleyon/model/QiblaUiState.kt)

```kotlin
data class QiblaUiState(
    val needleRotation: Float = 0f,         // [0, 360)
    val qiblaBearing: Float = 0f,           // [0, 360)
    val deviceAzimuth: Float = 0f,          // [0, 360)
    val isLocationAvailable: Boolean = false,
    val isSensorAvailable: Boolean = false,
    val needsCalibration: Boolean = false,
    val isAtKaaba: Boolean = false,
    val errorMessage: String? = null
)
```

### 4.5 `QiblaViewModel` — [`viewmodel/QiblaViewModel.kt`](../app/src/main/java/com/dursunkatar/kibleyon/viewmodel/QiblaViewModel.kt)

```kotlin
class QiblaViewModel(
    compassSensor: CompassSensorManager,
    locationProvider: LocationProvider,
    calculator: QiblaCalculator = QiblaCalculator
) : ViewModel(),
    CompassSensorManager.Listener,
    LocationProvider.Listener {

    /** Observable UI state. Collect in lifecycle-aware scope. */
    val uiState: StateFlow<QiblaUiState>

    /** Register sensor listener. Returns false if hardware missing. */
    fun startSensors(): Boolean

    /** Unregister sensor listener. */
    fun stopSensors()

    /** Trigger single GPS location request. */
    fun requestLocation()

    /** Cancel active location request. */
    fun stopLocation()
}
```

### 4.6 `QiblaViewModelFactory` — [`viewmodel/QiblaViewModelFactory.kt`](../app/src/main/java/com/dursunkatar/kibleyon/viewmodel/QiblaViewModelFactory.kt)

```kotlin
class QiblaViewModelFactory(
    private val compassSensor: CompassSensorManager,
    private val locationProvider: LocationProvider
) : ViewModelProvider.Factory {

    override fun <T : ViewModel> create(modelClass: Class<T>): T
}
```

### 4.7 `CompassView` — [`ui/CompassView.kt`](../app/src/main/java/com/dursunkatar/kibleyon/ui/CompassView.kt)

```kotlin
class CompassView(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    /** Set target Qibla needle angle [0, 360). Triggers invalidate. */
    fun setQiblaRotation(rotation: Float)

    /** Show/hide needle (hidden when at Kaaba). */
    fun setNeedleVisible(visible: Boolean)

    /** Update TalkBack content description. */
    fun updateAccessibility(qiblaBearing: Float)
}
```

### 4.8 `MainActivity` — [`MainActivity.kt`](../app/src/main/java/com/dursunkatar/kibleyon/MainActivity.kt)

```kotlin
class MainActivity : AppCompatActivity() {
    // No public API — entry point only.
    // Lifecycle: onCreate → onResume → onPause
    // Permission: ACCESS_FINE_LOCATION via ActivityResultLauncher
    // State observation: lifecycleScope + repeatOnLifecycle(STARTED)
}
```

---

## 5. Threading Model

### 5.1 Thread Assignment

| Operation | Thread | Rationale |
|-----------|--------|-----------|
| `CompassSensorManager.onSensorChanged()` | **Main** | Android delivers sensor events on main looper; processing < 1 ms |
| `applyLowPassFilter()` | **Main** | Inline in sensor callback; 2 multiplications + 1 modulo |
| `QiblaCalculator.calculateBearing()` | **Main** | Pure math with `sin`/`cos`/`atan2`; < 0.01 ms |
| `QiblaCalculator.calculateDistance()` | **Main** | Haversine formula; < 0.01 ms |
| `LocationProvider` callbacks | **Main** | FusedLocationProvider delivers on main looper |
| `QiblaViewModel` state updates | **Main** | `MutableStateFlow.update {}` is thread-safe; collectors on main |
| `CompassView.onDraw()` | **Main** | Canvas rendering must be on UI thread |
| `MainActivity` UI updates | **Main** | `StateFlow.collect {}` in `lifecycleScope` (Dispatchers.Main) |

### 5.2 Why No Background Threading

All computational operations in this application are trivially fast:

- **Sensor callback**: `getRotationMatrixFromVector` + `getOrientation` + low-pass filter ≈ **0.05 ms**
- **Bearing calculation**: 6 trig ops + 1 `atan2` ≈ **0.005 ms**
- **StateFlow update**: atomic CAS operation ≈ **0.001 ms**
- **Canvas draw**: circle + lines + path + text ≈ **1–2 ms**

**Total per frame: ~2 ms** — well within the 16.6 ms budget for 60 fps.

### 5.3 StateFlow Threading Guarantee

```
Sensor Event (Main)
    → CompassSensorManager.onSensorChanged (Main)
        → listener.onAzimuthChanged (Main)
            → ViewModel._uiState.update {} (Thread-safe, atomic)
                → MainActivity collects on Dispatchers.Main.immediate
                    → CompassView.setQiblaRotation (Main)
                        → invalidate → onDraw (Main)
```

No dispatcher switching. No coroutine context changes. Single-threaded pipeline with thread-safe state emission.

---

## 6. Gradle Dependencies

### 6.1 Version Catalog — [`gradle/libs.versions.toml`](../gradle/libs.versions.toml)

The following entries must be added to the existing version catalog:

```toml
[versions]
# Existing
agp = "8.7.3"
coreKtx = "1.15.0"
junit = "4.13.2"
junitVersion = "1.2.1"
espressoCore = "3.6.1"
appcompat = "1.7.0"
material = "1.12.0"

# New — required for kibleyon
kotlinBom = "1.9.24"
lifecycle = "2.8.7"
activity = "1.9.3"
playServicesLocation = "21.3.0"

[libraries]
# Existing
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
junit = { group = "junit", name = "junit", version.ref = "junit" }
androidx-junit = { group = "androidx.test.ext", name = "junit", version.ref = "junitVersion" }
androidx-espresso-core = { group = "androidx.test.espresso", name = "espresso-core", version.ref = "espressoCore" }
androidx-appcompat = { group = "androidx.appcompat", name = "appcompat", version.ref = "appcompat" }
material = { group = "com.google.android.material", name = "material", version.ref = "material" }

# New — required for kibleyon
kotlin-bom = { group = "org.jetbrains.kotlin", name = "kotlin-bom", version.ref = "kotlinBom" }
androidx-lifecycle-viewmodel-ktx = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-ktx", version.ref = "lifecycle" }
androidx-lifecycle-runtime-ktx = { group = "androidx.lifecycle", name = "lifecycle-runtime-ktx", version.ref = "lifecycle" }
androidx-activity-ktx = { group = "androidx.activity", name = "activity-ktx", version.ref = "activity" }
play-services-location = { group = "com.google.android.gms", name = "play-services-location", version.ref = "playServicesLocation" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlinBom" }
```

### 6.2 App Module — [`app/build.gradle.kts`](../app/build.gradle.kts)

```kotlin
dependencies {
    // BOM
    implementation(platform(libs.kotlin.bom))

    // AndroidX Core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)

    // Lifecycle (ViewModel + StateFlow collection)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    // Activity (registerForActivityResult)
    implementation(libs.androidx.activity.ktx)

    // Google Play Services Location (FusedLocationProvider)
    implementation(libs.play.services.location)

    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
```

### 6.3 Dependency Purpose Map

| Library | Purpose | Used By |
|---------|---------|---------|
| `core-ktx` | Kotlin extensions for Android core | All modules |
| `appcompat` | `AppCompatActivity`, themes | `MainActivity` |
| `material` | Material Design components | `MainActivity` layout |
| `lifecycle-viewmodel-ktx` | `ViewModel`, `viewModelScope` | `QiblaViewModel` |
| `lifecycle-runtime-ktx` | `repeatOnLifecycle`, `lifecycleScope` | `MainActivity` |
| `activity-ktx` | `registerForActivityResult` | `MainActivity` |
| `play-services-location` | `FusedLocationProviderClient` | `LocationProvider` |
| `junit` | JVM unit testing | All pure module tests |
| `espresso-core` | UI instrumented testing | `MainActivity` tests |

---

## 7. Permissions & Feature Declarations

### 7.1 AndroidManifest.xml Requirements

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">

    <!-- Permissions -->
    <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
    <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />

    <!-- Hardware features (not required — graceful degradation) -->
    <uses-feature
        android:name="android.hardware.sensor.accelerometer"
        android:required="false" />
    <uses-feature
        android:name="android.hardware.sensor.compass"
        android:required="false" />
    <uses-feature
        android:name="android.hardware.location.gps"
        android:required="false" />

    <application
        android:allowBackup="true"
        android:dataExtractionRules="@xml/data_extraction_rules"
        android:fullBackupContent="@xml/backup_rules"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:supportsRtl="true"
        android:theme="@style/Theme.KibleYon">

        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:screenOrientation="portrait"
            android:configChanges="orientation|screenSize">

            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>

    </application>
</manifest>
```

### 7.2 Permission Rationale

| Permission | Why | Runtime? |
|-----------|-----|----------|
| `ACCESS_FINE_LOCATION` | GPS coordinates for Qibla bearing calculation | ✅ Yes (API 23+) |
| `ACCESS_COARSE_LOCATION` | Required alongside FINE on API 31+ | ✅ Yes |

### 7.3 Feature Declarations

| Feature | Required | Rationale |
|---------|----------|-----------|
| `android.hardware.sensor.accelerometer` | `false` | Graceful degradation: show error if missing (EC-002) |
| `android.hardware.sensor.compass` | `false` | Graceful degradation: show error if missing (EC-002) |
| `android.hardware.location.gps` | `false` | Graceful degradation: show error if missing (EC-003) |

**Note:** All features are marked `required="false"` to maximize device compatibility. The app handles missing hardware at runtime with user-friendly error messages.

### 7.4 Activity Configuration

| Attribute | Value | Rationale |
|-----------|-------|-----------|
| `screenOrientation` | `portrait` | Prevent compass confusion on rotation (EC-007) |
| `configChanges` | `orientation\|screenSize` | Avoid unnecessary Activity recreation |
| `exported` | `true` | Launcher activity must be exported |

---

## 8. Resource Files

### 8.1 Layout Files

| File | Purpose |
|------|---------|
| `res/layout/activity_main.xml` | **Main layout** — CompassView, calibration banner, error container, degree text, at-Kaaba message |

**Layout Structure (conceptual):**

```
FrameLayout (root)
├── CompassView (id: compassView)              — Custom view, centered
├── TextView (id: qiblaDegreeText)             — Numeric bearing display
├── LinearLayout (id: calibrationBanner)       — Calibration warning
│   ├── ImageView (warning icon)
│   └── TextView (calibration message)
├── LinearLayout (id: errorContainer)          — Error display
│   ├── ImageView (error icon)
│   ├── TextView (id: errorText)
│   └── Button (id: retryButton)
└── TextView (id: atKaabaMessage)              — "Kabe'desiniz!" overlay
```

### 8.2 Drawable Resources

| File | Purpose |
|------|---------|
| `res/drawable/ic_launcher_background.xml` | Adaptive icon background (existing) |
| `res/drawable/ic_launcher_foreground.xml` | Adaptive icon foreground (existing) |
| `res/drawable/bg_calibration_banner.xml` | Yellow/amber banner background shape |
| `res/drawable/bg_error_container.xml` | Red/error banner background shape |
| `res/drawable/ic_warning.xml` | Warning icon for calibration banner |
| `res/drawable/ic_error.xml` | Error icon for error container |
| `res/drawable/ic_kaaba.xml` | Kaaba icon for needle tip (vector drawable) |

### 8.3 Values Resources

| File | Purpose |
|------|---------|
| `res/values/strings.xml` | All user-facing strings (Turkish) |
| `res/values/colors.xml` | Color palette for compass, needle, UI |
| `res/values/themes.xml` | Light theme definition |
| `res/values/dimens.xml` | Dimension constants (padding, text sizes) |
| `res/values-night/themes.xml` | Dark theme definition (existing) |

### 8.4 String Resources (Required Entries)

```xml
<resources>
    <string name="app_name">Kıble Yön</string>

    <!-- Compass -->
    <string name="qibla_degree_format">%1$.0f°</string>
    <string name="accessibility_qibla_direction">Kıble yönü %1$d derece</string>

    <!-- Calibration -->
    <string name="calibration_warning">Pusula kalibrasyonu gerekli.\nCihazınızı 8 şeklinde hareket ettirin.</string>

    <!-- Errors -->
    <string name="error_no_sensor">Bu cihazda pusula sensörü bulunamadı.</string>
    <string name="error_no_location">Konum alınamıyor. GPS\'inizi kontrol edin.</string>
    <string name="error_location_permission">Konum izni gerekli</string>
    <string name="error_gps_unavailable">GPS kullanılamıyor</string>
    <string name="error_play_services">Google Play Hizmetleri gerekli.</string>

    <!-- Permission -->
    <string name="permission_title">Konum İzni Gerekli</string>
    <string name="permission_rationale">Kıble yönünü hesaplamak için konumunuza ihtiyacımız var.</string>
    <string name="permission_settings_message">Lütfen uygulama ayarlarından konum iznini açın.</string>
    <string name="btn_grant_permission">İzin Ver</string>
    <string name="btn_settings">Ayarlar</string>
    <string name="btn_cancel">İptal</string>
    <string name="btn_retry">Tekrar Dene</string>

    <!-- At Kaaba -->
    <string name="at_kaaba_message">Kabe\'desiniz!</string>
</resources>
```

### 8.5 Color Resources (Required Entries)

```xml
<resources>
    <!-- Compass -->
    <color name="compass_ring">#FF424242</color>
    <color name="compass_tick">#FF757575</color>
    <color name="compass_north">#FFD32F2F</color>
    <color name="compass_cardinal">#FF212121</color>
    <color name="compass_center">#FF424242</color>

    <!-- Qibla Needle -->
    <color name="qibla_needle">#FF2E7D32</color>
    <color name="kaaba_icon">#FF1B5E20</color>

    <!-- UI -->
    <color name="calibration_bg">#FFFFF3E0</color>
    <color name="calibration_text">#FFE65100</color>
    <color name="error_bg">#FFFFEBEE</color>
    <color name="error_text">#FFB71C1C</color>
    <color name="at_kaaba_text">#FF1B5E20</color>
</resources>
```

### 8.6 Existing Resources (No Changes Needed)

| File | Status |
|------|--------|
| `res/mipmap-*/ic_launcher.webp` | ✅ Keep as-is |
| `res/mipmap-*/ic_launcher_round.webp` | ✅ Keep as-is |
| `res/mipmap-anydpi/ic_launcher.xml` | ✅ Keep as-is |
| `res/mipmap-anydpi/ic_launcher_round.xml` | ✅ Keep as-is |
| `res/xml/backup_rules.xml` | ✅ Keep as-is |
| `res/xml/data_extraction_rules.xml` | ✅ Keep as-is |

---

## Appendix A — Architectural Decision Records

### ADR-001: MVVM over MVP

- **Decision:** Use MVVM with `StateFlow` instead of MVP.
- **Rationale:** `StateFlow` provides lifecycle-safe, replay-on-collect state emission. Combined with `repeatOnLifecycle`, it eliminates manual view attachment/detachment. ViewModel survives configuration changes.
- **Trade-off:** Slightly more complex setup vs. direct presenter calls, but eliminates an entire class of lifecycle bugs.

### ADR-002: Listener Interfaces over Kotlin Flow for Sensor/Location

- **Decision:** Use callback listener interfaces (`CompassSensorManager.Listener`, `LocationProvider.Listener`) rather than emitting `Flow` directly from sensor/location layers.
- **Rationale:** Sensor events arrive on the main thread already. Wrapping in `callbackFlow` adds overhead and complexity without benefit. The ViewModel converts callbacks to `StateFlow` — the single reactive boundary.
- **Trade-off:** Callback-style is less "reactive" but avoids unnecessary coroutine machinery for main-thread-only operations.

### ADR-003: Single Activity Architecture

- **Decision:** Single `MainActivity` with no fragments or navigation.
- **Rationale:** The app has exactly one screen (compass). No navigation graph needed. Error/permission states are handled via visibility toggling within the same layout.
- **Trade-off:** If future screens are added, introduce Jetpack Navigation at that point.

### ADR-004: No Dependency Injection Framework

- **Decision:** Manual DI via `ViewModelFactory` instead of Hilt/Dagger.
- **Rationale:** The app has only 3 injectable dependencies. A DI framework adds build time, APK size, and learning curve for zero measurable benefit at this scale.
- **Trade-off:** If the app grows significantly, migrate to Hilt.

### ADR-005: Hardware Features Not Required

- **Decision:** All `<uses-feature>` declarations set `android:required="false"`.
- **Rationale:** Maximize Play Store device compatibility. The app checks for hardware at runtime and shows user-friendly errors (EC-002, EC-003). Blocking installation on devices without sensors would be overly restrictive.
- **Trade-off:** Users on incompatible devices can install but see an error message.

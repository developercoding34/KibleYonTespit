# Phase 3 — Pseudocode: Core Modules

> **Modules:** QiblaCalculator, CompassSensorManager, LocationProvider
> **Convention:** `// TEST:` marks TDD anchors

---

## 1. QiblaCalculator

**File:** `app/src/main/java/com/dursunkatar/kibleyon/QiblaCalculator.kt`
**Responsibility:** Pure mathematical calculations — Qibla bearing and distance to Kaaba.
**Dependencies:** None (pure Kotlin, no Android framework).

```pseudo
object QiblaCalculator:

    // Kaaba coordinates — public geographic constants (not secrets)
    constant KAABA_LATITUDE  = 21.4225   // degrees North
    constant KAABA_LONGITUDE = 39.8262   // degrees East
    constant EARTH_RADIUS_METERS = 6_371_000.0
    constant AT_KAABA_THRESHOLD_METERS = 50.0

    // TEST: calculateBearing returns ~152.5° for Istanbul (41.0082, 28.9784)
    // TEST: calculateBearing returns ~58.5° for New York (40.7128, -74.0060)
    // TEST: calculateBearing returns ~293° for Tokyo (35.6762, 139.6503)
    // TEST: calculateBearing returns ~277.5° for Sydney (-33.8688, 151.2093)
    // TEST: calculateBearing returns value in [0, 360) for any valid input
    // TEST: calculateBearing handles negative longitudes correctly
    // TEST: calculateBearing handles southern hemisphere correctly
    function calculateBearing(userLat: Double, userLon: Double) -> Double:
        φ1 = toRadians(userLat)
        λ1 = toRadians(userLon)
        φ2 = toRadians(KAABA_LATITUDE)
        λ2 = toRadians(KAABA_LONGITUDE)
        Δλ = λ2 - λ1

        X = cos(φ2) * sin(Δλ)
        Y = cos(φ1) * sin(φ2) - sin(φ1) * cos(φ2) * cos(Δλ)

        bearingRad = atan2(X, Y)
        bearingDeg = toDegrees(bearingRad)

        // Normalize to [0, 360)
        return (bearingDeg + 360) mod 360
    end function

    // TEST: calculateDistance returns 0 for Kaaba coordinates
    // TEST: calculateDistance returns ~959 km for Istanbul
    // TEST: calculateDistance returns > 0 for any non-Kaaba point
    // TEST: calculateDistance is symmetric: d(A,B) ≈ d(B,A) within tolerance
    function calculateDistance(userLat: Double, userLon: Double) -> Double:
        φ1 = toRadians(userLat)
        φ2 = toRadians(KAABA_LATITUDE)
        Δφ = toRadians(KAABA_LATITUDE - userLat)
        Δλ = toRadians(KAABA_LONGITUDE - userLon)

        a = sin(Δφ / 2)² + cos(φ1) * cos(φ2) * sin(Δλ / 2)²
        c = 2 * atan2(√a, √(1 - a))

        return EARTH_RADIUS_METERS * c
    end function

    // TEST: isAtKaaba returns true for (21.4225, 39.8262)
    // TEST: isAtKaaba returns true for (21.4226, 39.8263) — ~14m away
    // TEST: isAtKaaba returns false for Istanbul
    // TEST: isAtKaaba returns false for (21.425, 39.830) — ~450m away
    function isAtKaaba(userLat: Double, userLon: Double) -> Boolean:
        distance = calculateDistance(userLat, userLon)
        return distance < AT_KAABA_THRESHOLD_METERS
    end function

end object
```

### Test Strategy for QiblaCalculator

- **Pure unit tests** — no mocking needed.
- Parameterized tests with the verification table from Phase 2.
- Tolerance: ± 1° for bearing, ± 1 km for distance.
- Boundary: test at poles (90°, -90°), date line (±180°), equator (0°).

---

## 2. CompassSensorManager

**File:** `app/src/main/java/com/dursunkatar/kibleyon/CompassSensorManager.kt`
**Responsibility:** Manage rotation vector sensor lifecycle, compute filtered azimuth, track accuracy.
**Dependencies:** Android `SensorManager`, `SensorEventListener`.

```pseudo
class CompassSensorManager(
    private sensorManager: SensorManager,
    private smoothingFactor: Float = DEFAULT_SMOOTHING_FACTOR
):
    implements SensorEventListener

    companion:
        constant DEFAULT_SMOOTHING_FACTOR = 0.15f
        constant SENSOR_DELAY = SENSOR_DELAY_GAME  // ~20ms

    // Internal state
    private rotationMatrix = FloatArray(9)
    private orientationAngles = FloatArray(3)
    private previousAzimuth: Float? = null
    private currentAccuracy: Int = SENSOR_STATUS_ACCURACY_HIGH

    // Callback interface (or use lambda / Flow)
    interface Listener:
        function onAzimuthChanged(azimuth: Float)       // 0-360 degrees
        function onAccuracyChanged(accuracy: Int)
    end interface

    private listener: Listener? = null

    function setListener(listener: Listener):
        this.listener = listener
    end function

    // TEST: start() registers sensor listener when sensor is available
    // TEST: start() returns false when TYPE_ROTATION_VECTOR sensor is null
    // TEST: start() does not double-register if called twice
    function start() -> Boolean:
        sensor = sensorManager.getDefaultSensor(TYPE_ROTATION_VECTOR)
        if sensor == null:
            return false
        end if
        sensorManager.registerListener(this, sensor, SENSOR_DELAY)
        return true
    end function

    // TEST: stop() unregisters sensor listener
    // TEST: stop() resets previousAzimuth to null
    // TEST: stop() is safe to call even if not started
    function stop():
        sensorManager.unregisterListener(this)
        previousAzimuth = null
    end function

    // Called by Android sensor framework
    // TEST: onSensorChanged computes azimuth in [0, 360) range
    // TEST: onSensorChanged applies low-pass filter correctly
    // TEST: onSensorChanged handles 0°/360° boundary wrap-around
    // TEST: onSensorChanged notifies listener with filtered azimuth
    override function onSensorChanged(event: SensorEvent):
        if event.sensor.type != TYPE_ROTATION_VECTOR:
            return
        end if

        // Convert rotation vector to rotation matrix
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)

        // Extract orientation angles: [azimuth, pitch, roll]
        SensorManager.getOrientation(rotationMatrix, orientationAngles)

        // azimuth is orientationAngles[0] in radians [-π, π]
        rawAzimuthDeg = toDegrees(orientationAngles[0])

        // Normalize to [0, 360)
        rawAzimuthDeg = (rawAzimuthDeg + 360) mod 360

        // Apply low-pass filter
        filteredAzimuth = applyLowPassFilter(rawAzimuthDeg)

        // Store for next iteration
        previousAzimuth = filteredAzimuth

        // Notify listener
        listener?.onAzimuthChanged(filteredAzimuth)
    end function

    // TEST: onAccuracyChanged propagates accuracy to listener
    // TEST: onAccuracyChanged stores current accuracy
    override function onAccuracyChanged(sensor: Sensor, accuracy: Int):
        currentAccuracy = accuracy
        listener?.onAccuracyChanged(accuracy)
    end function

    // TEST: applyLowPassFilter returns newAngle when previousAzimuth is null (first reading)
    // TEST: applyLowPassFilter(10, 15, 0.15) → 10.75
    // TEST: applyLowPassFilter(350, 5, 0.15) → 352.25 (wraps across 0° boundary)
    // TEST: applyLowPassFilter(5, 350, 0.15) → 2.75 (wraps in reverse)
    // TEST: applyLowPassFilter(180, 180, 0.15) → 180 (no change)
    // TEST: applyLowPassFilter result is always in [0, 360)
    function applyLowPassFilter(newAngle: Float) -> Float:
        prev = previousAzimuth
        if prev == null:
            return newAngle
        end if

        delta = newAngle - prev

        // Normalize delta to [-180, 180] for circular continuity
        if delta > 180:
            delta = delta - 360
        end if
        if delta < -180:
            delta = delta + 360
        end if

        filtered = prev + smoothingFactor * delta

        // Normalize result to [0, 360)
        return (filtered + 360) mod 360
    end function

    // TEST: needsCalibration returns true when accuracy is UNRELIABLE
    // TEST: needsCalibration returns true when accuracy is ACCURACY_LOW
    // TEST: needsCalibration returns false when accuracy is ACCURACY_MEDIUM or HIGH
    function needsCalibration() -> Boolean:
        return currentAccuracy == SENSOR_STATUS_UNRELIABLE
            || currentAccuracy == SENSOR_STATUS_ACCURACY_LOW
    end function

end class
```

### Test Strategy for CompassSensorManager

- **`applyLowPassFilter`**: Extract as a pure function or companion method for direct unit testing.
- **`needsCalibration`**: Simple state test.
- **Sensor integration**: Use `ShadowSensorManager` (Robolectric) or manual mock.
- **Lifecycle**: Verify register/unregister calls via mock SensorManager.

---

## 3. LocationProvider

**File:** `app/src/main/java/com/dursunkatar/kibleyon/LocationProvider.kt`
**Responsibility:** Wrap FusedLocationProviderClient for single location fetch and updates.
**Dependencies:** Google Play Services Location API.

```pseudo
class LocationProvider(
    private fusedClient: FusedLocationProviderClient
):

    // Callback interface
    interface Listener:
        function onLocationReceived(latitude: Double, longitude: Double)
        function onLocationError(message: String)
    end interface

    private listener: Listener? = null
    private locationCallback: LocationCallback? = null

    constant LOCATION_INTERVAL_MS = 10_000L      // 10 seconds
    constant FASTEST_INTERVAL_MS  = 5_000L        // 5 seconds
    constant LOCATION_TIMEOUT_MS  = 15_000L       // 15 seconds

    function setListener(listener: Listener):
        this.listener = listener
    end function

    // TEST: requestSingleLocation calls getLastLocation first
    // TEST: requestSingleLocation falls back to requestLocationUpdates if last is null
    // TEST: requestSingleLocation notifies listener on success
    // TEST: requestSingleLocation notifies error on SecurityException
    // TEST: requestSingleLocation notifies error on timeout
    function requestSingleLocation():
        try:
            fusedClient.lastLocation
                .addOnSuccessListener { location ->
                    if location != null:
                        listener?.onLocationReceived(location.latitude, location.longitude)
                    else:
                        // No cached location, request fresh
                        requestFreshLocation()
                    end if
                }
                .addOnFailureListener { exception ->
                    listener?.onLocationError(exception.message ?: "Konum alınamadı")
                }
        catch SecurityException:
            listener?.onLocationError("Konum izni gerekli")
        end try
    end function

    // TEST: requestFreshLocation creates LocationRequest with correct intervals
    // TEST: requestFreshLocation receives location via callback
    // TEST: requestFreshLocation auto-removes callback after first result
    private function requestFreshLocation():
        request = LocationRequest.Builder(LOCATION_INTERVAL_MS)
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMinUpdateIntervalMillis(FASTEST_INTERVAL_MS)
            .setMaxUpdates(1)
            .setDurationMillis(LOCATION_TIMEOUT_MS)
            .build()

        locationCallback = object LocationCallback:
            override function onLocationResult(result: LocationResult):
                location = result.lastLocation
                if location != null:
                    listener?.onLocationReceived(location.latitude, location.longitude)
                else:
                    listener?.onLocationError("Konum alınamıyor. GPS'inizi kontrol edin.")
                end if
                // Auto-cleanup
                stopUpdates()
            end function

            override function onLocationAvailability(availability: LocationAvailability):
                if not availability.isLocationAvailable:
                    listener?.onLocationError("GPS kullanılamıyor")
                end if
            end function
        end object

        try:
            fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        catch SecurityException:
            listener?.onLocationError("Konum izni gerekli")
        end try
    end function

    // TEST: stopUpdates removes location callback
    // TEST: stopUpdates is safe to call when callback is null
    function stopUpdates():
        callback = locationCallback
        if callback != null:
            fusedClient.removeLocationUpdates(callback)
            locationCallback = null
        end if
    end function

end class
```

### Test Strategy for LocationProvider

- **Mock `FusedLocationProviderClient`** to simulate success/failure/null scenarios.
- Verify callback registration and removal.
- Test SecurityException handling.
- Integration test with Robolectric for Google Play Services shadows.

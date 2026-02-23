/**
 * CompassSensorManager.kt
 *
 * Manages the lifecycle of the Android [TYPE_ROTATION_VECTOR] sensor and converts raw
 * rotation-vector events into a smooth, filtered magnetic azimuth value.
 *
 * **Design decisions:**
 *  - Uses `TYPE_ROTATION_VECTOR` (fused accelerometer + gyroscope + magnetometer) for
 *    more stable readings than raw `TYPE_MAGNETIC_FIELD`.
 *  - Applies a circular low-pass filter that correctly handles the 0°/360° wrap-around,
 *    avoiding "flip" artefacts when the compass crosses North.
 *  - Delivers callbacks on the thread that registers the listener (Main thread), matching
 *    Android's sensor delivery guarantee.
 *
 * **Constructor parameter:**
 *  - [sensorManager] — injected `SensorManager` (makes unit testing easier with a mock).
 *  - [smoothingFactor] — low-pass filter alpha. 0 = no update, 1 = no smoothing.
 *
 * **Lifecycle:**
 * ```
 * onCreate / onResume  → setListener(…) → start()
 * onPause / onDestroy  → stop()
 * ```
 *
 * Package: com.dursunkatar.kibleyon.sensor
 */
package com.dursunkatar.kibleyon.sensor

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/**
 * Wraps [SensorManager] to provide a filtered azimuth (0–360°) and sensor accuracy.
 *
 * @param sensorManager Android [SensorManager] obtained via `getSystemService`.
 * @param smoothingFactor Low-pass filter alpha in (0, 1]. Default [DEFAULT_SMOOTHING_FACTOR].
 */
class CompassSensorManager(
    private val sensorManager: SensorManager,
    private val smoothingFactor: Float = DEFAULT_SMOOTHING_FACTOR
) : SensorEventListener {

    // ──────────────────────────────────────────────────────────────────────
    // Companion / constants
    // ──────────────────────────────────────────────────────────────────────

    companion object {
        /** Default low-pass filter alpha. Balances responsiveness vs. noise rejection. */
        const val DEFAULT_SMOOTHING_FACTOR: Float = 0.15f

        /**
         * Exposed for testing: pure circular low-pass filter with no side-effects.
         *
         * @param prev     Previous filtered angle in degrees [0, 360).
         * @param newAngle New raw angle in degrees [0, 360).
         * @param alpha    Smoothing factor in (0, 1].
         * @return Smoothed angle in degrees [0, 360).
         */
        internal fun applyCircularLowPassFilter(prev: Float, newAngle: Float, alpha: Float): Float {
            var delta = newAngle - prev
            if (delta > 180f) delta -= 360f
            if (delta < -180f) delta += 360f
            val filtered = prev + alpha * delta
            return (filtered + 360f) % 360f
        }
    }

    // ──────────────────────────────────────────────────────────────────────
    // Listener interface
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Callback interface for receiving filtered azimuth and sensor accuracy events.
     *
     * Both methods are called on the **Main thread**.
     */
    interface Listener {
        /**
         * Called each time a new filtered azimuth is computed.
         *
         * @param azimuth Filtered azimuth in degrees [0, 360).
         *                0° = North, 90° = East, 180° = South, 270° = West.
         */
        fun onAzimuthChanged(azimuth: Float)

        /**
         * Called when sensor accuracy changes.
         *
         * @param accuracy One of [SensorManager.SENSOR_STATUS_UNRELIABLE],
         *                 [SensorManager.SENSOR_STATUS_ACCURACY_LOW],
         *                 [SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM],
         *                 [SensorManager.SENSOR_STATUS_ACCURACY_HIGH].
         */
        fun onAccuracyChanged(accuracy: Int)
    }

    // ──────────────────────────────────────────────────────────────────────
    // Internal state
    // ──────────────────────────────────────────────────────────────────────

    /** Reusable 3×3 rotation matrix to avoid per-event allocation. */
    private val rotationMatrix = FloatArray(9)

    /** Reusable orientation angles array: [azimuth, pitch, roll] in radians. */
    private val orientationAngles = FloatArray(3)

    /**
     * Previous filtered azimuth used by the low-pass filter.
     * Null on first reading — causes the filter to return the raw value directly.
     */
    private var previousAzimuth: Float? = null

    /** Most recent accuracy value reported by the sensor framework. */
    private var currentAccuracy: Int = SensorManager.SENSOR_STATUS_ACCURACY_HIGH

    /** Registered callback, or null if not set. */
    private var listener: Listener? = null

    // ──────────────────────────────────────────────────────────────────────
    // Public API
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Sets the event listener.
     *
     * Call this before [start]. Safe to call multiple times — replaces the previous listener.
     *
     * @param listener Listener instance to receive azimuth and accuracy events.
     */
    fun setListener(listener: Listener) {
        this.listener = listener
    }

    /**
     * Registers the sensor listener for [Sensor.TYPE_ROTATION_VECTOR] at
     * [SensorManager.SENSOR_DELAY_GAME] (~20 ms interval).
     *
     * @return `true` if the sensor is available and registration succeeded,
     *         `false` if `TYPE_ROTATION_VECTOR` is not available on this device.
     *
     * TEST: start() registers sensor listener when sensor is available
     * TEST: start() returns false when TYPE_ROTATION_VECTOR sensor is null
     */
    fun start(): Boolean {
        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: return false
        sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        return true
    }

    /**
     * Unregisters the sensor listener and resets the filter state.
     *
     * Safe to call even if [start] was never called or the sensor was unavailable.
     *
     * TEST: stop() unregisters sensor listener
     * TEST: stop() resets previousAzimuth to null
     * TEST: stop() is safe to call even if not started
     */
    fun stop() {
        sensorManager.unregisterListener(this)
        previousAzimuth = null
    }

    /**
     * Returns `true` if the sensor currently needs calibration (accuracy is
     * [SensorManager.SENSOR_STATUS_UNRELIABLE] or [SensorManager.SENSOR_STATUS_ACCURACY_LOW]).
     *
     * The UI should display a calibration prompt (figure-8 gesture) when this is `true`.
     *
     * TEST: needsCalibration returns true when accuracy is UNRELIABLE
     * TEST: needsCalibration returns true when accuracy is ACCURACY_LOW
     * TEST: needsCalibration returns false when accuracy is ACCURACY_MEDIUM or HIGH
     */
    fun needsCalibration(): Boolean {
        return currentAccuracy == SensorManager.SENSOR_STATUS_UNRELIABLE ||
                currentAccuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW
    }

    // ──────────────────────────────────────────────────────────────────────
    // SensorEventListener overrides
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Receives raw rotation-vector events from the Android sensor framework.
     *
     * Pipeline per event:
     * 1. Guard — ignore non-rotation-vector events.
     * 2. Convert rotation vector → 3×3 rotation matrix.
     * 3. Extract orientation angles → raw azimuth in radians.
     * 4. Convert to degrees and normalise to [0, 360).
     * 5. Apply circular low-pass filter.
     * 6. Store result and notify [listener].
     *
     * TEST: onSensorChanged computes azimuth in [0, 360) range
     * TEST: onSensorChanged applies low-pass filter correctly
     * TEST: onSensorChanged handles 0°/360° boundary wrap-around
     * TEST: onSensorChanged notifies listener with filtered azimuth
     */
    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return

        // Step 2: rotation vector → rotation matrix
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)

        // Step 3: rotation matrix → orientation angles [azimuth, pitch, roll] (radians)
        SensorManager.getOrientation(rotationMatrix, orientationAngles)

        // Step 4: azimuth radians → degrees, normalise to [0, 360)
        val rawAzimuthDeg = (Math.toDegrees(orientationAngles[0].toDouble()).toFloat() + 360f) % 360f

        // Step 5: circular low-pass filter
        val filteredAzimuth = applyLowPassFilter(rawAzimuthDeg)

        // Step 6: persist and notify
        previousAzimuth = filteredAzimuth
        listener?.onAzimuthChanged(filteredAzimuth)
    }

    /**
     * Receives accuracy-change notifications from the Android sensor framework.
     *
     * Stores the new accuracy and forwards it to the listener.
     *
     * TEST: onAccuracyChanged propagates accuracy to listener
     * TEST: onAccuracyChanged stores current accuracy
     */
    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        currentAccuracy = accuracy
        listener?.onAccuracyChanged(accuracy)
    }

    // ──────────────────────────────────────────────────────────────────────
    // Private helpers
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Applies a circular low-pass filter to the new azimuth reading.
     *
     * The filter operates in the circular domain to avoid discontinuities at the
     * 0°/360° boundary (e.g. transitioning from 355° → 5° produces a small +10°
     * delta rather than a large −350° jump).
     *
     * Algorithm:
     * ```
     * delta = newAngle - previousAzimuth
     * if (delta > 180)  delta -= 360   // Normalise to [-180, +180]
     * if (delta < -180) delta += 360
     * filtered = previousAzimuth + alpha * delta
     * return (filtered + 360) % 360    // Normalise to [0, 360)
     * ```
     *
     * On the first call ([previousAzimuth] == null) the raw value is returned unchanged.
     *
     * @param newAngle Raw azimuth in degrees [0, 360).
     * @return Smoothed azimuth in degrees [0, 360).
     *
     * TEST: applyLowPassFilter returns newAngle when previousAzimuth is null (first reading)
     * TEST: applyLowPassFilter(10, 15, 0.15) → 10.75
     * TEST: applyLowPassFilter(350, 5, 0.15)  → ~352.25 (wraps across 0° boundary)
     * TEST: applyLowPassFilter(5, 350, 0.15)  → ~2.75 (wraps in reverse)
     * TEST: applyLowPassFilter(180, 180, 0.15) → 180 (no change)
     * TEST: result is always in [0, 360)
     */
    private fun applyLowPassFilter(newAngle: Float): Float {
        val prev = previousAzimuth ?: return newAngle

        var delta = newAngle - prev

        // Normalise delta to [-180, +180] for circular continuity
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f

        val filtered = prev + smoothingFactor * delta

        // Normalise result to [0, 360)
        return (filtered + 360f) % 360f
    }
}

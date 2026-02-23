/**
 * QiblaViewModel.kt
 *
 * Coordinates sensor, location, and calculator layers and exposes a single
 * [StateFlow<QiblaUiState>] for the UI to observe.
 *
 * Package: com.dursunkatar.kibleyon.viewmodel
 */
package com.dursunkatar.kibleyon.viewmodel

import androidx.lifecycle.ViewModel
import com.dursunkatar.kibleyon.calculator.QiblaCalculator
import com.dursunkatar.kibleyon.location.LocationProvider
import com.dursunkatar.kibleyon.model.QiblaUiState
import com.dursunkatar.kibleyon.sensor.CompassSensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

// Sensor accuracy constants mirrored here to avoid android.hardware.SensorManager
// dependency in pure-JVM unit tests (values are part of the Android API contract).
private const val SENSOR_STATUS_UNRELIABLE = 0
private const val SENSOR_STATUS_ACCURACY_LOW = 1

/**
 * Exposes UI state derived from sensor + location callbacks.
 *
 * @param sensorManager  Provides filtered azimuth and accuracy events.
 * @param locationProvider Provides single-shot location acquisition.
 */
class QiblaViewModel(
    private val sensorManager: CompassSensorManager,
    private val locationProvider: LocationProvider
) : ViewModel(),
    CompassSensorManager.Listener,
    LocationProvider.Listener {

    // ──────────────────────────────────────────────────────────────────────
    // State
    // ──────────────────────────────────────────────────────────────────────

    private val _uiState = MutableStateFlow(QiblaUiState())

    /** Observable UI state stream consumed by [MainActivity]. */
    val uiState: StateFlow<QiblaUiState> = _uiState.asStateFlow()

    // ──────────────────────────────────────────────────────────────────────
    // Public API
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Starts sensor and location updates. Call from [MainActivity.onResume]
     * after permissions are confirmed.
     *
     * Sets [QiblaUiState.isSensorAvailable] based on hardware presence.
     */
    fun startSensors() {
        sensorManager.setListener(this)
        locationProvider.setListener(this)

        val sensorAvailable = sensorManager.start()
        _uiState.update { it.copy(isSensorAvailable = sensorAvailable) }

        locationProvider.requestSingleLocation()
    }

    /**
     * Stops sensor and location updates. Call from [MainActivity.onPause].
     */
    fun stopSensors() {
        sensorManager.stop()
        locationProvider.stopUpdates()
    }

    /** Whether the rotation-vector sensor hardware is present and started. */
    val isSensorAvailable: Boolean
        get() = _uiState.value.isSensorAvailable

    // ──────────────────────────────────────────────────────────────────────
    // CompassSensorManager.Listener
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Called on each filtered azimuth reading. Recomputes needle and dial rotations.
     */
    override fun onAzimuthChanged(azimuth: Float) {
        _uiState.update { current ->
            val compassRotation = -azimuth
            val needleRotation = normalizeAngle(current.qiblaBearing - azimuth)
            current.copy(
                deviceAzimuth = azimuth,
                compassRotation = compassRotation,
                needleRotation = needleRotation
            )
        }
    }

    /**
     * Called when sensor accuracy changes. Updates calibration warning flag.
     */
    override fun onAccuracyChanged(accuracy: Int) {
        _uiState.update { current ->
            val needsCalibration =
                accuracy == SENSOR_STATUS_UNRELIABLE ||
                accuracy == SENSOR_STATUS_ACCURACY_LOW
            current.copy(
                accuracy = accuracy,
                needsCalibration = needsCalibration
            )
        }
    }

    // ──────────────────────────────────────────────────────────────────────
    // LocationProvider.Listener
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Called once a valid location fix is received.
     * Computes bearing, distance, and Kaaba proximity.
     */
    override fun onLocationReceived(latitude: Double, longitude: Double) {
        val bearing = QiblaCalculator.calculateBearing(latitude, longitude).toFloat()
        val distance = QiblaCalculator.calculateDistance(latitude, longitude)
        val atKaaba = QiblaCalculator.isAtKaaba(latitude, longitude)

        _uiState.update { current ->
            val needleRotation = normalizeAngle(bearing - current.deviceAzimuth)
            current.copy(
                qiblaBearing = bearing,
                distanceToKaaba = distance,
                isLocationAvailable = true,
                isAtKaaba = atKaaba,
                needleRotation = needleRotation,
                errorMessage = null
            )
        }
    }

    /**
     * Called when location acquisition fails. Surfaces the error to the UI.
     */
    override fun onLocationError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    // ──────────────────────────────────────────────────────────────────────
    // ViewModel lifecycle
    // ──────────────────────────────────────────────────────────────────────

    override fun onCleared() {
        super.onCleared()
        stopSensors()
    }

    // ──────────────────────────────────────────────────────────────────────
    // Private helpers
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Normalises any angle to the [0, 360) range.
     */
    private fun normalizeAngle(angle: Float): Float = ((angle % 360f) + 360f) % 360f
}

/**
 * QiblaUiState.kt
 *
 * Immutable snapshot of the compass UI state, emitted by [QiblaViewModel] via StateFlow.
 *
 * This is a pure Kotlin data class with zero Android dependencies.
 * All fields have sensible defaults so the initial (loading) state requires no arguments.
 *
 * Field semantics:
 *  - [compassRotation]     : Degrees to rotate the compass rose dial. Equals -azimuth so the
 *                            rose "counter-rotates" to stay aligned with true North.
 *  - [needleRotation]      : Degrees to rotate the Qibla needle from 12-o'clock position.
 *                            Computed as (qiblaBearing - deviceAzimuth + 360) % 360.
 *  - [qiblaBearing]        : Great-circle bearing from device location to the Kaaba [0, 360).
 *  - [deviceAzimuth]       : Filtered magnetic azimuth from CompassSensorManager [0, 360).
 *  - [distanceToKaaba]     : Haversine distance to the Kaaba in metres.
 *  - [isLocationAvailable] : True once a valid GPS fix has been received.
 *  - [isSensorAvailable]   : True if TYPE_ROTATION_VECTOR sensor was found and registered.
 *  - [needsCalibration]    : True when sensor accuracy is UNRELIABLE or LOW.
 *  - [isAtKaaba]           : True when the device is within the threshold distance of the Kaaba.
 *  - [accuracy]            : Raw SensorManager accuracy constant (-1 = unknown / not yet reported).
 *  - [errorMessage]        : Non-null when a recoverable error should be surfaced to the user.
 *
 * Package: com.dursunkatar.kibleyon.model
 */
package com.dursunkatar.kibleyon.model

/**
 * Immutable UI state data class for the Qibla compass screen.
 *
 * Consumed by [MainActivity] to update [CompassView] and auxiliary UI elements.
 */
data class QiblaUiState(

    /**
     * Rotation applied to the compass rose dial (negative of device azimuth).
     * Range: any real number; the view normalises internally.
     */
    val compassRotation: Float = 0f,

    /**
     * Rotation applied to the Qibla needle from the 12-o'clock position.
     * Range: [0, 360).
     */
    val needleRotation: Float = 0f,

    /**
     * Great-circle bearing from the device to the Kaaba.
     * Range: [0, 360).
     */
    val qiblaBearing: Float = 0f,

    /**
     * Filtered magnetic azimuth reported by [CompassSensorManager].
     * Range: [0, 360).
     */
    val deviceAzimuth: Float = 0f,

    /**
     * Haversine distance from the device to the Kaaba, in metres.
     */
    val distanceToKaaba: Double = 0.0,

    /**
     * True once a valid GPS/network location fix has been obtained.
     */
    val isLocationAvailable: Boolean = false,

    /**
     * True if TYPE_ROTATION_VECTOR sensor is present and the listener is registered.
     */
    val isSensorAvailable: Boolean = false,

    /**
     * True when sensor accuracy is SENSOR_STATUS_UNRELIABLE or SENSOR_STATUS_ACCURACY_LOW.
     * The UI should display a calibration prompt when this is true.
     */
    val needsCalibration: Boolean = false,

    /**
     * True when the device is within [QiblaCalculator.AT_KAABA_THRESHOLD_METERS] of the Kaaba.
     */
    val isAtKaaba: Boolean = false,

    /**
     * Raw SensorManager accuracy constant.
     * -1 = not yet reported; values mirror SensorManager.SENSOR_STATUS_* constants.
     */
    val accuracy: Int = -1,

    /**
     * Non-null error message to display to the user (permission denied, sensor unavailable, etc.).
     * Null means no error is active.
     */
    val errorMessage: String? = null
)

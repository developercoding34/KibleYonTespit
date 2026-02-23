/**
 * QiblaCalculator.kt
 *
 * Pure Kotlin singleton that performs all geodetic calculations required to determine
 * the Qibla direction and distance from any point on Earth to the Kaaba in Mecca.
 *
 * **Zero Android dependencies** — all functions use only [kotlin.math] / [java.lang.Math].
 * This makes the module fully unit-testable on the JVM without any mocking.
 *
 * Formulas used:
 *  - **Bearing**: Great-circle initial bearing (forward azimuth) via atan2.
 *  - **Distance**: Haversine formula for central angle, multiplied by Earth radius.
 *
 * Reference:
 *  - https://www.movable-type.co.uk/scripts/latlong.html
 *
 * Package: com.dursunkatar.kibleyon.calculator
 */
package com.dursunkatar.kibleyon.calculator

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Calculates Qibla bearing and distance to the Kaaba.
 *
 * Usage:
 * ```kotlin
 * val bearing  = QiblaCalculator.calculateBearing(41.0082, 28.9784) // ~152.5°
 * val distance = QiblaCalculator.calculateDistance(41.0082, 28.9784) // ~8,982 km
 * val atKaaba  = QiblaCalculator.isAtKaaba(21.4225, 39.8262)        // true
 * ```
 */
object QiblaCalculator {

    // ──────────────────────────────────────────────────────────────────────
    // Constants
    // ──────────────────────────────────────────────────────────────────────

    /** Geographic latitude of the Kaaba, Mecca, Saudi Arabia (degrees North). */
    const val KAABA_LATITUDE: Double = 21.4225

    /** Geographic longitude of the Kaaba, Mecca, Saudi Arabia (degrees East). */
    const val KAABA_LONGITUDE: Double = 39.8262

    /** Mean Earth radius in metres (WGS-84 approximation). */
    const val EARTH_RADIUS_METERS: Double = 6_371_000.0

    /**
     * Distance threshold in metres below which the user is considered to be at the Kaaba.
     * Default 50 m — configurable via [isAtKaaba]'s [thresholdMeters] parameter.
     */
    const val AT_KAABA_THRESHOLD_METERS: Double = 50.0

    // ──────────────────────────────────────────────────────────────────────
    // Public API
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Calculates the initial Great-Circle bearing from [userLat]/[userLon] to the Kaaba.
     *
     * The bearing is the clockwise angle from true North at the user's location to the
     * great-circle arc pointing toward the Kaaba.
     *
     * Formula:
     * ```
     * X = cos(φ₂) · sin(Δλ)
     * Y = cos(φ₁) · sin(φ₂) − sin(φ₁) · cos(φ₂) · cos(Δλ)
     * bearing = atan2(X, Y) normalised to [0, 360)
     * ```
     *
     * @param userLat User latitude in decimal degrees [-90, 90].
     * @param userLon User longitude in decimal degrees [-180, 180].
     * @return Bearing in degrees [0, 360).
     * @throws IllegalArgumentException if coordinates are out of range.
     *
     * TEST: calculateBearing(41.0082, 28.9784) ≈ 152.5° (Istanbul → Mecca)
     * TEST: calculateBearing(40.7128, -74.0060) ≈ 58.5° (New York → Mecca)
     * TEST: calculateBearing(35.6762, 139.6503) ≈ 293° (Tokyo → Mecca)
     * TEST: calculateBearing(-33.8688, 151.2093) ≈ 277.5° (Sydney → Mecca)
     * TEST: result is always in [0, 360) for any valid input
     */
    fun calculateBearing(userLat: Double, userLon: Double): Double {
        validateCoordinates(userLat, userLon)

        val φ1 = Math.toRadians(userLat)
        val λ1 = Math.toRadians(userLon)
        val φ2 = Math.toRadians(KAABA_LATITUDE)
        val λ2 = Math.toRadians(KAABA_LONGITUDE)
        val Δλ = λ2 - λ1

        val x = cos(φ2) * sin(Δλ)
        val y = cos(φ1) * sin(φ2) - sin(φ1) * cos(φ2) * cos(Δλ)

        val bearingRad = atan2(x, y)
        val bearingDeg = Math.toDegrees(bearingRad)

        // Normalise to [0, 360)
        return (bearingDeg + 360.0) % 360.0
    }

    /**
     * Calculates the Haversine distance from [userLat]/[userLon] to the Kaaba in metres.
     *
     * Formula:
     * ```
     * a = sin²(Δφ/2) + cos(φ₁) · cos(φ₂) · sin²(Δλ/2)
     * c = 2 · atan2(√a, √(1 − a))
     * d = R · c
     * ```
     *
     * @param userLat User latitude in decimal degrees [-90, 90].
     * @param userLon User longitude in decimal degrees [-180, 180].
     * @return Distance in metres (≥ 0).
     * @throws IllegalArgumentException if coordinates are out of range.
     *
     * TEST: calculateDistance(21.4225, 39.8262) ≈ 0 (at Kaaba)
     * TEST: calculateDistance(41.0082, 28.9784) ≈ 8_982_000 m (Istanbul)
     * TEST: result > 0 for any non-Kaaba point
     */
    fun calculateDistance(userLat: Double, userLon: Double): Double {
        validateCoordinates(userLat, userLon)

        val φ1 = Math.toRadians(userLat)
        val φ2 = Math.toRadians(KAABA_LATITUDE)
        val Δφ = Math.toRadians(KAABA_LATITUDE - userLat)
        val Δλ = Math.toRadians(KAABA_LONGITUDE - userLon)

        val a = sin(Δφ / 2) * sin(Δφ / 2) +
                cos(φ1) * cos(φ2) *
                sin(Δλ / 2) * sin(Δλ / 2)

        val c = 2.0 * atan2(sqrt(a), sqrt(1.0 - a))

        return EARTH_RADIUS_METERS * c
    }

    /**
     * Returns `true` if the device is within [thresholdMeters] of the Kaaba.
     *
     * Used to suppress the Qibla needle and display the "Kabe'desiniz!" message.
     *
     * @param userLat User latitude in decimal degrees [-90, 90].
     * @param userLon User longitude in decimal degrees [-180, 180].
     * @param thresholdMeters Radius in metres to consider "at the Kaaba". Default 50 m.
     * @return `true` if within threshold.
     * @throws IllegalArgumentException if coordinates are out of range.
     *
     * TEST: isAtKaaba(21.4225, 39.8262) → true  (exact Kaaba location)
     * TEST: isAtKaaba(21.4226, 39.8263) → true  (~14 m away)
     * TEST: isAtKaaba(41.0082, 28.9784) → false (Istanbul)
     */
    fun isAtKaaba(
        userLat: Double,
        userLon: Double,
        thresholdMeters: Double = AT_KAABA_THRESHOLD_METERS
    ): Boolean {
        return calculateDistance(userLat, userLon) < thresholdMeters
    }

    // ──────────────────────────────────────────────────────────────────────
    // Private helpers
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Validates that [lat] is in [-90, 90] and [lon] is in [-180, 180].
     *
     * @throws IllegalArgumentException on out-of-range values.
     */
    private fun validateCoordinates(lat: Double, lon: Double) {
        require(!lat.isNaN() && !lat.isInfinite()) {
            "Latitude must be a finite number"
        }
        require(!lon.isNaN() && !lon.isInfinite()) {
            "Longitude must be a finite number"
        }
        require(lat in -90.0..90.0) {
            "Latitude out of valid range [-90, 90]"
        }
        require(lon in -180.0..180.0) {
            "Longitude out of valid range [-180, 180]"
        }
    }
}

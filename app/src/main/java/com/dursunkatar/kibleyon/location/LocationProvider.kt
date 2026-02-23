/**
 * LocationProvider.kt
 *
 * A thin, lifecycle-aware wrapper around [FusedLocationProviderClient] that abstracts
 * the two-step location strategy required for fast, battery-efficient Qibla bearing:
 *
 *  1. **Try cached location** (`getLastLocation`) — instant if a recent fix exists.
 *  2. **Request fresh fix** (`requestLocationUpdates`) — used when no cached location
 *     is available, limited to a single result via `setMaxUpdates(1)`.
 *
 * The class delivers results via the [Listener] callback interface (both success and error
 * paths), keeping all callbacks on the **Main thread** (Looper.getMainLooper()).
 *
 * **Constructor:**
 *  - [fusedClient] — injected `FusedLocationProviderClient` for easier unit testing.
 *
 * **Lifecycle:**
 * ```
 * onResume  → setListener(…) → requestSingleLocation()
 * onPause   → stopUpdates()
 * ```
 *
 * **Permissions required** (must be granted before calling [requestSingleLocation]):
 *  - `ACCESS_FINE_LOCATION`
 *  - `ACCESS_COARSE_LOCATION`
 *
 * Package: com.dursunkatar.kibleyon.location
 */
package com.dursunkatar.kibleyon.location

import android.os.Looper
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.Priority

/**
 * Wraps [FusedLocationProviderClient] to provide a single-shot location acquisition strategy.
 *
 * @param fusedClient Google Play Services fused location client.
 */
class LocationProvider(
    private val fusedClient: FusedLocationProviderClient
) {

    // ──────────────────────────────────────────────────────────────────────
    // Constants
    // ──────────────────────────────────────────────────────────────────────

    companion object {
        /**
         * Interval hint for the fresh-location request (ms).
         * The OS may deliver updates faster based on other subscribers.
         */
        const val LOCATION_INTERVAL_MS: Long = 10_000L

        /** Fastest permissible interval for fresh-location updates (ms). */
        const val FASTEST_INTERVAL_MS: Long = 5_000L

        /**
         * Maximum duration to wait for a fresh fix before the request expires automatically (ms).
         * After this duration the LocationCallback is silently removed by the OS.
         */
        const val LOCATION_TIMEOUT_MS: Long = 15_000L
    }

    // ──────────────────────────────────────────────────────────────────────
    // Listener interface
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Callback interface for location results and errors.
     *
     * Both methods are called on the **Main thread**.
     */
    interface Listener {
        /**
         * Called once when a valid location has been obtained.
         *
         * @param latitude  WGS-84 latitude in decimal degrees [-90, 90].
         * @param longitude WGS-84 longitude in decimal degrees [-180, 180].
         */
        fun onLocationReceived(latitude: Double, longitude: Double)

        /**
         * Called when the location request could not be fulfilled.
         *
         * @param message Human-readable description of the error (Turkish, user-facing).
         */
        fun onLocationError(message: String)
    }

    // ──────────────────────────────────────────────────────────────────────
    // Internal state
    // ──────────────────────────────────────────────────────────────────────

    /** Registered callback, or null if not set. */
    private var listener: Listener? = null

    /**
     * Active [LocationCallback] registered with [FusedLocationProviderClient], or null when idle.
     * Held so [stopUpdates] can remove it correctly.
     */
    private var locationCallback: LocationCallback? = null

    // ──────────────────────────────────────────────────────────────────────
    // Public API
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Sets the result listener.
     *
     * Must be called before [requestSingleLocation]. Safe to replace mid-flight —
     * the new listener will receive the result when it arrives.
     *
     * @param listener Listener to receive location or error events.
     */
    fun setListener(listener: Listener) {
        this.listener = listener
    }

    /**
     * Initiates a single-shot location acquisition.
     *
     * **Strategy:**
     *  1. Calls `getLastLocation` on the fused client.
     *  2. If the cached location is non-null → delivers it immediately via [Listener.onLocationReceived].
     *  3. If null (cold start / airplane mode recovery) → falls back to [requestFreshLocation].
     *  4. On any [SecurityException] (permission not granted) → notifies [Listener.onLocationError].
     *
     * TEST: requestSingleLocation calls getLastLocation first
     * TEST: requestSingleLocation falls back to requestLocationUpdates if last is null
     * TEST: requestSingleLocation notifies listener on success
     * TEST: requestSingleLocation notifies error on SecurityException
     */
    fun requestSingleLocation() {
        try {
            fusedClient.lastLocation
                .addOnSuccessListener { location ->
                    if (location != null) {
                        listener?.onLocationReceived(location.latitude, location.longitude)
                    } else {
                        // No cached location available — request a fresh fix
                        requestFreshLocation()
                    }
                }
                .addOnFailureListener {
                    // Do NOT forward internal exception.message to the UI — it may
                    // contain system-level details or stack info (information leakage).
                    listener?.onLocationError("Konum alınamadı")
                }
        } catch (e: SecurityException) {
            listener?.onLocationError("Konum izni gerekli")
        }
    }

    /**
     * Removes the active location callback, cancelling any pending fresh-location request.
     *
     * Safe to call when no request is active (no-op if [locationCallback] is null).
     *
     * TEST: stopUpdates removes location callback
     * TEST: stopUpdates is safe to call when callback is null
     */
    fun stopUpdates() {
        val callback = locationCallback ?: return
        fusedClient.removeLocationUpdates(callback)
        locationCallback = null
    }

    // ──────────────────────────────────────────────────────────────────────
    // Private helpers
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Builds a [LocationRequest] for a single high-accuracy fix and registers a
     * [LocationCallback] that auto-cleans up after the first result.
     *
     * The request is limited to **one update** ([LocationRequest.Builder.setMaxUpdates])
     * and expires after [LOCATION_TIMEOUT_MS] if the OS cannot obtain a fix in time.
     *
     * TEST: requestFreshLocation creates LocationRequest with correct intervals
     * TEST: requestFreshLocation receives location via callback
     * TEST: requestFreshLocation auto-removes callback after first result
     */
    private fun requestFreshLocation() {
        val request = LocationRequest.Builder(LOCATION_INTERVAL_MS)
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMinUpdateIntervalMillis(FASTEST_INTERVAL_MS)
            .setMaxUpdates(1)
            .setDurationMillis(LOCATION_TIMEOUT_MS)
            .build()

        locationCallback = object : LocationCallback() {

            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation
                if (location != null) {
                    listener?.onLocationReceived(location.latitude, location.longitude)
                } else {
                    listener?.onLocationError("Konum alınamıyor. GPS'inizi kontrol edin.")
                }
                // Auto-cleanup: remove callback after first result
                stopUpdates()
            }

            override fun onLocationAvailability(availability: LocationAvailability) {
                if (!availability.isLocationAvailable) {
                    listener?.onLocationError("GPS kullanılamıyor")
                }
            }
        }

        try {
            fusedClient.requestLocationUpdates(
                request,
                locationCallback!!,
                Looper.getMainLooper()
            )
        } catch (e: SecurityException) {
            locationCallback = null
            listener?.onLocationError("Konum izni gerekli")
        }
    }
}

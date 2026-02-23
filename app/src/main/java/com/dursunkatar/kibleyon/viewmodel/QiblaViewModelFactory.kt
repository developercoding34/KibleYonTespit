/**
 * QiblaViewModelFactory.kt
 *
 * [ViewModelProvider.Factory] that assembles the dependency graph for [QiblaViewModel].
 * Keeps construction details out of [MainActivity].
 *
 * Package: com.dursunkatar.kibleyon.viewmodel
 */
package com.dursunkatar.kibleyon.viewmodel

import android.content.Context
import android.hardware.SensorManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.dursunkatar.kibleyon.location.LocationProvider
import com.dursunkatar.kibleyon.sensor.CompassSensorManager
import com.google.android.gms.location.LocationServices

/**
 * Creates [QiblaViewModel] with all required dependencies wired up.
 *
 * @param context Application or activity context used to obtain system services.
 */
class QiblaViewModelFactory(
    private val context: Context
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(QiblaViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }

        // Build Android SensorManager
        val androidSensorManager =
            context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

        // Build FusedLocationProviderClient (Google Play Services)
        val fusedLocationClient =
            LocationServices.getFusedLocationProviderClient(context)

        // Wrap into project-level abstractions
        val compassSensorManager = CompassSensorManager(androidSensorManager)
        val locationProvider = LocationProvider(fusedLocationClient)

        return QiblaViewModel(compassSensorManager, locationProvider) as T
    }
}

/**
 * MainActivity.kt
 *
 * Single-activity entry point. Responsibilities:
 *  - Bootstraps [QiblaViewModel] via [QiblaViewModelFactory].
 *  - Manages ACCESS_FINE_LOCATION runtime permission.
 *  - Observes [QiblaUiState] via StateFlow and forwards deltas to the View layer.
 *
 * Package: com.dursunkatar.kibleyon
 */
package com.dursunkatar.kibleyon

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.dursunkatar.kibleyon.databinding.ActivityMainBinding
import com.dursunkatar.kibleyon.model.QiblaUiState
import com.dursunkatar.kibleyon.viewmodel.QiblaViewModel
import com.dursunkatar.kibleyon.viewmodel.QiblaViewModelFactory
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Hosts the compass UI and drives permission / lifecycle orchestration.
 */
class MainActivity : AppCompatActivity() {

    // ──────────────────────────────────────────────────────────────────────
    // Constants
    // ──────────────────────────────────────────────────────────────────────

    companion object {
        private const val REQUEST_LOCATION_PERMISSION = 1001
    }

    // ──────────────────────────────────────────────────────────────────────
    // ViewBinding + ViewModel
    // ──────────────────────────────────────────────────────────────────────

    private lateinit var binding: ActivityMainBinding

    private val viewModel: QiblaViewModel by viewModels {
        QiblaViewModelFactory(applicationContext)
    }

    // ──────────────────────────────────────────────────────────────────────
    // Lifecycle
    // ──────────────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        checkAndRequestPermissions()
        observeUiState()
    }

    override fun onResume() {
        super.onResume()
        if (hasLocationPermission()) {
            viewModel.startSensors()
        }
    }

    override fun onPause() {
        super.onPause()
        viewModel.stopSensors()
    }

    // ──────────────────────────────────────────────────────────────────────
    // Permissions
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Checks whether ACCESS_FINE_LOCATION is granted; requests it if not.
     * Starts sensors immediately when already granted.
     */
    private fun checkAndRequestPermissions() {
        if (hasLocationPermission()) {
            viewModel.startSensors()
        } else if (ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        ) {
            // User previously denied the permission — explain why it is needed before
            // making the request again. This is required by Android best-practice and
            // avoids "permission spam" that can trigger OS-level permanent denial.
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.permission_rationale_title))
                .setMessage(getString(R.string.permission_rationale_message))
                .setPositiveButton(getString(R.string.permission_rationale_ok)) { _, _ ->
                    ActivityCompat.requestPermissions(
                        this,
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                        REQUEST_LOCATION_PERMISSION
                    )
                }
                .setNegativeButton(getString(R.string.permission_rationale_cancel)) { _, _ ->
                    binding.tvError.text = getString(R.string.error_location_permission_denied)
                    binding.tvError.visibility = View.VISIBLE
                }
                .show()
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                REQUEST_LOCATION_PERMISSION
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == REQUEST_LOCATION_PERMISSION) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                viewModel.startSensors()
            } else {
                binding.tvError.text = getString(R.string.error_location_permission_denied)
                binding.tvError.visibility = View.VISIBLE
            }
        }
    }

    // ──────────────────────────────────────────────────────────────────────
    // State observation
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Collects the UI state flow while the lifecycle is at least STARTED.
     * Cancels collection automatically when the activity goes to STOPPED.
     */
    private fun observeUiState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    updateUi(state)
                }
            }
        }
    }

    /**
     * Applies a [QiblaUiState] snapshot to all UI elements.
     */
    private fun updateUi(state: QiblaUiState) {
        // Compass rose and needle
        binding.compassView.setCompassRotation(state.compassRotation)
        binding.compassView.setNeedleRotation(state.needleRotation)
        binding.compassView.setNeedleVisible(state.isLocationAvailable && !state.isAtKaaba)

        // Loading spinner — shown while location is not yet available
        binding.progressLoading.visibility =
            if (!state.isLocationAvailable && state.errorMessage == null) View.VISIBLE
            else View.GONE

        // Qibla bearing text
        if (state.isAtKaaba) {
            binding.tvQiblaAngle.text = getString(R.string.at_kaaba_message)
        } else if (state.isLocationAvailable) {
            binding.tvQiblaAngle.text = getString(
                R.string.qibla_direction_format,
                state.qiblaBearing.toInt()
            )
        } else {
            binding.tvQiblaAngle.text = getString(R.string.waiting_for_location)
        }

        // Distance text
        if (state.isLocationAvailable && !state.isAtKaaba) {
            binding.tvDistance.text = formatDistance(state.distanceToKaaba)
            binding.tvDistance.visibility = View.VISIBLE
        } else {
            binding.tvDistance.visibility = View.GONE
        }

        // Calibration warning
        binding.tvCalibration.visibility =
            if (state.needsCalibration) View.VISIBLE else View.GONE

        // Sensor unavailable warning
        if (!state.isSensorAvailable) {
            binding.tvError.text = getString(R.string.error_sensor_unavailable)
            binding.tvError.visibility = View.VISIBLE
        } else if (state.errorMessage != null) {
            binding.tvError.text = state.errorMessage
            binding.tvError.visibility = View.VISIBLE
        } else {
            binding.tvError.visibility = View.GONE
        }
    }

    // ──────────────────────────────────────────────────────────────────────
    // Private helpers
    // ──────────────────────────────────────────────────────────────────────

    /** Returns `true` if ACCESS_FINE_LOCATION has been granted. */
    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Formats a distance in metres to a human-readable km or m string.
     *
     * @param metres Distance in metres.
     * @return Formatted string, e.g. "8 982 km" or "45 m".
     */
    private fun formatDistance(metres: Double): String {
        return if (metres >= 1_000.0) {
            val km = metres / 1_000.0
            getString(R.string.distance_km_format, String.format(Locale.getDefault(), "%.0f", km))
        } else {
            getString(R.string.distance_m_format, metres.toInt())
        }
    }
}

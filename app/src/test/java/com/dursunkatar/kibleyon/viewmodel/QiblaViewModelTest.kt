/**
 * QiblaViewModelTest.kt
 *
 * Unit tests for [QiblaViewModel] using London-School TDD.
 * Dependencies (CompassSensorManager, LocationProvider) are mocked with Mockito.
 *
 * SensorManager accuracy constants (no Android runtime needed):
 *   SENSOR_STATUS_UNRELIABLE = 0
 *   SENSOR_STATUS_ACCURACY_LOW = 1
 *   SENSOR_STATUS_ACCURACY_MEDIUM = 2
 *   SENSOR_STATUS_ACCURACY_HIGH = 3
 */
package com.dursunkatar.kibleyon.viewmodel

import com.dursunkatar.kibleyon.location.LocationProvider
import com.dursunkatar.kibleyon.sensor.CompassSensorManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock

@OptIn(ExperimentalCoroutinesApi::class)
class QiblaViewModelTest {

    // ──────────────────────────────────────────────────────────────────────
    // Test doubles
    // ──────────────────────────────────────────────────────────────────────

    private lateinit var mockSensorManager: CompassSensorManager
    private lateinit var mockLocationProvider: LocationProvider
    private lateinit var viewModel: QiblaViewModel

    private val testDispatcher = UnconfinedTestDispatcher()

    // ──────────────────────────────────────────────────────────────────────
    // Setup / Teardown
    // ──────────────────────────────────────────────────────────────────────

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        mockSensorManager = mock()
        mockLocationProvider = mock()
        viewModel = QiblaViewModel(mockSensorManager, mockLocationProvider)
    }

    @After
    fun teardown() {
        Dispatchers.resetMain()
    }

    // ──────────────────────────────────────────────────────────────────────
    // Initial state
    // ──────────────────────────────────────────────────────────────────────

    @Test
    fun `initial uiState has correct defaults`() {
        val state = viewModel.uiState.value
        assertFalse("isLocationAvailable başlangıçta false olmalı", state.isLocationAvailable)
        assertFalse("isSensorAvailable başlangıçta false olmalı", state.isSensorAvailable)
        assertEquals("qiblaBearing başlangıçta 0 olmalı", 0f, state.qiblaBearing)
        assertEquals("compassRotation başlangıçta 0 olmalı", 0f, state.compassRotation)
        assertEquals("needleRotation başlangıçta 0 olmalı", 0f, state.needleRotation)
        assertFalse("needsCalibration başlangıçta false olmalı", state.needsCalibration)
        assertFalse("isAtKaaba başlangıçta false olmalı", state.isAtKaaba)
    }

    // ──────────────────────────────────────────────────────────────────────
    // onAzimuthChanged
    // ──────────────────────────────────────────────────────────────────────

    @Test
    fun `onAzimuthChanged updates compassRotation to negative azimuth`() {
        viewModel.onAzimuthChanged(90f)
        val state = viewModel.uiState.value
        assertEquals("compassRotation = -azimuth olmalı", -90f, state.compassRotation)
    }

    @Test
    fun `onAzimuthChanged with bearing updates needleRotation correctly`() {
        // Önce location ile bearing ayarla
        viewModel.onLocationReceived(41.0082, 28.9784) // İstanbul → bearing ~152°
        val bearing = viewModel.uiState.value.qiblaBearing

        // Sonra azimuth değiştir
        viewModel.onAzimuthChanged(90f)
        val state = viewModel.uiState.value

        // needleRotation = normalize(bearing - azimuth) = normalize(~152 - 90) = ~62
        val expected = ((bearing - 90f) % 360f + 360f) % 360f
        assertEquals(
            "needleRotation = normalize(bearing - azimuth) olmalı",
            expected,
            state.needleRotation,
            1.0f
        )
    }

    @Test
    fun `onAzimuthChanged normalizes needleRotation to 0-360 range`() {
        // bearing=10, azimuth=350 → needleRotation = normalize(10 - 350) = normalize(-340) = 20
        // Önce location ile bearing ~10 olan bir konum belirleyelim
        // Bu testi farklı yaklaşalım: doğrudan normalize hesaplamasını test edelim
        viewModel.onLocationReceived(
            QiblaViewModelTestHelper.LAT_NEAR_NORTH,
            QiblaViewModelTestHelper.LON_NEAR_NORTH
        )
        viewModel.onAzimuthChanged(350f)
        val needleRotation = viewModel.uiState.value.needleRotation
        assertTrue(
            "needleRotation [0, 360) aralığında olmalı, ama $needleRotation döndü",
            needleRotation >= 0f && needleRotation < 360f
        )
    }

    // ──────────────────────────────────────────────────────────────────────
    // onAccuracyChanged
    // ──────────────────────────────────────────────────────────────────────

    @Test
    fun `low accuracy sets needsCalibration true`() {
        // SENSOR_STATUS_ACCURACY_LOW = 1
        viewModel.onAccuracyChanged(1)
        assertTrue(
            "Düşük doğruluk needsCalibration=true yapmalı",
            viewModel.uiState.value.needsCalibration
        )
    }

    @Test
    fun `unreliable accuracy sets needsCalibration true`() {
        // SENSOR_STATUS_UNRELIABLE = 0
        viewModel.onAccuracyChanged(0)
        assertTrue(
            "UNRELIABLE doğruluk needsCalibration=true yapmalı",
            viewModel.uiState.value.needsCalibration
        )
    }

    @Test
    fun `high accuracy sets needsCalibration false`() {
        // Önce low ayarla, sonra high
        viewModel.onAccuracyChanged(1)
        // SENSOR_STATUS_ACCURACY_HIGH = 3
        viewModel.onAccuracyChanged(3)
        assertFalse(
            "Yüksek doğruluk needsCalibration=false yapmalı",
            viewModel.uiState.value.needsCalibration
        )
    }

    // ──────────────────────────────────────────────────────────────────────
    // onLocationReceived
    // ──────────────────────────────────────────────────────────────────────

    @Test
    fun `onLocationReceived updates qiblaBearing`() {
        viewModel.onLocationReceived(41.0082, 28.9784) // İstanbul
        val bearing = viewModel.uiState.value.qiblaBearing
        // İstanbul → Kabe ~152°, ±5° tolerans
        assertEquals("İstanbul'dan Kabe yönü ~152° olmalı", 152f, bearing, 5f)
    }

    @Test
    fun `onLocationReceived sets isLocationAvailable true`() {
        viewModel.onLocationReceived(41.0082, 28.9784)
        assertTrue(
            "Konum alındıktan sonra isLocationAvailable=true olmalı",
            viewModel.uiState.value.isLocationAvailable
        )
    }

    @Test
    fun `onLocationReceived at kaaba sets isAtKaaba true`() {
        viewModel.onLocationReceived(21.4225, 39.8262) // Tam Kabe koordinatları
        assertTrue(
            "Kabe konumunda isAtKaaba=true olmalı",
            viewModel.uiState.value.isAtKaaba
        )
    }

    @Test
    fun `onLocationReceived clears errorMessage`() {
        // Önce hata mesajı ayarla
        viewModel.onLocationError("Test hatası")
        // Sonra konum al
        viewModel.onLocationReceived(41.0082, 28.9784)
        val errorMessage = viewModel.uiState.value.errorMessage
        assertTrue(
            "Konum alındıktan sonra errorMessage null olmalı",
            errorMessage == null
        )
    }

    // ──────────────────────────────────────────────────────────────────────
    // onLocationError
    // ──────────────────────────────────────────────────────────────────────

    @Test
    fun `onLocationError sets errorMessage`() {
        val errorText = "Konum izni gerekli"
        viewModel.onLocationError(errorText)
        val state = viewModel.uiState.value
        assertNotNull("errorMessage null olmamalı", state.errorMessage)
        assertEquals("Hata mesajı doğru ayarlanmalı", errorText, state.errorMessage)
    }
}

/**
 * Test helper object: sabit koordinatlar for edge-case tests.
 */
internal object QiblaViewModelTestHelper {
    // Kuzey'e bakan (bearing ~0° döndürecek) bir konum bulunamaz, ama
    // normalize testleri için herhangi bir koordinat kullanılabilir.
    const val LAT_NEAR_NORTH = 21.4225   // Kabe enlem
    const val LON_NEAR_NORTH = 39.8200   // Kabe'nin biraz batısı → bearing ~90° civarı
}

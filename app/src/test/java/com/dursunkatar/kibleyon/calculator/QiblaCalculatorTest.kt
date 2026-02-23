/**
 * QiblaCalculatorTest.kt
 *
 * Unit tests for [QiblaCalculator] — pure JVM, zero Android dependencies.
 * Follows London-School TDD: tests written before implementation.
 *
 * Tolerances:
 *  - Bearing: ±5.0 degrees
 *  - Distance: ±50_000 metres (50 km)
 */
package com.dursunkatar.kibleyon.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QiblaCalculatorTest {

    // ──────────────────────────────────────────────────────────────────────
    // calculateBearing
    // ──────────────────────────────────────────────────────────────────────

    @Test
    fun `istanbul to kaaba bearing is approximately 150 degrees`() {
        // İstanbul: 41.0082, 28.9784 → Kabe yönü ~152°
        val bearing = QiblaCalculator.calculateBearing(41.0082, 28.9784)
        assertEquals(150.0, bearing, 5.0)
    }

    @Test
    fun `london to kaaba bearing is approximately 119 degrees`() {
        // Londra: 51.5074, -0.1278 → ~119°
        val bearing = QiblaCalculator.calculateBearing(51.5074, -0.1278)
        assertEquals(119.0, bearing, 5.0)
    }

    @Test
    fun `new york to kaaba bearing is approximately 59 degrees`() {
        // New York: 40.7128, -74.0060 → ~58.5°
        val bearing = QiblaCalculator.calculateBearing(40.7128, -74.0060)
        assertEquals(59.0, bearing, 5.0)
    }

    @Test
    fun `at kaaba location returns near zero or valid bearing`() {
        // Kabe koordinatlarından bearing 0'a yakın olmalı (normalize edilmiş)
        val bearing = QiblaCalculator.calculateBearing(
            QiblaCalculator.KAABA_LATITUDE,
            QiblaCalculator.KAABA_LONGITUDE
        )
        // Aynı noktadan bearing matematiksel olarak 0 döner
        assertTrue(
            "Kabe konumundan bearing [0,360) aralığında olmalı, ama $bearing döndü",
            bearing in 0.0..360.0
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid latitude throws IllegalArgumentException`() {
        QiblaCalculator.calculateBearing(91.0, 28.9784)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid longitude throws IllegalArgumentException`() {
        QiblaCalculator.calculateBearing(41.0082, 181.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative invalid latitude throws IllegalArgumentException`() {
        QiblaCalculator.calculateBearing(-91.0, 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative invalid longitude throws IllegalArgumentException`() {
        QiblaCalculator.calculateBearing(0.0, -181.0)
    }

    @Test
    fun `bearing result is always between 0 and 360`() {
        val testCoordinates = listOf(
            Pair(41.0082, 28.9784),   // İstanbul
            Pair(51.5074, -0.1278),    // Londra
            Pair(40.7128, -74.0060),   // New York
            Pair(35.6762, 139.6503),   // Tokyo
            Pair(-33.8688, 151.2093),  // Sidney
            Pair(55.7558, 37.6173),    // Moskova
            Pair(-23.5505, -46.6333),  // São Paulo
        )
        for ((lat, lon) in testCoordinates) {
            val bearing = QiblaCalculator.calculateBearing(lat, lon)
            assertTrue(
                "Bearing $bearing için ($lat, $lon) [0, 360) aralığında olmalı",
                bearing >= 0.0 && bearing < 360.0
            )
        }
    }

    // ──────────────────────────────────────────────────────────────────────
    // calculateDistance
    // ──────────────────────────────────────────────────────────────────────

    @Test
    fun `istanbul to kaaba distance is approximately 2413 km`() {
        // İstanbul → Kabe ~2413 km = 2_413_000 metre (haversine gerçek değer)
        val distanceMeters = QiblaCalculator.calculateDistance(41.0082, 28.9784)
        assertEquals(2_413_000.0, distanceMeters, 100_000.0)
    }

    @Test
    fun `distance at kaaba is near zero`() {
        // Kabe koordinatları → mesafe sıfıra yakın (< 100 metre)
        val distance = QiblaCalculator.calculateDistance(
            QiblaCalculator.KAABA_LATITUDE,
            QiblaCalculator.KAABA_LONGITUDE
        )
        assertTrue("Kabe'den mesafe < 100m olmalı, ama $distance m döndü", distance < 100.0)
    }

    @Test
    fun `distance is always positive`() {
        val testCoordinates = listOf(
            Pair(41.0082, 28.9784),
            Pair(51.5074, -0.1278),
            Pair(40.7128, -74.0060),
            Pair(0.0, 0.0),
        )
        for ((lat, lon) in testCoordinates) {
            val distance = QiblaCalculator.calculateDistance(lat, lon)
            assertTrue("Mesafe ($lat, $lon) için negatif olmamalı: $distance", distance >= 0.0)
        }
    }

    // ──────────────────────────────────────────────────────────────────────
    // isAtKaaba
    // ──────────────────────────────────────────────────────────────────────

    @Test
    fun `exact kaaba coordinates returns true`() {
        assertTrue(
            QiblaCalculator.isAtKaaba(
                QiblaCalculator.KAABA_LATITUDE,
                QiblaCalculator.KAABA_LONGITUDE
            )
        )
    }

    @Test
    fun `istanbul returns false for isAtKaaba`() {
        assertFalse(QiblaCalculator.isAtKaaba(41.0082, 28.9784))
    }

    @Test
    fun `coordinates within 500m threshold returns true`() {
        // ~14 metre uzakta bir nokta (Kabe'ye çok yakın)
        assertTrue(
            QiblaCalculator.isAtKaaba(
                QiblaCalculator.KAABA_LATITUDE + 0.0001,  // ~11 metre kuzey
                QiblaCalculator.KAABA_LONGITUDE,
                thresholdMeters = 500.0
            )
        )
    }

    @Test
    fun `coordinates at 501m returns false with 500m threshold`() {
        // ~556 metre uzakta bir nokta (500m eşiğinin dışında)
        // 0.005 derece enlem ≈ 556 metre
        assertFalse(
            QiblaCalculator.isAtKaaba(
                QiblaCalculator.KAABA_LATITUDE + 0.005,
                QiblaCalculator.KAABA_LONGITUDE,
                thresholdMeters = 500.0
            )
        )
    }
}

/**
 * CompassSensorManagerTest.kt
 *
 * Unit tests for the circular low-pass filter logic in [CompassSensorManager].
 * Tests use the companion-object helper [CompassSensorManager.applyCircularLowPassFilter]
 * which has no Android dependencies, making it fully JVM-testable.
 *
 * Alpha used in production: [CompassSensorManager.DEFAULT_SMOOTHING_FACTOR] = 0.15f
 */
package com.dursunkatar.kibleyon.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompassSensorManagerTest {

    private val alpha = CompassSensorManager.DEFAULT_SMOOTHING_FACTOR // 0.15f
    private val delta = 0.5f  // degree tolerance for floating-point assertions

    // ──────────────────────────────────────────────────────────────────────
    // Low-pass filter logic
    // ──────────────────────────────────────────────────────────────────────

    @Test
    fun `low pass filter smooths azimuth correctly`() {
        // alpha=0.15, prev=0, new=60 → result = 0 + 0.15*(60-0) = 9.0
        val result = CompassSensorManager.applyCircularLowPassFilter(
            prev = 0f,
            newAngle = 60f,
            alpha = alpha
        )
        assertEquals("Filtre sonucu ≈9.0 olmalı", 9.0f, result, delta)
    }

    @Test
    fun `low pass filter handles 0-360 wrap going clockwise`() {
        // current=350, new=10 →
        // delta = 10 - 350 = -340 → normalize: -340 + 360 = +20
        // filtered = 350 + 0.15 * 20 = 350 + 3 = 353
        // normalized to [0,360): 353
        val result = CompassSensorManager.applyCircularLowPassFilter(
            prev = 350f,
            newAngle = 10f,
            alpha = alpha
        )
        // Should be ~353, NOT ~185 (which would happen without circular handling)
        assertEquals(
            "Saat yönünde 350→10 geçişinde filtre ~353 döndürmeli",
            353.0f,
            result,
            delta
        )
        // Also verify it did NOT take the "wrong" path across the circle
        assertTrue(
            "Filtre 180°'den büyük bir sıçrama yapmamalı (yanlış yön), sonuç: $result",
            result > 340f || result < 20f
        )
    }

    @Test
    fun `low pass filter handles 0-360 wrap going counterclockwise`() {
        // current=10, new=350 →
        // delta = 350 - 10 = +340 → normalize: 340 - 360 = -20
        // filtered = 10 + 0.15 * (-20) = 10 - 3 = 7
        // normalized to [0,360): 7
        val result = CompassSensorManager.applyCircularLowPassFilter(
            prev = 10f,
            newAngle = 350f,
            alpha = alpha
        )
        // Should be ~7, NOT ~195 (without circular handling)
        assertEquals(
            "Saat tersine 10→350 geçişinde filtre ~7 döndürmeli",
            7.0f,
            result,
            delta
        )
        assertTrue(
            "Filtre 180°'den büyük sıçrama yapmamalı, sonuç: $result",
            result < 20f || result > 340f
        )
    }

    @Test
    fun `azimuth result is always normalized to 0-360`() {
        val testCases = listOf(
            Triple(0f, 359f, alpha),
            Triple(359f, 1f, alpha),
            Triple(180f, 0f, alpha),
            Triple(0f, 180f, alpha),
            Triple(270f, 90f, alpha),
            Triple(90f, 270f, alpha),
        )
        for ((prev, newAngle, a) in testCases) {
            val result = CompassSensorManager.applyCircularLowPassFilter(prev, newAngle, a)
            assertTrue(
                "Sonuç [0, 360) aralığında olmalı, prev=$prev new=$newAngle → $result",
                result >= 0f && result < 360f
            )
        }
    }

    @Test
    fun `filter with alpha 1 returns new angle directly`() {
        // alpha=1.0 → no smoothing, should return newAngle (or very close to it)
        val result = CompassSensorManager.applyCircularLowPassFilter(
            prev = 100f,
            newAngle = 200f,
            alpha = 1.0f
        )
        assertEquals("alpha=1 filtre newAngle'ı doğrudan döndürmeli", 200f, result, delta)
    }

    @Test
    fun `filter with same prev and new returns same angle`() {
        // delta=0 → filtered = prev + 0.15 * 0 = prev
        val angle = 135f
        val result = CompassSensorManager.applyCircularLowPassFilter(
            prev = angle,
            newAngle = angle,
            alpha = alpha
        )
        assertEquals("Aynı açıdan filtre aynı açıyı döndürmeli", angle, result, delta)
    }
}

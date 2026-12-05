package com.example

import com.example.domain.ConsentState
import com.example.domain.LocationPrecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsentTransitionTest {

    @Test
    fun `disabling location turns off continuous mode and resets precision to approximate`() {
        val initial = ConsentState(
            locationEnabled = true,
            locationPrecision = LocationPrecision.PRECISE,
            continuousLocationEnabled = true,
        )
        val next = initial.withLocation(false)
        assertFalse(next.locationEnabled)
        assertFalse(next.continuousLocationEnabled)
        assertEquals(LocationPrecision.APPROXIMATE, next.locationPrecision)
    }

    @Test
    fun `pausing collection stops continuous location and reports zero active categories`() {
        val active = ConsentState(
            deviceHealthEnabled = true,
            locationEnabled = true,
            continuousLocationEnabled = true,
            securityEventsEnabled = true,
        )
        val paused = active.withPaused(true)
        assertTrue(paused.collectionPaused)
        assertFalse(paused.continuousLocationEnabled)
        assertTrue(paused.enabledCategoryLabels().isEmpty())
    }

    @Test
    fun `continuous location cannot be enabled while location is disabled or collection is paused`() {
        val withoutLocation = ConsentState(locationEnabled = false).withContinuousLocation(true)
        assertFalse(withoutLocation.continuousLocationEnabled)

        val whilePaused = ConsentState(locationEnabled = true, collectionPaused = true)
            .withContinuousLocation(true)
        assertFalse(whilePaused.continuousLocationEnabled)
    }

    @Test
    fun `resuming collection restores previously enabled non-continuous categories`() {
        val paused = ConsentState(
            deviceHealthEnabled = true,
            locationEnabled = true,
            securityEventsEnabled = true,
            collectionPaused = true,
        )
        val resumed = paused.withPaused(false)
        assertFalse(resumed.collectionPaused)
        assertEquals(3, resumed.enabledCategoryLabels().size)
    }
}

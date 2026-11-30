package com.rikodev.motion

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RikoMotionEngineTest {
    @Test fun elasticClock_clampsFrameHitches() {
        val clock = RikoElasticClock(120f)
        val dt = clock.tick(0.25f) // simulated 250ms stall
        assertTrue("dt must be clamped <= 1.5x cadence", dt <= (1.5f / 120f) + 0.0001f)
    }

    @Test fun speedForTravel_staysWithinBounds() {
        val fast = RikoSpeed.forTravel(0f, 120f, 24f)
        assertEquals(RikoSpeed.FAST, fast, 0.001f)
        val bounded = RikoSpeed.forTravel(600f, 60f, 24f)
        assertTrue(bounded in RikoSpeed.SOFT..RikoSpeed.FAST)
    }

    @Test fun rikoValue_dragByClampsAndUpdates() = runBlocking {
        val v = RikoValue(0f)
        v.dragBy(0.4f)
        assertEquals(0.4f, v.value, 0.001f)
        v.dragBy(1.2f)
        assertEquals(1.0f, v.value, 0.001f)
        v.snapTo(0.25f)
        assertEquals(0.25f, v.value, 0.001f)
    }
}

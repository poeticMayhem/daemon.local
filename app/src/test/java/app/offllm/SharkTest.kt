package app.offllm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharkTest {
    @Test fun fieldHasFullWeightedSampleSetInsideHull() {
        val points = SharkField.points
        assertEquals(1280, points.size)
        for (p in points) {
            assertTrue("u ${p.u}", p.u >= -0.97f && p.u <= 1.29f)
            assertTrue("v ${p.v}", p.v >= -0.75f && p.v <= 0.75f)
            assertTrue("w ${p.w}", p.w >= 0.42f && p.w <= 1.28f)
        }
    }

    @Test fun sdfIsSymmetricAndSeparatesBodyFromWater() {
        assertTrue(SharkField.sdf(0f, 0f) < 0f)
        assertTrue(SharkField.sdf(-0.1f, 0.3f) < 0f)
        assertTrue(SharkField.sdf(0.35f, 0.4f) > 0f)
        assertEquals(SharkField.sdf(-0.3f, 0.2f), SharkField.sdf(-0.3f, -0.2f), 0.0001f)
        assertTrue(SharkField.sdf(0f, 0.85f) > 0f)
        assertTrue(SharkField.sdf(-1.4f, 0f) > 0f)
        assertTrue(SharkField.sdf(1.5f, 0.7f) > 0f)
    }

    @Test fun sharkWandersInsideItsRoamBounds() {
        val sim = SharkSimulation()
        val w = 392f
        val h = 846f
        repeat(900) { sim.step(0.016f, w, h, 190f, 380f) }
        assertTrue(sim.x in 24f..368f)
        assertTrue(sim.y in 150f..680f)
        assertTrue(sim.speed in 40f..70f)
        assertTrue(kotlin.math.abs(sim.heading + 2.14f) > 0.05f)
    }

    @Test fun tappingTheSharkBurstsDartsAndShedsBubbles() {
        val sim = SharkSimulation()
        sim.step(0.016f, 392f, 846f, 190f, 380f)
        val startX = sim.x
        val startY = sim.y
        var haptic: Boolean? = null
        sim.handleTap(startX + 1f, startY + 1f, 392f, 846f, 190f, 380f) { haptic = it }
        assertEquals(true, haptic)
        assertTrue(sim.burstTimer > 0.8f)
        assertEquals(9, sim.bubbles.size)
        assertEquals(1, sim.ripples.size)
        assertNull(sim.attractX)

        repeat(600) { sim.step(0.016f, 392f, 846f, 190f, 380f) }
        assertTrue(sim.burstTimer == 0f)
        assertTrue(sim.bubbles.isEmpty())
        assertTrue(sim.ripples.isEmpty())
        assertTrue(sim.x in 24f..368f)
        assertTrue(sim.y in 40f..806f)
    }

    @Test fun tappingOpenWaterAttractsThenSettles() {
        val sim = SharkSimulation()
        sim.step(0.016f, 392f, 846f, 190f, 380f)
        var haptic: Boolean? = null
        sim.handleTap(24f, 760f, 392f, 846f, 190f, 380f) { haptic = it }
        assertEquals(false, haptic)
        assertEquals(24f, sim.attractX)
        assertTrue(sim.ripples.isNotEmpty())
        assertTrue(sim.speed > 56f)

        repeat(600) { sim.step(0.016f, 392f, 846f, 190f, 380f) }
        assertNull(sim.attractX)
        assertNull(sim.attractY)
        assertTrue(sim.ripples.isEmpty())
        assertTrue(sim.bubbles.isEmpty())
        assertFalse(sim.burstTimer > 0f)
    }
}

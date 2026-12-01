package com.mwilky.hilight.plus.core

import com.mwilky.hilight.plus.PatternMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The recording light's looks: one LED, the one furthest from the lenses. */
class PatternRendererCameraTest {

    private val renderer = PatternRenderer()
    private val color = 0xFFEA4335L
    private val cameraLooks = listOf(PatternMode.CAMERA_DOT, PatternMode.CAMERA_BLINK, PatternMode.CAMERA_GLOW, PatternMode.CAMERA_HEARTBEAT)

    private fun frame(pattern: PatternMode, t: Long) = renderer.renderFrame(pattern.id, color, 1f, pattern.speedMs(), t)

    private fun lit(frame: IntArray): Set<Int> = frame.indices.filter { frame[it] and 0xFFFFFF != 0 }.toSet()

    @Test
    fun everyLookOnlyEverLightsLedTwo() {
        for (pattern in cameraLooks) {
            val loop = pattern.speedMs()
            for (t in 0L until loop step 50L) {
                val shown = lit(frame(pattern, t))
                assertTrue("$pattern at $t: $shown", shown.isEmpty() || shown == setOf(2))
            }
        }
    }

    @Test
    fun blinkIsOnForHalfTheLoopThenOut() {
        val loop = PatternMode.CAMERA_BLINK.speedMs()
        assertEquals(setOf(2), lit(frame(PatternMode.CAMERA_BLINK, loop / 4)))
        assertTrue(lit(frame(PatternMode.CAMERA_BLINK, 3 * loop / 4)).isEmpty())
    }

    @Test
    fun dotGlowAndHeartbeatNeverGoOut() {
        for (pattern in listOf(PatternMode.CAMERA_DOT, PatternMode.CAMERA_GLOW, PatternMode.CAMERA_HEARTBEAT)) {
            val loop = pattern.speedMs()
            for (t in 0L until loop step 25L) assertEquals("$pattern at $t", setOf(2), lit(frame(pattern, t)))
        }
    }

    @Test
    fun onlyTheDotStandsStill() {
        assertFalse(PatternMode.CAMERA_DOT.moves)
        assertTrue(PatternMode.CAMERA_BLINK.moves && PatternMode.CAMERA_GLOW.moves && PatternMode.CAMERA_HEARTBEAT.moves)
    }
}

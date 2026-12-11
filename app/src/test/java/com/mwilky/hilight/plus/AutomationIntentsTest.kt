package com.mwilky.hilight.plus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationIntentsTest {

    @Test
    fun parseTriggerUsesSensibleDefaultsWhenExtrasOmitted() {
        val req = AutomationIntents.parseTrigger(
            pattern = null,
            color = null,
            durationSec = null,
            brightness = null,
            speed = null,
            respectConditions = null
        )
        assertEquals(PatternMode.BREATHE, req.pattern)
        assertEquals(AutomationIntents.DEFAULT_COLOR, req.color)
        assertEquals(AutomationIntents.DEFAULT_DURATION_SEC * 1000L, req.durationMs)
        assertEquals(DEFAULT_BRIGHTNESS, req.brightness, 0.001f)
        assertEquals(DEFAULT_SPEED, req.speed, 0.001f)
        assertTrue(req.respectConditions)
    }

    @Test
    fun parseTriggerHandlesStringExtrasFromHomeAssistantAndTasker() {
        val req = AutomationIntents.parseTrigger(
            pattern = "  COMET ",
            color = "#FF6D00",
            durationSec = "45",
            brightness = "80",
            speed = "1.5x",
            respectConditions = "false"
        )
        assertEquals(PatternMode.COMET, req.pattern)
        assertEquals(0xFFFF6D00L, req.color)
        assertEquals(45_000L, req.durationMs)
        assertEquals(0.8f, req.brightness, 0.001f)
        assertEquals(1.5f, req.speed, 0.001f)
        assertFalse(req.respectConditions)
    }

    @Test
    fun parseColorAcceptsHexNamedAndNumericValues() {
        assertEquals(0xFFEA4335L, AutomationIntents.parseColor("red"))
        assertEquals(0xFFFF6D00L, AutomationIntents.parseColor("ORANGE"))
        assertEquals(0xFF123456L, AutomationIntents.parseColor("#123456"))
        assertEquals(0xFF123456L, AutomationIntents.parseColor("123456"))
        assertEquals(0xFF123456L, AutomationIntents.parseColor("0x123456"))
        assertEquals(0xFF123456L, AutomationIntents.parseColor("#80123456"))
        assertEquals(0xFF123456L, AutomationIntents.parseColor(0x123456))
        assertEquals(AutomationIntents.DEFAULT_COLOR, AutomationIntents.parseColor("not-a-color"))
    }

    @Test
    fun parsePatternRecognizesOffAndFallsBackOnUnknown() {
        assertEquals(PatternMode.OFF, AutomationIntents.parsePattern("off"))
        assertEquals(PatternMode.RAINBOW, AutomationIntents.parsePattern("rainbow"))
        assertEquals(PatternMode.BREATHE, AutomationIntents.parsePattern("does_not_exist"))
    }

    @Test
    fun parseDurationClampsToSafeUpperBound() {
        assertEquals(AutomationIntents.DEFAULT_DURATION_SEC, AutomationIntents.parseDurationSeconds(0))
        assertEquals(AutomationIntents.DEFAULT_DURATION_SEC, AutomationIntents.parseDurationSeconds(-5))
        assertEquals(1, AutomationIntents.parseDurationSeconds(1))
        assertEquals(AutomationIntents.MAX_DURATION_SEC, AutomationIntents.parseDurationSeconds(9999))
        assertEquals(30, AutomationIntents.parseDurationSeconds("30"))
    }

    @Test
    fun parseBrightnessHandlesFractionsPercentagesAndBounds() {
        assertEquals(0.5f, AutomationIntents.parseBrightness(0.5f), 0.001f)
        assertEquals(0.75f, AutomationIntents.parseBrightness(75), 0.001f)
        assertEquals(0.6f, AutomationIntents.parseBrightness("60%"), 0.001f)
        assertEquals(MIN_BRIGHTNESS, AutomationIntents.parseBrightness(0.01f), 0.001f)
        assertEquals(1.0f, AutomationIntents.parseBrightness(150), 0.001f)
        assertEquals(DEFAULT_BRIGHTNESS, AutomationIntents.parseBrightness("bad"), 0.001f)
    }

    @Test
    fun parseSpeedClampsToAllowedRange() {
        assertEquals(MIN_SPEED, AutomationIntents.parseSpeed(0.1f), 0.001f)
        assertEquals(MAX_SPEED, AutomationIntents.parseSpeed(5.0f), 0.001f)
        assertEquals(1.25f, AutomationIntents.parseSpeed("1.25"), 0.001f)
    }

    @Test
    fun parsePauseSupportsAllSubsetMinutesAndUntilMorning() {
        val defaultPause = AutomationIntents.parsePause(features = null, minutes = null, untilMorning = null)
        assertEquals(PauseFeature.ALL, defaultPause.features)
        assertNull(defaultPause.minutes)
        assertFalse(defaultPause.untilMorning)

        val subset = AutomationIntents.parsePause(features = "calls, notifications", minutes = "90", untilMorning = false)
        assertEquals(setOf(PauseFeature.CALLS, PauseFeature.NOTIFICATIONS), subset.features)
        assertEquals(90, subset.minutes)
        assertFalse(subset.untilMorning)

        val morning = AutomationIntents.parsePause(features = "all", minutes = 60, untilMorning = "true")
        assertEquals(PauseFeature.ALL, morning.features)
        assertNull(morning.minutes)
        assertTrue(morning.untilMorning)

        val capped = AutomationIntents.parsePause(features = "unknown", minutes = 99_999, untilMorning = false)
        assertEquals(PauseFeature.ALL, capped.features)
        assertEquals(AutomationIntents.MAX_PAUSE_MINUTES, capped.minutes)
    }
}

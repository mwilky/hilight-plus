package com.mwilky.hilight.plus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraLightSettingsJsonTest {

    @Test
    fun roundTripsEverySetting() {
        val settings = CameraLightSettings(
            enabled = true,
            pattern = PatternMode.CAMERA_HEARTBEAT,
            color = 0xFF00E5FF,
            brightness = 0.6f,
            speed = 1.5f
        )
        assertEquals(settings, CameraLightSettings.fromJson(settings.toJson().toString()))
    }

    @Test
    fun defaultsToOffWithADimBlink() {
        val settings = CameraLightSettings.fromJson(null)
        assertFalse(settings.enabled)
        assertEquals(PatternMode.CAMERA_BLINK, settings.pattern)
        // Dim to start with: the light sits beside the lenses and can show in the footage.
        assertTrue(settings.brightness < DEFAULT_BRIGHTNESS)
    }

    @Test
    fun missingKeysAndBadJsonFallBackToDefaults() {
        assertEquals(CameraLightSettings(), CameraLightSettings.fromJson("{}"))
        assertEquals(CameraLightSettings(), CameraLightSettings.fromJson(""))
        assertEquals(CameraLightSettings(), CameraLightSettings.fromJson("{not json"))
    }

    @Test
    fun pauseKnowsTheRecordingLight() {
        assertEquals(setOf(PauseFeature.CAMERA, PauseFeature.DND), PauseFeature.parse("camera,dnd"))
        assertTrue(PauseFeature.CAMERA in PauseFeature.ALL)
    }
}

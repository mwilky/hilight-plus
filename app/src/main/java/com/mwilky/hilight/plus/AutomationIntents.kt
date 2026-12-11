package com.mwilky.hilight.plus

import com.mwilky.hilight.plus.core.LightEngine
import java.util.Locale

/**
 * External automation contract for Tasker, MacroDroid, and Home Assistant Companion App
 * (`command_broadcast_intent`). Parsing operates on plain maps/values so it stays unit-testable
 * without Android framework mocks.
 */
object AutomationIntents {
    const val ACTION_TRIGGER_LIGHT = "com.mwilky.hilight.plus.action.TRIGGER_LIGHT"
    const val ACTION_STOP_LIGHT = "com.mwilky.hilight.plus.action.STOP_LIGHT"
    const val ACTION_PAUSE_LIGHTS = "com.mwilky.hilight.plus.action.PAUSE_LIGHTS"
    const val ACTION_RESUME_LIGHTS = "com.mwilky.hilight.plus.action.RESUME_LIGHTS"

    // Trigger extras
    const val EXTRA_PATTERN = "pattern"
    const val EXTRA_COLOR = "color"
    const val EXTRA_DURATION_SEC = "duration_sec"
    const val EXTRA_BRIGHTNESS = "brightness"
    const val EXTRA_SPEED = "speed"
    const val EXTRA_RESPECT_CONDITIONS = "respect_conditions"

    // Pause extras
    const val EXTRA_FEATURES = "features"
    const val EXTRA_MINUTES = "minutes"
    const val EXTRA_UNTIL_MORNING = "until_morning"

    const val DEFAULT_COLOR = 0xFF4285F4L
    const val DEFAULT_DURATION_SEC = 10
    const val MIN_DURATION_SEC = (LightEngine.MIN_AUTOMATION_MS / 1000L).toInt()
    const val MAX_DURATION_SEC = (LightEngine.MAX_AUTOMATION_MS / 1000L).toInt()
    const val MAX_PAUSE_MINUTES = 24 * 60

    private val NAMED_COLORS = mapOf(
        "red" to 0xFFEA4335L,
        "orange" to 0xFFFF6D00L,
        "amber" to 0xFFFFAB00L,
        "yellow" to 0xFFFBBC04L,
        "green" to 0xFF34A853L,
        "teal" to 0xFF00BFA5L,
        "cyan" to 0xFF00E5FFL,
        "blue" to 0xFF4285F4L,
        "indigo" to 0xFF536DFEL,
        "purple" to 0xFFAA00FFL,
        "pink" to 0xFFFF007FL,
        "white" to 0xFFFFFFFFL
    )

    data class TriggerRequest(
        val pattern: PatternMode,
        val color: Long,
        val durationMs: Long,
        val brightness: Float,
        val speed: Float,
        val respectConditions: Boolean
    )

    data class PauseRequest(
        val features: Set<PauseFeature>,
        val minutes: Int?,
        val untilMorning: Boolean
    )

    fun parseTrigger(
        pattern: String?,
        color: Any?,
        durationSec: Any?,
        brightness: Any?,
        speed: Any?,
        respectConditions: Any?
    ): TriggerRequest = TriggerRequest(
        pattern = parsePattern(pattern),
        color = parseColor(color),
        durationMs = parseDurationSeconds(durationSec) * 1000L,
        brightness = parseBrightness(brightness),
        speed = parseSpeed(speed),
        respectConditions = parseBoolean(respectConditions, default = true)
    )

    fun parsePause(
        features: String?,
        minutes: Any?,
        untilMorning: Any?
    ): PauseRequest {
        val parsedFeatures = parsePauseFeatures(features)
        val morning = parseBoolean(untilMorning, default = false)
        val parsedMinutes = if (morning) null else parsePauseMinutes(minutes)
        return PauseRequest(
            features = parsedFeatures,
            minutes = parsedMinutes,
            untilMorning = morning
        )
    }

    fun parsePattern(raw: String?): PatternMode {
        val normalized = raw?.trim()?.lowercase(Locale.US)
        if (normalized.isNullOrEmpty()) return PatternMode.BREATHE
        return PatternMode.entries.find { it.id == normalized } ?: PatternMode.BREATHE
    }

    fun parseColor(raw: Any?): Long = when (raw) {
        is Long -> normalizeRgbColor(raw)
        is Int -> normalizeRgbColor(raw.toLong())
        is String -> parseColorString(raw) ?: DEFAULT_COLOR
        else -> DEFAULT_COLOR
    }

    private fun parseColorString(raw: String): Long? {
        val trimmed = raw.trim().lowercase(Locale.US)
        if (trimmed.isEmpty()) return null
        NAMED_COLORS[trimmed]?.let { return it }
        val hex = when {
            trimmed.startsWith("#") -> trimmed.drop(1)
            trimmed.startsWith("0x") -> trimmed.drop(2)
            else -> trimmed
        }
        return when (hex.length) {
            6 -> hex.toLongOrNull(16)?.let { 0xFF000000L or it }
            8 -> hex.toLongOrNull(16)?.let { normalizeRgbColor(it) }
            else -> null
        }
    }

    /** Ensures alpha is opaque (`0xFF`) so 24-bit RGB integers still render at full colour. */
    private fun normalizeRgbColor(value: Long): Long = 0xFF000000L or (value and 0x00FFFFFFL)

    fun parseDurationSeconds(raw: Any?): Int {
        val parsed = parseInt(raw) ?: return DEFAULT_DURATION_SEC
        if (parsed <= 0) return DEFAULT_DURATION_SEC
        return parsed.coerceIn(MIN_DURATION_SEC, MAX_DURATION_SEC)
    }

    /**
     * Accepts either a fraction (`0.1`..`1.0`) or a percentage (`10`..`100`, with optional `%`),
     * matching how Tasker and Home Assistant users commonly pass brightness.
     */
    fun parseBrightness(raw: Any?): Float {
        val cleaned = if (raw is String) raw.trim().removeSuffix("%") else raw
        val number = parseFloat(cleaned) ?: return DEFAULT_BRIGHTNESS
        if (number.isNaN() || number.isInfinite()) return DEFAULT_BRIGHTNESS
        val fraction = if (number > 1f) number / 100f else number
        return clampBrightness(fraction)
    }

    fun parseSpeed(raw: Any?): Float {
        val cleaned = if (raw is String) raw.trim().removeSuffix("x").removeSuffix("×") else raw
        val number = parseFloat(cleaned) ?: return DEFAULT_SPEED
        if (number.isNaN() || number.isInfinite()) return DEFAULT_SPEED
        return clampSpeed(number)
    }

    fun parseBoolean(raw: Any?, default: Boolean): Boolean = when (raw) {
        is Boolean -> raw
        is Number -> raw.toInt() != 0
        is String -> when (raw.trim().lowercase(Locale.US)) {
            "true", "1", "yes", "on" -> true
            "false", "0", "no", "off" -> false
            else -> default
        }
        else -> default
    }

    fun parsePauseFeatures(raw: String?): Set<PauseFeature> {
        val trimmed = raw?.trim()?.lowercase(Locale.US)
        if (trimmed.isNullOrEmpty() || trimmed == "all" || trimmed == "everything") {
            return PauseFeature.ALL
        }
        val parsed = trimmed.split(',')
            .map { it.trim() }
            .mapNotNullTo(mutableSetOf()) { id -> PauseFeature.entries.find { it.id == id } }
        return parsed.ifEmpty { PauseFeature.ALL }
    }

    fun parsePauseMinutes(raw: Any?): Int? {
        val parsed = parseInt(raw) ?: return null
        if (parsed <= 0) return null
        return parsed.coerceIn(1, MAX_PAUSE_MINUTES)
    }

    private fun parseInt(raw: Any?): Int? = when (raw) {
        is Int -> raw
        is Long -> raw.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
        is Float -> if (raw.isFinite()) raw.toInt() else null
        is Double -> if (raw.isFinite()) raw.toInt() else null
        is String -> raw.trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.toInt()
        else -> null
    }

    private fun parseFloat(raw: Any?): Float? = when (raw) {
        is Float -> raw
        is Double -> raw.toFloat()
        is Int -> raw.toFloat()
        is Long -> raw.toFloat()
        is String -> raw.trim().toFloatOrNull()
        else -> null
    }

    fun homeAssistantExample(packageName: String): String = """
        action: notify.mobile_app_pixel
        data:
          message: command_broadcast_intent
          data:
            intent_package_name: $packageName
            intent_action: $ACTION_TRIGGER_LIGHT
            intent_extras: "pattern:pulse,color:#FF6D00,duration_sec:15"
    """.trimIndent()

    fun taskerSummary(packageName: String): String = """
        Action: $ACTION_TRIGGER_LIGHT
        Package: $packageName
        Target: Broadcast Receiver
        Extras:
          pattern:pulse
          color:#FF6D00
          duration_sec:15
          brightness:80
          speed:1.0
          respect_conditions:true
    """.trimIndent()
}

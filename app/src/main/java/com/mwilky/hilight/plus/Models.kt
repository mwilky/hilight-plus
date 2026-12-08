package com.mwilky.hilight.plus

import org.json.JSONArray
import org.json.JSONObject
import java.text.Collator
import kotlin.math.roundToLong

enum class PatternMode(val id: String, val titleRes: Int) {
    OFF("off", R.string.pattern_off),
    SOLID("solid", R.string.pattern_solid),
    BREATHE("breathe", R.string.pattern_breathe),
    PULSE("pulse", R.string.pattern_pulse),
    WAVE("wave", R.string.pattern_wave),
    COMET("comet", R.string.pattern_comet),
    ORBIT("orbit", R.string.pattern_orbit),
    BEACON("beacon", R.string.pattern_beacon),
    RIPPLE("ripple", R.string.pattern_ripple),
    SPARKLE("sparkle", R.string.pattern_sparkle),
    RAINBOW("rainbow", R.string.pattern_rainbow),
    GEMINI_LISTENING("gemini_listening", R.string.pattern_gemini_listening),
    GEMINI_THINKING("gemini_thinking", R.string.pattern_gemini_thinking),
    GEMINI_REPLYING("gemini_replying", R.string.pattern_gemini_replying),
    // Calm looks made for the Do Not Disturb indicator; the editor only offers them there.
    DND_MINUS("dnd_minus", R.string.pattern_dnd_minus),
    DND_CRESCENT("dnd_crescent", R.string.pattern_dnd_crescent),
    DND_SLEEP("dnd_sleep", R.string.pattern_dnd_sleep),
    DND_SNOOZE("dnd_snooze", R.string.pattern_dnd_snooze),
    DND_GLANCE("dnd_glance", R.string.pattern_dnd_glance),
    DND_DRIFT("dnd_drift", R.string.pattern_dnd_drift),
    // One LED, the one furthest from the lenses, for the recording light; only offered there.
    CAMERA_DOT("camera_dot", R.string.pattern_camera_dot),
    CAMERA_BLINK("camera_blink", R.string.pattern_camera_blink),
    CAMERA_GLOW("camera_glow", R.string.pattern_camera_glow),
    CAMERA_HEARTBEAT("camera_heartbeat", R.string.pattern_camera_heartbeat);

    /** Patterns that draw their own fixed colours, so a rule's colour has no effect on them. */
    val hasFixedColors: Boolean
        get() = this == RAINBOW || this == GEMINI_LISTENING || this == GEMINI_THINKING || this == GEMINI_REPLYING

    /** Patterns that change over time, so a speed applies to them. */
    val moves: Boolean
        get() = this != OFF && this != SOLID && this != DND_MINUS && this != DND_CRESCENT && this != CAMERA_DOT

    /** [speedMs] at [speed] times the pattern's own pace. */
    fun speedMs(speed: Float, fallback: Long = 1000L): Long =
        (speedMs(fallback) / clampSpeed(speed)).roundToLong()

    fun speedMs(fallback: Long = 1000L): Long = when (this) {
        BREATHE -> 2000L
        WAVE -> 1200L
        COMET -> 800L
        ORBIT -> 1000L
        BEACON -> 750L
        RIPPLE -> 900L
        SPARKLE -> 3200L
        RAINBOW -> 1200L
        PULSE -> 850L
        GEMINI_LISTENING -> 3200L
        GEMINI_THINKING -> 800L
        GEMINI_REPLYING -> 1300L
        // Slow on purpose: these sit on the ring for hours, so they should barely draw the eye.
        DND_SLEEP -> 6000L
        DND_SNOOZE -> 6000L
        DND_GLANCE -> 10_000L
        DND_DRIFT -> 16_000L
        // A camcorder's record light blinks about once a second.
        CAMERA_BLINK -> 1000L
        CAMERA_GLOW -> 2400L
        CAMERA_HEARTBEAT -> 1600L
        else -> fallback
    }
}

/**
 * Orientation trigger preference for a rule.
 */
enum class FaceDownMode(val id: String) {
    INHERIT("inherit"),
    ALWAYS("always"),
    ONLY_FACE_DOWN("face_down");

    fun requiresFaceDown(globalOnlyWhenFaceDown: Boolean): Boolean = when (this) {
        ALWAYS -> false
        ONLY_FACE_DOWN -> true
        INHERIT -> globalOnlyWhenFaceDown
    }
}

/**
 * What the ring does when more than one notification is waiting.
 */
enum class MultiAlertMode(val id: String) {
    /** Only the newest notification lights, for the configured duration. */
    LATEST("latest"),
    /** Every waiting notification plays its own pattern in turn until dismissed. */
    CYCLE("cycle"),
    /** Every waiting notification owns an arc of the ring in its colour until dismissed. */
    SPLIT("split");

    /** CYCLE and SPLIT both keep every waiting alert queued in the daemon. */
    val keepsQueue: Boolean get() = this != LATEST

    companion object {
        fun fromId(id: String?) = entries.find { it.id == id }
    }
}

/**
 * How the split ring animates its arcs. Every option keeps each arc whole and every gap dark,
 * so the number of waiting alerts stays readable at any moment.
 */
enum class SplitAnimation(val id: String) {
    /** All arcs swell together; newest at the top. */
    BREATHE("breathe"),
    /** Arcs held steady at a level low enough that each LED keeps its own colour. */
    SOLID("solid"),
    /** Each arc brightens in turn, newest first. */
    SPOTLIGHT("spotlight"),
    /** The whole layout steps round the ring one LED at a time. */
    ROTATE("rotate");

    companion object {
        fun fromId(id: String?) = entries.find { it.id == id } ?: BREATHE
    }
}

/**
 * How bright the split ring's arcs are, as a share of full LED power. Breathe and Spotlight move
 * between [dimmest] and [brightest]; Solid and Rotate hold [steady].
 */
data class SplitLook(
    val dimmest: Float = SPLIT_READABLE_FLOOR,
    val brightest: Float = 1f,
    val steady: Float = SPLIT_SEPARATE_CEILING
) {
    /** Every level in range, with [dimmest] never above [brightest]. */
    fun clamped(): SplitLook {
        val low = clampBrightness(dimmest)
        return SplitLook(low, clampBrightness(brightest).coerceAtLeast(low), clampBrightness(steady))
    }

    companion object {
        /** Whether [animation] moves between two levels, rather than holding one. */
        fun usesRange(animation: SplitAnimation) =
            animation == SplitAnimation.BREATHE || animation == SplitAnimation.SPOTLIGHT
    }
}

/** Below this, a dim arc beside a bright one reads as glow spilling from it, not as its own light. */
const val SPLIT_READABLE_FLOOR = 0.45f

/** Above this, steady arcs bleed into their neighbours and the gaps between them fade. */
const val SPLIT_SEPARATE_CEILING = 0.5f

enum class DndMode(val id: String) {
    INHERIT("inherit"),
    ALWAYS("always"),
    SKIP("skip");

    fun blockedBy(globalEnabled: Boolean, dndActive: Boolean): Boolean = when (this) {
        ALWAYS -> false
        SKIP -> dndActive
        INHERIT -> globalEnabled && dndActive
    }

    companion object {
        fun fromId(id: String?) = entries.find { it.id == id } ?: INHERIT
    }
}

enum class QuietHoursMode(val id: String) {
    INHERIT("inherit"),
    ALWAYS("always"),
    SKIP("skip");

    fun blockedBy(globalEnabled: Boolean, inQuietHours: Boolean): Boolean = when (this) {
        ALWAYS -> false
        SKIP -> inQuietHours
        INHERIT -> globalEnabled && inQuietHours
    }

    companion object {
        fun fromId(id: String?) = entries.find { it.id == id } ?: INHERIT
    }
}

/**
 * How a custom-rule list is shown. Display only: rules match by exact name or package,
 * so the order never changes which rule lights. [ADDED] is the order they were saved in.
 */
enum class RuleSort(val titleRes: Int, val contactTitleRes: Int = titleRes) {
    ADDED(R.string.rule_sort_added),
    NAME_ASC(R.string.rule_sort_name_asc, R.string.rule_sort_first_name_asc),
    NAME_DESC(R.string.rule_sort_name_desc, R.string.rule_sort_first_name_desc),
    LAST_NAME_ASC(R.string.rule_sort_last_name_asc),
    LAST_NAME_DESC(R.string.rule_sort_last_name_desc);

    /** Alphabetical by the user's locale, so accented names sort beside their plain letters. */
    fun <T> sorted(rules: List<T>, nameOf: (T) -> String): List<T> {
        if (this == ADDED) return rules
        val collator = Collator.getInstance()
        val byName = compareBy(collator, nameOf)
        val byLastName = compareBy<T, String>(collator) { lastName(nameOf(it)) }.then(byName)
        return rules.sortedWith(
            when (this) {
                NAME_ASC -> byName
                NAME_DESC -> byName.reversed()
                LAST_NAME_ASC -> byLastName
                else -> byLastName.reversed()
            }
        )
    }

    companion object {
        val CONTACT_OPTIONS = entries.toList()
        val APP_OPTIONS = listOf(ADDED, NAME_ASC, NAME_DESC)

        /** The last word of a display name; a one-word name ("Mom") is its own last name. */
        private fun lastName(name: String): String = name.trim().substringAfterLast(' ')
    }
}

/**
 * Shared look and condition overrides for a rule or built-in tier.
 */
data class RuleStyle(
    val pattern: PatternMode,
    val color: Long,
    val faceDown: FaceDownMode = FaceDownMode.INHERIT,
    val dndMode: DndMode = DndMode.INHERIT,
    val quietHoursMode: QuietHoursMode = QuietHoursMode.INHERIT,
    val quietHoursStartMinutes: Int? = null,
    val quietHoursEndMinutes: Int? = null,
    val brightness: Float = DEFAULT_BRIGHTNESS,
    val speed: Float = DEFAULT_SPEED
)

/**
 * Lighting rule assigned to a specific contact for Incoming Calls.
 */
data class ContactRule(
    val id: String,
    val name: String,
    val color: Long = DEFAULT_CONTACT_COLOR,
    val pattern: PatternMode = PatternMode.PULSE,
    val isEnabled: Boolean = true,
    val faceDownMode: FaceDownMode = FaceDownMode.INHERIT,
    val dndMode: DndMode = DndMode.INHERIT,
    val quietHoursMode: QuietHoursMode = QuietHoursMode.INHERIT,
    val quietHoursStartMinutes: Int? = null,
    val quietHoursEndMinutes: Int? = null,
    val brightness: Float = DEFAULT_BRIGHTNESS,
    val speed: Float = DEFAULT_SPEED
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        putSharedRuleFields(color, pattern, isEnabled, faceDownMode, dndMode, quietHoursMode, quietHoursStartMinutes, quietHoursEndMinutes, brightness, speed)
    }

    companion object {
        fun fromJson(json: JSONObject): ContactRule {
            val shared = json.readSharedRuleFields(DEFAULT_CONTACT_COLOR)
            return ContactRule(
                id = json.optString("id", ""),
                name = json.optString("name", "Unknown Contact"),
                color = shared.color,
                pattern = shared.pattern,
                isEnabled = shared.isEnabled,
                faceDownMode = shared.faceDownMode,
                dndMode = shared.dndMode,
                quietHoursMode = shared.quietHoursMode,
                quietHoursStartMinutes = shared.quietHoursStartMinutes,
                quietHoursEndMinutes = shared.quietHoursEndMinutes,
                brightness = shared.brightness,
                speed = shared.speed
            )
        }
    }
}

/**
 * Lighting rule assigned to a specific contact for Messages & Chats (Notifications).
 */
data class MessageContactRule(
    val id: String,
    val name: String,
    val color: Long = DEFAULT_MESSAGE_COLOR,
    val pattern: PatternMode = PatternMode.PULSE,
    val isEnabled: Boolean = true,
    val faceDownMode: FaceDownMode = FaceDownMode.INHERIT,
    val dndMode: DndMode = DndMode.INHERIT,
    val quietHoursMode: QuietHoursMode = QuietHoursMode.INHERIT,
    val quietHoursStartMinutes: Int? = null,
    val quietHoursEndMinutes: Int? = null,
    val brightness: Float = DEFAULT_BRIGHTNESS,
    val speed: Float = DEFAULT_SPEED
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        putSharedRuleFields(color, pattern, isEnabled, faceDownMode, dndMode, quietHoursMode, quietHoursStartMinutes, quietHoursEndMinutes, brightness, speed)
    }

    companion object {
        fun fromJson(json: JSONObject): MessageContactRule {
            val shared = json.readSharedRuleFields(DEFAULT_MESSAGE_COLOR)
            return MessageContactRule(
                id = json.optString("id", ""),
                name = json.optString("name", "Unknown Contact"),
                color = shared.color,
                pattern = shared.pattern,
                isEnabled = shared.isEnabled,
                faceDownMode = shared.faceDownMode,
                dndMode = shared.dndMode,
                quietHoursMode = shared.quietHoursMode,
                quietHoursStartMinutes = shared.quietHoursStartMinutes,
                quietHoursEndMinutes = shared.quietHoursEndMinutes,
                brightness = shared.brightness,
                speed = shared.speed
            )
        }
    }
}

/**
 * Lighting rule assigned to an installed Android application (e.g. WhatsApp, Slack).
 */
data class AppNotificationRule(
    val packageName: String,
    val appName: String,
    val color: Long = DEFAULT_APP_COLOR,
    val pattern: PatternMode = PatternMode.PULSE,
    val isEnabled: Boolean = true,
    val faceDownMode: FaceDownMode = FaceDownMode.INHERIT,
    val isAutoColor: Boolean = true,
    val dndMode: DndMode = DndMode.INHERIT,
    val quietHoursMode: QuietHoursMode = QuietHoursMode.INHERIT,
    val quietHoursStartMinutes: Int? = null,
    val quietHoursEndMinutes: Int? = null,
    val brightness: Float = DEFAULT_BRIGHTNESS,
    val speed: Float = DEFAULT_SPEED,
    // Channels switched off, so a channel the app adds later still lights until it is switched off too.
    val excludedChannelIds: Set<String> = emptySet(),
    val lightFor: AppLightFor = AppLightFor.NOTIFICATIONS
) {
    /** Whether a notification posted on [channelId] lights through this rule. */
    fun lightsChannel(channelId: String?): Boolean = channelId == null || channelId !in excludedChannelIds

    /** A running timer or progress bar from this app empties or fills the ring while it runs. */
    val showsProgress: Boolean get() = lightFor != AppLightFor.NOTIFICATIONS

    /** The app's ordinary notifications light in the rule's pattern. */
    val lightsNotifications: Boolean get() = lightFor != AppLightFor.PROGRESS

    fun toJson(): JSONObject = JSONObject().apply {
        put("packageName", packageName)
        put("appName", appName)
        put("isAutoColor", isAutoColor)
        if (excludedChannelIds.isNotEmpty()) put("excludedChannels", JSONArray(excludedChannelIds.sorted()))
        if (lightFor != AppLightFor.NOTIFICATIONS) put("lightFor", lightFor.id)
        putSharedRuleFields(color, pattern, isEnabled, faceDownMode, dndMode, quietHoursMode, quietHoursStartMinutes, quietHoursEndMinutes, brightness, speed)
    }

    companion object {
        fun fromJson(json: JSONObject): AppNotificationRule {
            val shared = json.readSharedRuleFields(DEFAULT_APP_COLOR)
            return AppNotificationRule(
                packageName = json.optString("packageName", ""),
                appName = json.optString("appName", ""),
                color = shared.color,
                pattern = shared.pattern,
                isEnabled = shared.isEnabled,
                faceDownMode = shared.faceDownMode,
                isAutoColor = json.optBoolean("isAutoColor", true),
                dndMode = shared.dndMode,
                quietHoursMode = shared.quietHoursMode,
                quietHoursStartMinutes = shared.quietHoursStartMinutes,
                quietHoursEndMinutes = shared.quietHoursEndMinutes,
                brightness = shared.brightness,
                speed = shared.speed,
                excludedChannelIds = json.optJSONArray("excludedChannels")
                    ?.let { array -> (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }.toSet() }
                    .orEmpty(),
                lightFor = AppLightFor.fromId(json.optString("lightFor"))
            )
        }
    }
}

/** What an app rule lights the ring for: the app's notifications, its timers and progress bars, or both. */
enum class AppLightFor(val id: String) {
    NOTIFICATIONS("notifications"),
    PROGRESS("progress"),
    BOTH("both");

    companion object {
        fun fromId(id: String?): AppLightFor = entries.firstOrNull { it.id == id } ?: NOTIFICATIONS
    }
}

/** Which part of a notification a [TextMatch] reads. */
enum class TextMatchField(val id: String) {
    TITLE("title"),
    MESSAGE("message");

    companion object {
        fun fromId(id: String?) = entries.find { it.id == id } ?: TITLE
    }
}

enum class TextMatchType(val id: String) {
    CONTAINS("contains"),
    EQUALS("equals");

    companion object {
        fun fromId(id: String?) = entries.find { it.id == id } ?: CONTAINS
    }
}

/**
 * What a [TextNotificationRule] looks for: [text] in a notification's title or message, ignoring
 * case and surrounding spaces, from one app ([packageName]) or from any app when that is null.
 */
data class TextMatch(
    val field: TextMatchField = TextMatchField.TITLE,
    val type: TextMatchType = TextMatchType.CONTAINS,
    val text: String = "",
    val packageName: String? = null,
    val appName: String? = null
) {
    /**
     * Whether a notification from [pkg] matches. A message can be spread over several extras (the
     * short text, the expanded text, a conversation's newest message), so any one of [messages]
     * matching is enough.
     */
    fun matches(pkg: String, title: String?, messages: List<String>): Boolean {
        val wanted = text.trim()
        if (wanted.isEmpty()) return false
        if (packageName != null && !packageName.equals(pkg, ignoreCase = true)) return false
        val candidates = when (field) {
            TextMatchField.TITLE -> listOfNotNull(title)
            TextMatchField.MESSAGE -> messages
        }
        return candidates.any { candidate ->
            when (type) {
                TextMatchType.CONTAINS -> candidate.contains(wanted, ignoreCase = true)
                TextMatchType.EQUALS -> candidate.trim().equals(wanted, ignoreCase = true)
            }
        }
    }
}

/**
 * Lighting rule for notifications whose title or message matches some text, e.g. a title
 * containing "Delivery" or a message containing "verification code".
 */
data class TextNotificationRule(
    val id: String,
    val match: TextMatch,
    val color: Long = DEFAULT_TEXT_COLOR,
    val pattern: PatternMode = PatternMode.PULSE,
    val isEnabled: Boolean = true,
    val faceDownMode: FaceDownMode = FaceDownMode.INHERIT,
    val dndMode: DndMode = DndMode.INHERIT,
    val quietHoursMode: QuietHoursMode = QuietHoursMode.INHERIT,
    val quietHoursStartMinutes: Int? = null,
    val quietHoursEndMinutes: Int? = null,
    val brightness: Float = DEFAULT_BRIGHTNESS,
    val speed: Float = DEFAULT_SPEED
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("field", match.field.id)
        put("matchType", match.type.id)
        put("text", match.text)
        match.packageName?.let { put("packageName", it) }
        match.appName?.let { put("appName", it) }
        putSharedRuleFields(color, pattern, isEnabled, faceDownMode, dndMode, quietHoursMode, quietHoursStartMinutes, quietHoursEndMinutes, brightness, speed)
    }

    companion object {
        fun fromJson(json: JSONObject): TextNotificationRule {
            val shared = json.readSharedRuleFields(DEFAULT_TEXT_COLOR)
            return TextNotificationRule(
                id = json.optString("id", ""),
                match = TextMatch(
                    field = TextMatchField.fromId(json.optString("field")),
                    type = TextMatchType.fromId(json.optString("matchType")),
                    text = json.optString("text", ""),
                    packageName = json.optString("packageName").takeIf { it.isNotBlank() },
                    appName = json.optString("appName").takeIf { it.isNotBlank() }
                ),
                color = shared.color,
                pattern = shared.pattern,
                isEnabled = shared.isEnabled,
                faceDownMode = shared.faceDownMode,
                dndMode = shared.dndMode,
                quietHoursMode = shared.quietHoursMode,
                quietHoursStartMinutes = shared.quietHoursStartMinutes,
                quietHoursEndMinutes = shared.quietHoursEndMinutes,
                brightness = shared.brightness,
                speed = shared.speed
            )
        }
    }
}

/** Full brightness: what every rule used before brightness could be set. */
const val DEFAULT_BRIGHTNESS = 1f

/**
 * Dimmest a rule can be set. The LEDs take 8-bit channels, so much below this a colour's weaker
 * channels round away to nothing and it stops looking like the colour that was picked.
 */
const val MIN_BRIGHTNESS = 0.1f

fun clampBrightness(value: Float): Float =
    if (value.isNaN()) DEFAULT_BRIGHTNESS else value.coerceIn(MIN_BRIGHTNESS, 1f)

/** Each pattern's own pace: what every rule used before speed could be set. */
const val DEFAULT_SPEED = 1f

/**
 * Half to twice a pattern's own pace. At twice, the quickest patterns (Comet and Gemini thinking,
 * one LED per 100ms) still step every 50ms, above the ring's 33ms frame.
 */
const val MIN_SPEED = 0.5f
const val MAX_SPEED = 2f

fun clampSpeed(value: Float): Float =
    if (value.isNaN()) DEFAULT_SPEED else value.coerceIn(MIN_SPEED, MAX_SPEED)

private const val DEFAULT_CONTACT_COLOR = 0xFF4285F4L
private const val DEFAULT_MESSAGE_COLOR = 0xFF00E5FFL
private const val DEFAULT_APP_COLOR = 0xFF34A853L
private const val DEFAULT_TEXT_COLOR = 0xFFFF007FL
private const val DEFAULT_BATTERY_COLOR = 0xFF34A853L

/**
 * Pattern used for the battery indicator while charging. The full and low-battery
 * states always override this with their own fixed look.
 */
enum class BatteryPattern(val id: String, val titleRes: Int) {
    GAUGE("gauge", R.string.battery_pattern_gauge),
    CHARGE_FILL("charge_fill", R.string.battery_pattern_charge_fill),
    GRADIENT_RING("gradient_ring", R.string.battery_pattern_gradient_ring);

    companion object {
        fun fromId(id: String?) = entries.find { it.id == id } ?: GAUGE
    }
}

/**
 * Pattern for the low-battery warning: the remaining LEDs lit in this style while unplugged
 * and below the threshold.
 */
enum class LowBatteryPattern(val id: String, val titleRes: Int) {
    HEARTBEAT("heartbeat", R.string.battery_low_pattern_heartbeat),
    BREATHE("breathe", R.string.battery_low_pattern_breathe),
    SOLID("solid", R.string.battery_low_pattern_solid);

    companion object {
        fun fromId(id: String?) = entries.find { it.id == id } ?: HEARTBEAT
    }
}

/**
 * How long the "battery full" display stays on after charging completes.
 */
enum class BatteryFullTimeout(val id: String, val minutes: Int?, val titleRes: Int) {
    STAY_ON("stay_on", null, R.string.battery_full_timeout_stay_on),
    ONE_MIN("one_min", 1, R.string.battery_full_timeout_1m),
    FIVE_MIN("five_min", 5, R.string.battery_full_timeout_5m),
    THIRTY_MIN("thirty_min", 30, R.string.battery_full_timeout_30m);

    companion object {
        fun fromId(id: String?) = entries.find { it.id == id } ?: FIVE_MIN
    }
}

/**
 * Battery charging / level indicator settings for the LED ring.
 * A single global config, not a per-target rule, so it lives outside the shared rule fields.
 */
data class BatterySettings(
    val enabled: Boolean = false,
    val chargingPattern: BatteryPattern = BatteryPattern.GAUGE,
    val lowPattern: LowBatteryPattern = LowBatteryPattern.HEARTBEAT,
    val autoColor: Boolean = true,
    val color: Long = DEFAULT_BATTERY_COLOR,
    // Charging and low battery are separately switchable, so the ring can warn about a low
    // battery without also lighting for the whole of every charge.
    val showCharging: Boolean = true,
    val lowWarningEnabled: Boolean = true,
    val lowThresholdPercent: Int = 20,
    val fullTimeout: BatteryFullTimeout = BatteryFullTimeout.FIVE_MIN,
    // Replaced by the Priority list on the Conditions page. No longer shown; only read to seed
    // that list's order the first time.
    val overridesNotifications: Boolean = false,
    // Same tri-state as every rule's own condition fields, for the same reason: face-down and DND
    // can defer to the Conditions page instead of needing their own copy of that decision.
    val faceDownMode: FaceDownMode = FaceDownMode.INHERIT,
    val dndMode: DndMode = DndMode.INHERIT,
    val quietHoursMode: QuietHoursMode = QuietHoursMode.INHERIT,
    // Own quiet window when quietHoursMode is SKIP, exactly as a rule can have; null follows the
    // Conditions page window.
    val quietHoursStartMinutes: Int? = null,
    val quietHoursEndMinutes: Int? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        put("chargingPattern", chargingPattern.id)
        put("lowPattern", lowPattern.id)
        put("autoColor", autoColor)
        put("color", color)
        put("showCharging", showCharging)
        put("lowWarningEnabled", lowWarningEnabled)
        put("lowThresholdPercent", lowThresholdPercent)
        put("fullTimeout", fullTimeout.id)
        put("overridesNotifications", overridesNotifications)
        put("faceDownMode", faceDownMode.name)
        put("dndMode", dndMode.name)
        put("quietHoursMode", quietHoursMode.name)
        putOptionalMinutes("quietHoursStartMinutes", quietHoursStartMinutes)
        putOptionalMinutes("quietHoursEndMinutes", quietHoursEndMinutes)
    }

    companion object {
        private fun fromJson(json: JSONObject): BatterySettings {
            val d = BatterySettings()
            return BatterySettings(
                enabled = json.optBoolean("enabled", d.enabled),
                chargingPattern = BatteryPattern.fromId(json.optString("chargingPattern", d.chargingPattern.id)),
                lowPattern = LowBatteryPattern.fromId(json.optString("lowPattern", d.lowPattern.id)),
                autoColor = json.optBoolean("autoColor", d.autoColor),
                color = json.optLong("color", d.color),
                showCharging = json.optBoolean("showCharging", d.showCharging),
                lowWarningEnabled = json.optBoolean("lowWarningEnabled", d.lowWarningEnabled),
                lowThresholdPercent = json.optInt("lowThresholdPercent", d.lowThresholdPercent),
                fullTimeout = BatteryFullTimeout.fromId(json.optString("fullTimeout", d.fullTimeout.id)),
                overridesNotifications = json.optBoolean("overridesNotifications", d.overridesNotifications),
                faceDownMode = runCatching {
                    FaceDownMode.valueOf(json.optString("faceDownMode", FaceDownMode.INHERIT.name))
                }.getOrDefault(FaceDownMode.INHERIT),
                dndMode = runCatching {
                    DndMode.valueOf(json.optString("dndMode", DndMode.INHERIT.name))
                }.getOrDefault(DndMode.INHERIT),
                quietHoursMode = runCatching {
                    QuietHoursMode.valueOf(json.optString("quietHoursMode", QuietHoursMode.INHERIT.name))
                }.getOrDefault(QuietHoursMode.INHERIT),
                quietHoursStartMinutes = json.optionalMinutes("quietHoursStartMinutes"),
                quietHoursEndMinutes = json.optionalMinutes("quietHoursEndMinutes")
            )
        }

        fun fromJson(raw: String?): BatterySettings {
            if (raw.isNullOrBlank()) return BatterySettings()
            return try {
                fromJson(JSONObject(raw))
            } catch (_: Exception) {
                BatterySettings()
            }
        }
    }
}

/** A Gemini state HiLight Plus can light the ring for, in the order Gemini goes through them. */
enum class GeminiState(val id: String, val titleRes: Int) {
    LISTENING("listening", R.string.gemini_state_listening),
    THINKING("thinking", R.string.gemini_state_thinking),
    REPLYING("replying", R.string.gemini_state_replying);

    companion object {
        fun fromId(id: String?) = entries.find { it.id == id }
    }
}

/**
 * How the ring looks during one [GeminiState], and when it may show: the same conditions every
 * rule has, following the Conditions page unless set otherwise.
 */
data class GeminiLook(
    val isEnabled: Boolean,
    val pattern: PatternMode,
    val color: Long = DEFAULT_GEMINI_COLOR,
    val faceDownMode: FaceDownMode = FaceDownMode.INHERIT,
    val dndMode: DndMode = DndMode.INHERIT,
    val quietHoursMode: QuietHoursMode = QuietHoursMode.INHERIT,
    val quietHoursStartMinutes: Int? = null,
    val quietHoursEndMinutes: Int? = null,
    val brightness: Float = DEFAULT_BRIGHTNESS,
    val speed: Float = DEFAULT_SPEED
) {
    fun toJson(): JSONObject = JSONObject().apply {
        putSharedRuleFields(color, pattern, isEnabled, faceDownMode, dndMode, quietHoursMode, quietHoursStartMinutes, quietHoursEndMinutes, brightness, speed)
    }

    companion object {
        fun fromJson(json: JSONObject?, default: GeminiLook): GeminiLook {
            if (json == null) return default
            val shared = json.readSharedRuleFields(default.color)
            return GeminiLook(
                isEnabled = json.optBoolean("isEnabled", default.isEnabled),
                pattern = if (json.has("pattern")) shared.pattern else default.pattern,
                color = shared.color,
                faceDownMode = shared.faceDownMode,
                dndMode = shared.dndMode,
                quietHoursMode = shared.quietHoursMode,
                quietHoursStartMinutes = shared.quietHoursStartMinutes,
                quietHoursEndMinutes = shared.quietHoursEndMinutes,
                brightness = shared.brightness,
                speed = shared.speed
            )
        }
    }
}

/**
 * Taking over the ring from stock Gemini feedback: a look per state, defaulting to copies of the
 * stock animations. On by default, since onboarding has the stock feedback turned off so HiLight
 * Plus can take over. A single global config, like [BatterySettings].
 */
data class GeminiSettings(
    val enabled: Boolean = true,
    val listening: GeminiLook = GeminiLook(isEnabled = true, pattern = PatternMode.GEMINI_LISTENING),
    val thinking: GeminiLook = GeminiLook(isEnabled = true, pattern = PatternMode.GEMINI_THINKING),
    val replying: GeminiLook = GeminiLook(isEnabled = true, pattern = PatternMode.GEMINI_REPLYING)
) {
    fun look(state: GeminiState): GeminiLook = when (state) {
        GeminiState.LISTENING -> listening
        GeminiState.THINKING -> thinking
        GeminiState.REPLYING -> replying
    }

    fun withLook(state: GeminiState, look: GeminiLook): GeminiSettings = when (state) {
        GeminiState.LISTENING -> copy(listening = look)
        GeminiState.THINKING -> copy(thinking = look)
        GeminiState.REPLYING -> copy(replying = look)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        GeminiState.entries.forEach { put(it.id, look(it).toJson()) }
    }

    companion object {
        fun fromJson(raw: String?): GeminiSettings {
            if (raw.isNullOrBlank()) return GeminiSettings()
            return try {
                val json = JSONObject(raw)
                val d = GeminiSettings()
                GeminiSettings(
                    enabled = json.optBoolean("enabled", d.enabled),
                    listening = GeminiLook.fromJson(json.optJSONObject(GeminiState.LISTENING.id), d.listening),
                    thinking = GeminiLook.fromJson(json.optJSONObject(GeminiState.THINKING.id), d.thinking),
                    replying = GeminiLook.fromJson(json.optJSONObject(GeminiState.REPLYING.id), d.replying)
                )
            } catch (_: Exception) {
                GeminiSettings()
            }
        }
    }
}

private const val DEFAULT_GEMINI_COLOR = 0xFF4285F4L

/** How long the Do Not Disturb indicator stays on after Do Not Disturb turns on; null is for as long as it's on. */
enum class DndIndicatorDuration(val id: String, val seconds: Int?, val titleRes: Int) {
    WHILE_ON("while_on", null, R.string.dnd_show_for_while_on),
    TEN_SECONDS("ten_seconds", 10, R.string.dnd_show_for_10s),
    ONE_MINUTE("one_minute", 60, R.string.dnd_show_for_1m),
    FIVE_MINUTES("five_minutes", 5 * 60, R.string.dnd_show_for_5m);

    companion object {
        fun fromId(id: String?) = entries.find { it.id == id } ?: WHILE_ON
    }
}

/**
 * Lighting the ring to show that Do Not Disturb is on: a look while it's on, and a short flash as
 * it turns on and off. The look is edited in the usual rule editor, with the usual brightness and
 * speed and the same face-down and quiet-hours conditions; a Do Not Disturb condition would mean
 * nothing here, so it has none. A single global config, like [BatterySettings].
 */
data class DndIndicatorSettings(
    val enabled: Boolean = false,
    val indicatorEnabled: Boolean = true,
    val pattern: PatternMode = PatternMode.DND_MINUS,
    val color: Long = DEFAULT_DND_COLOR,
    val brightness: Float = DEFAULT_BRIGHTNESS,
    val speed: Float = DEFAULT_SPEED,
    val faceDownMode: FaceDownMode = FaceDownMode.INHERIT,
    val quietHoursMode: QuietHoursMode = QuietHoursMode.INHERIT,
    val quietHoursStartMinutes: Int? = null,
    val quietHoursEndMinutes: Int? = null,
    val showFor: DndIndicatorDuration = DndIndicatorDuration.WHILE_ON,
    val flashOnChange: Boolean = true,
    // Replaced by the Priority list on the Conditions page. No longer shown; only read to seed
    // that list's order the first time.
    val overridesBattery: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        putSharedRuleFields(
            color, pattern, indicatorEnabled, faceDownMode, DndMode.ALWAYS, quietHoursMode,
            quietHoursStartMinutes, quietHoursEndMinutes, brightness, speed
        )
        put("showFor", showFor.id)
        put("flashOnChange", flashOnChange)
        put("overridesBattery", overridesBattery)
    }

    companion object {
        fun fromJson(raw: String?): DndIndicatorSettings {
            if (raw.isNullOrBlank()) return DndIndicatorSettings()
            return try {
                val json = JSONObject(raw)
                val d = DndIndicatorSettings()
                val shared = json.readSharedRuleFields(d.color)
                DndIndicatorSettings(
                    enabled = json.optBoolean("enabled", d.enabled),
                    indicatorEnabled = shared.isEnabled,
                    pattern = if (json.has("pattern")) shared.pattern else d.pattern,
                    color = shared.color,
                    brightness = shared.brightness,
                    speed = shared.speed,
                    faceDownMode = shared.faceDownMode,
                    quietHoursMode = shared.quietHoursMode,
                    quietHoursStartMinutes = shared.quietHoursStartMinutes,
                    quietHoursEndMinutes = shared.quietHoursEndMinutes,
                    showFor = DndIndicatorDuration.fromId(json.optString("showFor", d.showFor.id)),
                    flashOnChange = json.optBoolean("flashOnChange", d.flashOnChange),
                    overridesBattery = json.optBoolean("overridesBattery", d.overridesBattery)
                )
            } catch (_: Exception) {
                DndIndicatorSettings()
            }
        }
    }
}

private const val DEFAULT_DND_COLOR = 0xFF8A2BE2L

/**
 * Lighting the ring while a rear camera records video, so people being filmed can see it. The
 * lights sit round the lenses and can show in the footage, so it's off until switched on, and
 * starts dim on a single LED. Edited in the usual rule editor without its conditions: the light
 * is for the people in front of the camera, so it shows whenever recording does. A single global
 * config, like [DndIndicatorSettings].
 */
data class CameraLightSettings(
    val enabled: Boolean = false,
    val pattern: PatternMode = PatternMode.CAMERA_BLINK,
    val color: Long = DEFAULT_CAMERA_COLOR,
    val brightness: Float = DEFAULT_CAMERA_BRIGHTNESS,
    val speed: Float = DEFAULT_SPEED
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        putSharedRuleFields(
            color, pattern, true, FaceDownMode.ALWAYS, DndMode.ALWAYS, QuietHoursMode.ALWAYS,
            null, null, brightness, speed
        )
    }

    companion object {
        fun fromJson(raw: String?): CameraLightSettings {
            if (raw.isNullOrBlank()) return CameraLightSettings()
            return try {
                val json = JSONObject(raw)
                val d = CameraLightSettings()
                val shared = json.readSharedRuleFields(d.color)
                CameraLightSettings(
                    enabled = json.optBoolean("enabled", d.enabled),
                    pattern = if (json.has("pattern")) shared.pattern else d.pattern,
                    color = shared.color,
                    brightness = if (json.has("brightness")) shared.brightness else d.brightness,
                    speed = shared.speed
                )
            } catch (_: Exception) {
                CameraLightSettings()
            }
        }
    }
}

private const val DEFAULT_CAMERA_COLOR = 0xFFEA4335L
private const val DEFAULT_CAMERA_BRIGHTNESS = 0.3f

/**
 * The pattern/color/enable/condition fields every rule type shares, read and written
 * identically regardless of what the rule targets (a contact, a sender, or an app).
 */
private data class SharedRuleFields(
    val color: Long,
    val pattern: PatternMode,
    val isEnabled: Boolean,
    val faceDownMode: FaceDownMode,
    val dndMode: DndMode,
    val quietHoursMode: QuietHoursMode,
    val quietHoursStartMinutes: Int?,
    val quietHoursEndMinutes: Int?,
    val brightness: Float,
    val speed: Float
)

private fun JSONObject.readSharedRuleFields(defaultColor: Long): SharedRuleFields = SharedRuleFields(
    color = optLong("color", defaultColor),
    pattern = runCatching { PatternMode.valueOf(optString("pattern", PatternMode.PULSE.name)) }.getOrDefault(PatternMode.PULSE),
    isEnabled = optBoolean("isEnabled", true),
    faceDownMode = runCatching { FaceDownMode.valueOf(optString("faceDownMode", FaceDownMode.INHERIT.name)) }.getOrDefault(FaceDownMode.INHERIT),
    dndMode = runCatching { DndMode.valueOf(optString("dndMode", DndMode.INHERIT.name)) }.getOrDefault(DndMode.INHERIT),
    quietHoursMode = runCatching { QuietHoursMode.valueOf(optString("quietHoursMode", QuietHoursMode.INHERIT.name)) }.getOrDefault(QuietHoursMode.INHERIT),
    quietHoursStartMinutes = optionalMinutes("quietHoursStartMinutes"),
    quietHoursEndMinutes = optionalMinutes("quietHoursEndMinutes"),
    // Rules saved before brightness existed have no key and stay at full brightness.
    brightness = clampBrightness(optDouble("brightness", DEFAULT_BRIGHTNESS.toDouble()).toFloat()),
    speed = clampSpeed(optDouble("speed", DEFAULT_SPEED.toDouble()).toFloat())
)

private fun JSONObject.putSharedRuleFields(
    color: Long,
    pattern: PatternMode,
    isEnabled: Boolean,
    faceDownMode: FaceDownMode,
    dndMode: DndMode,
    quietHoursMode: QuietHoursMode,
    quietHoursStartMinutes: Int?,
    quietHoursEndMinutes: Int?,
    brightness: Float,
    speed: Float
) {
    put("color", color)
    put("pattern", pattern.name)
    put("isEnabled", isEnabled)
    put("faceDownMode", faceDownMode.name)
    put("dndMode", dndMode.name)
    put("quietHoursMode", quietHoursMode.name)
    putOptionalMinutes("quietHoursStartMinutes", quietHoursStartMinutes)
    putOptionalMinutes("quietHoursEndMinutes", quietHoursEndMinutes)
    put("brightness", brightness.toDouble())
    put("speed", speed.toDouble())
}

private fun JSONObject.optionalMinutes(key: String): Int? =
    if (has(key) && !isNull(key)) optInt(key) else null

private fun JSONObject.putOptionalMinutes(key: String, value: Int?) {
    if (value != null) put(key, value)
}

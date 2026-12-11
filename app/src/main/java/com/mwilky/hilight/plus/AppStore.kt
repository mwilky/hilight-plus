package com.mwilky.hilight.plus

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.mwilky.hilight.plus.core.LightChannel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import java.time.DayOfWeek

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "hilight_plus_settings")

enum class BuiltInStyle(prefix: String) {
    OTHER_CONTACTS("other_contacts"),
    FAVOURITE_CALLS("fav_calls"),
    UNKNOWN_NUMBERS("unknown_numbers"),
    MISSED_CALLS("missed_calls"),
    IN_CALL("in_call"),
    DEFAULT_NOTIF("default_notif"),
    FAVOURITE_NOTIF("fav_notif");

    internal val color = longPreferencesKey("${prefix}_color")
    internal val pattern = stringPreferencesKey("${prefix}_pattern")
    internal val faceDown = stringPreferencesKey("${prefix}_face_down")
    internal val dnd = stringPreferencesKey("${prefix}_dnd")
    internal val quiet = stringPreferencesKey("${prefix}_quiet")
    internal val quietStart = intPreferencesKey("${prefix}_quiet_start")
    internal val quietEnd = intPreferencesKey("${prefix}_quiet_end")
    internal val brightness = floatPreferencesKey("${prefix}_brightness")
    internal val speed = floatPreferencesKey("${prefix}_speed")
}

/**
 * DataStore-backed repository managing application settings, light configurations,
 * call contact rules, message contact rules, and per-app notification rules.
 */
class AppStore private constructor(private val appContext: Context) {

    @Volatile private var lastGoodContactRules: List<ContactRule> = emptyList()
    @Volatile private var lastGoodMessageRules: List<MessageContactRule> = emptyList()
    @Volatile private var lastGoodAppRules: List<AppNotificationRule> = emptyList()
    @Volatile private var lastGoodTextRules: List<TextNotificationRule> = emptyList()

    companion object {
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        // Whether the one-time "no longer needs Shizuku" prompt has been shown (or wasn't needed).
        private val KEY_CONNECT_PROMPT_SHOWN = booleanPreferencesKey("connect_prompt_shown")
        // Licensing. Trial start is a local copy of the Settings.Global value the daemon owns.
        private val KEY_TRIAL_START_MS = longPreferencesKey("trial_start_ms")
        private val KEY_PURCHASED = booleanPreferencesKey("purchased")
        // In-app review: alerts sent to the ring (counted up to a cap), and when Play was last asked.
        private val KEY_LIT_ALERT_COUNT = intPreferencesKey("lit_alert_count")
        private val KEY_REVIEW_REQUESTED_MS = longPreferencesKey("review_requested_ms")

        // Pause: the one in force (a wall-clock end and the features it covers), and the sheet's
        // last choice, which it offers again.
        private val KEY_PAUSE_UNTIL_MS = longPreferencesKey("pause_until_ms")
        private val KEY_PAUSE_FEATURES = stringPreferencesKey("pause_features")
        private val KEY_PAUSE_LAST_FEATURES = stringPreferencesKey("pause_last_features")
        private val KEY_PAUSE_LAST_DURATION = stringPreferencesKey("pause_last_duration")

        // Smart Condition Settings
        private val KEY_ONLY_WHEN_FACE_DOWN = booleanPreferencesKey("only_when_face_down")
        private val KEY_SUPPRESS_DND = booleanPreferencesKey("suppress_during_dnd")
        private val KEY_POCKET_MODE = booleanPreferencesKey("pocket_mode")
        private val KEY_CAMERA_HOLD = booleanPreferencesKey("camera_hold")
        private val KEY_AUTOMATION_INTENTS_ENABLED = booleanPreferencesKey("automation_intents_enabled")
        private val KEY_QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        private val KEY_QUIET_HOURS_START = intPreferencesKey("quiet_hours_start_min")
        private val KEY_QUIET_HOURS_END = intPreferencesKey("quiet_hours_end_min")
        // Weekend and per-day windows, and which of those modes is on; the two keys above stay the
        // every-day (or weekday) window.
        private val KEY_QUIET_HOURS_SCHEDULE_JSON = stringPreferencesKey("quiet_hours_schedule_json")

        // Call Settings
        private val KEY_CALL_LIGHTS_ENABLED = booleanPreferencesKey("call_lights_enabled")
        private val KEY_OTHER_CONTACTS_ENABLED = booleanPreferencesKey("other_contacts_enabled")
        private val KEY_FAV_CALLS_ENABLED = booleanPreferencesKey("fav_calls_enabled")
        private val KEY_UNKNOWN_NUMBERS_ENABLED = booleanPreferencesKey("unknown_numbers_enabled")
        private val KEY_MISSED_CALLS_ENABLED = booleanPreferencesKey("missed_calls_enabled")
        private val KEY_IN_CALL_ENABLED = booleanPreferencesKey("in_call_enabled")
        private val KEY_CALL_RULES_JSON = stringPreferencesKey("contact_rules_json")
        private val KEY_CALL_RULES_SORT = stringPreferencesKey("contact_rules_sort")

        // Notification & Messaging Settings
        private val KEY_NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        private val KEY_NOTIFICATION_DURATION_SEC = intPreferencesKey("notification_duration_sec")
        private val KEY_CYCLE_NOTIFICATIONS = booleanPreferencesKey("cycle_notifications")
        private val KEY_MULTI_ALERT_MODE = stringPreferencesKey("multi_alert_mode")
        private val KEY_SPLIT_ANIMATION = stringPreferencesKey("split_animation")
        private val KEY_SPLIT_DIMMEST = floatPreferencesKey("split_dimmest")
        private val KEY_SPLIT_BRIGHTEST = floatPreferencesKey("split_brightest")
        private val KEY_SPLIT_STEADY = floatPreferencesKey("split_steady")
        private val KEY_SPLIT_SPEED = floatPreferencesKey("split_speed")
        private val KEY_SPLIT_ANNOUNCE_NEW = booleanPreferencesKey("split_announce_new")
        private val KEY_DEFAULT_NOTIF_ENABLED = booleanPreferencesKey("default_notif_enabled")
        private val KEY_DEFAULT_NOTIF_AUTO_COLOR = booleanPreferencesKey("default_notif_auto_color")
        private val KEY_FAV_NOTIF_ENABLED = booleanPreferencesKey("fav_notif_enabled")
        private val KEY_MESSAGE_CONTACT_RULES_JSON = stringPreferencesKey("message_contact_rules_json")
        private val KEY_APP_RULES_JSON = stringPreferencesKey("app_rules_json")
        private val KEY_MESSAGE_CONTACT_RULES_SORT = stringPreferencesKey("message_contact_rules_sort")
        private val KEY_APP_RULES_SORT = stringPreferencesKey("app_rules_sort")
        private val KEY_TEXT_RULES_JSON = stringPreferencesKey("text_rules_json")

        // Battery, Gemini, DND, Camera & Priority Settings
        private val KEY_BATTERY_JSON = stringPreferencesKey("battery_settings_json")
        private val KEY_GEMINI_JSON = stringPreferencesKey("gemini_settings_json")
        private val KEY_DND_INDICATOR_JSON = stringPreferencesKey("dnd_indicator_settings_json")
        private val KEY_CAMERA_LIGHT_JSON = stringPreferencesKey("camera_light_settings_json")
        private val KEY_CHANNEL_ORDER = stringPreferencesKey("channel_order")

        private val BOOLEAN_KEY_NAMES = setOf(
            KEY_ONBOARDING_COMPLETED, KEY_CONNECT_PROMPT_SHOWN, KEY_PURCHASED,
            KEY_ONLY_WHEN_FACE_DOWN, KEY_SUPPRESS_DND, KEY_POCKET_MODE, KEY_CAMERA_HOLD,
            KEY_AUTOMATION_INTENTS_ENABLED,
            KEY_QUIET_HOURS_ENABLED, KEY_CALL_LIGHTS_ENABLED, KEY_OTHER_CONTACTS_ENABLED,
            KEY_FAV_CALLS_ENABLED, KEY_UNKNOWN_NUMBERS_ENABLED, KEY_MISSED_CALLS_ENABLED,
            KEY_IN_CALL_ENABLED, KEY_NOTIFICATIONS_ENABLED, KEY_CYCLE_NOTIFICATIONS,
            KEY_SPLIT_ANNOUNCE_NEW, KEY_DEFAULT_NOTIF_ENABLED, KEY_DEFAULT_NOTIF_AUTO_COLOR,
            KEY_FAV_NOTIF_ENABLED
        ).map { it.name }.toSet()

        private val INT_KEY_NAMES = (
            setOf(KEY_LIT_ALERT_COUNT, KEY_QUIET_HOURS_START, KEY_QUIET_HOURS_END, KEY_NOTIFICATION_DURATION_SEC) +
                BuiltInStyle.entries.flatMap { listOf(it.quietStart, it.quietEnd) }
            ).map { it.name }.toSet()

        private val LONG_KEY_NAMES = (
            setOf(KEY_TRIAL_START_MS, KEY_REVIEW_REQUESTED_MS, KEY_PAUSE_UNTIL_MS) +
                BuiltInStyle.entries.map { it.color }
            ).map { it.name }.toSet()

        private val FLOAT_KEY_NAMES = (
            setOf(KEY_SPLIT_DIMMEST, KEY_SPLIT_BRIGHTEST, KEY_SPLIT_STEADY, KEY_SPLIT_SPEED) +
                BuiltInStyle.entries.flatMap { listOf(it.brightness, it.speed) }
            ).map { it.name }.toSet()

        private val STRING_KEY_NAMES = (
            setOf(
                KEY_PAUSE_FEATURES, KEY_PAUSE_LAST_FEATURES, KEY_PAUSE_LAST_DURATION,
                KEY_QUIET_HOURS_SCHEDULE_JSON, KEY_CALL_RULES_JSON, KEY_CALL_RULES_SORT,
                KEY_MULTI_ALERT_MODE, KEY_SPLIT_ANIMATION, KEY_MESSAGE_CONTACT_RULES_JSON,
                KEY_APP_RULES_JSON, KEY_MESSAGE_CONTACT_RULES_SORT, KEY_APP_RULES_SORT,
                KEY_TEXT_RULES_JSON, KEY_BATTERY_JSON, KEY_GEMINI_JSON, KEY_DND_INDICATOR_JSON,
                KEY_CAMERA_LIGHT_JSON, KEY_CHANNEL_ORDER
            ) + BuiltInStyle.entries.flatMap { listOf(it.pattern, it.faceDown, it.dnd, it.quiet) }
            ).map { it.name }.toSet()

        /** Checks that a backup value's type matches this store's schema for [name], preventing ClassCastException on read. */
        internal fun isCompatibleBackupValue(name: String, value: Any): Boolean = when (name) {
            in BOOLEAN_KEY_NAMES -> value is Boolean
            in INT_KEY_NAMES -> value is Int
            in LONG_KEY_NAMES -> value is Long
            in FLOAT_KEY_NAMES -> value is Float
            in STRING_KEY_NAMES -> value is String
            else -> true
        }

        /** Replaces the first matching entry and drops any additional duplicates (e.g. rename collisions). */
        internal fun <T> upsertRule(existing: List<T>, rule: T, matches: (T) -> Boolean): List<T> {
            val firstIndex = existing.indexOfFirst(matches)
            if (firstIndex < 0) return existing + rule
            return buildList(existing.size) {
                existing.forEachIndexed { index, item ->
                    if (index == firstIndex) add(rule) else if (!matches(item)) add(item)
                }
            }
        }

        @Volatile
        private var instance: AppStore? = null

        fun get(context: Context): AppStore {
            val app = if (context is Application) context else context.applicationContext
            return instance ?: synchronized(this) {
                instance ?: AppStore(app).also { instance = it }
            }
        }
    }

    val isOnboardingCompleted: Flow<Boolean> = appContext.dataStore.data
        .map { it[KEY_ONBOARDING_COMPLETED] ?: false }
        .distinctUntilChanged()

    val isConnectPromptShown: Flow<Boolean> = appContext.dataStore.data
        .map { it[KEY_CONNECT_PROMPT_SHOWN] ?: false }
        .distinctUntilChanged()

    val trialStartMillis: Flow<Long?> = appContext.dataStore.data
        .map { it[KEY_TRIAL_START_MS] }
        .distinctUntilChanged()

    val isPurchased: Flow<Boolean> = appContext.dataStore.data
        .map { it[KEY_PURCHASED] ?: false }
        .distinctUntilChanged()

    val litAlertCount: Flow<Int> = appContext.dataStore.data
        .map { it[KEY_LIT_ALERT_COUNT] ?: 0 }
        .distinctUntilChanged()

    val reviewRequestedMillis: Flow<Long?> = appContext.dataStore.data
        .map { it[KEY_REVIEW_REQUESTED_MS] }
        .distinctUntilChanged()

    val isOnlyWhenFaceDown: Flow<Boolean> = appContext.dataStore.data
        .map { it[KEY_ONLY_WHEN_FACE_DOWN] ?: false }
        .distinctUntilChanged()

    val suppressDuringDnd: Flow<Boolean> = appContext.dataStore.data
        .map { it[KEY_SUPPRESS_DND] ?: false }
        .distinctUntilChanged()

    val pocketMode: Flow<Boolean> = appContext.dataStore.data
        .map { it[KEY_POCKET_MODE] ?: DEFAULT_SETTINGS_SNAPSHOT.pocketMode }
        .distinctUntilChanged()

    val cameraHold: Flow<Boolean> = appContext.dataStore.data
        .map { it[KEY_CAMERA_HOLD] ?: DEFAULT_SETTINGS_SNAPSHOT.cameraHold }
        .distinctUntilChanged()

    val automationIntentsEnabled: Flow<Boolean> = appContext.dataStore.data
        .map { it[KEY_AUTOMATION_INTENTS_ENABLED] ?: DEFAULT_SETTINGS_SNAPSHOT.automationIntentsEnabled }
        .distinctUntilChanged()

    val quietHoursEnabled: Flow<Boolean> = appContext.dataStore.data
        .map { it[KEY_QUIET_HOURS_ENABLED] ?: false }
        .distinctUntilChanged()

    val quietHoursStartMinutes: Flow<Int> = appContext.dataStore.data
        .map { it[KEY_QUIET_HOURS_START] ?: 22 * 60 }
        .distinctUntilChanged()

    val quietHoursEndMinutes: Flow<Int> = appContext.dataStore.data
        .map { it[KEY_QUIET_HOURS_END] ?: 7 * 60 }
        .distinctUntilChanged()

    val quietHoursSchedule: Flow<QuietHoursSchedule> = appContext.dataStore.data
        .map { QuietHoursSchedule.fromJson(it[KEY_QUIET_HOURS_SCHEDULE_JSON]) }
        .distinctUntilChanged()

    val isCallLightsEnabled: Flow<Boolean> = appContext.dataStore.data
        .map { it[KEY_CALL_LIGHTS_ENABLED] ?: true }
        .distinctUntilChanged()

    val isNotificationsEnabled: Flow<Boolean> = appContext.dataStore.data
        .map { it[KEY_NOTIFICATIONS_ENABLED] ?: true }
        .distinctUntilChanged()

    val multiAlertMode: Flow<MultiAlertMode> = appContext.dataStore.data
        .map { readMultiAlertMode(it) }
        .distinctUntilChanged()

    val splitAnimation: Flow<SplitAnimation> = appContext.dataStore.data
        .map { SplitAnimation.fromId(it[KEY_SPLIT_ANIMATION]) }
        .distinctUntilChanged()

    val splitLook: Flow<SplitLook> = appContext.dataStore.data
        .map(::readSplitLook)
        .distinctUntilChanged()

    val splitSpeed: Flow<Float> = appContext.dataStore.data
        .map { clampSpeed(it[KEY_SPLIT_SPEED] ?: DEFAULT_SPEED) }
        .distinctUntilChanged()

    val splitAnnounceNew: Flow<Boolean> = appContext.dataStore.data
        .map { it[KEY_SPLIT_ANNOUNCE_NEW] ?: false }
        .distinctUntilChanged()

    val battery: Flow<BatterySettings> = appContext.dataStore.data
        .map { BatterySettings.fromJson(it[KEY_BATTERY_JSON]) }
        .distinctUntilChanged()

    val gemini: Flow<GeminiSettings> = appContext.dataStore.data
        .map { GeminiSettings.fromJson(it[KEY_GEMINI_JSON]) }
        .distinctUntilChanged()

    val dndIndicator: Flow<DndIndicatorSettings> = appContext.dataStore.data
        .map { DndIndicatorSettings.fromJson(it[KEY_DND_INDICATOR_JSON]) }
        .distinctUntilChanged()

    val cameraLight: Flow<CameraLightSettings> = appContext.dataStore.data
        .map { CameraLightSettings.fromJson(it[KEY_CAMERA_LIGHT_JSON]) }
        .distinctUntilChanged()

    val channelOrder: Flow<List<LightChannel>> = appContext.dataStore.data
        .map(::readChannelOrder)
        .distinctUntilChanged()

    /** The stored pause, ended or not. The daemon is handed this and ends it on time by itself. */
    val pause: Flow<PauseState?> = appContext.dataStore.data
        .map(::readPause)
        .distinctUntilChanged()

    /** The pause while it's in force, turning null by itself when it runs out. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val activePause: Flow<PauseState?> = pause.transformLatest { state ->
        val now = System.currentTimeMillis()
        if (state != null && state.isActive(now)) {
            emit(state)
            if (state.untilResumed) return@transformLatest
            delay(state.untilMillis - now)
        }
        emit(null)
    }.distinctUntilChanged()

    val lastPauseChoice: Flow<PauseChoice> = appContext.dataStore.data.map { prefs ->
        PauseChoice(
            features = prefs[KEY_PAUSE_LAST_FEATURES]?.let(PauseFeature::parse)?.takeIf { it.isNotEmpty() }
                ?: PauseFeature.ALL,
            duration = PauseDuration.fromId(prefs[KEY_PAUSE_LAST_DURATION])
        )
    }.distinctUntilChanged()

    /**
     * Every Home-screen-relevant setting in one snapshot, rebuilt whenever any of them
     * change. Replaces per-field flows for values that only ever change and get read
     * together (call/notification rules and their styling).
     */
    val settingsFlow: Flow<SettingsSnapshot> = appContext.dataStore.data
        .map(::buildSnapshot)
        .distinctUntilChanged()

    // --- Preferences Updaters ---

    /** Pauses [features] until [untilMillis], and remembers the choice for next time. */
    suspend fun startPause(features: Set<PauseFeature>, duration: PauseDuration, untilMillis: Long) {
        if (features.isEmpty()) return
        appContext.dataStore.edit {
            it[KEY_PAUSE_UNTIL_MS] = untilMillis
            it[KEY_PAUSE_FEATURES] = PauseFeature.encode(features)
            it[KEY_PAUSE_LAST_FEATURES] = PauseFeature.encode(features)
            it[KEY_PAUSE_LAST_DURATION] = duration.id
        }
    }

    /** Starts a pause without overwriting the Pause sheet's remembered manual choice. */
    suspend fun setPause(features: Set<PauseFeature>, untilMillis: Long) {
        if (features.isEmpty()) return
        appContext.dataStore.edit {
            it[KEY_PAUSE_UNTIL_MS] = untilMillis
            it[KEY_PAUSE_FEATURES] = PauseFeature.encode(features)
        }
    }

    suspend fun endPause() {
        appContext.dataStore.edit {
            it.remove(KEY_PAUSE_UNTIL_MS)
            it.remove(KEY_PAUSE_FEATURES)
        }
    }

    private fun readPause(prefs: Preferences): PauseState? {
        val until = prefs[KEY_PAUSE_UNTIL_MS] ?: return null
        val features = PauseFeature.parse(prefs[KEY_PAUSE_FEATURES]).takeIf { it.isNotEmpty() } ?: return null
        return PauseState(until, features)
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        appContext.dataStore.edit { it[KEY_ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setConnectPromptShown() {
        appContext.dataStore.edit { it[KEY_CONNECT_PROMPT_SHOWN] = true }
    }

    suspend fun setTrialStartMillis(millis: Long) {
        appContext.dataStore.edit { it[KEY_TRIAL_START_MS] = millis }
    }

    suspend fun setPurchased(purchased: Boolean) {
        appContext.dataStore.edit { it[KEY_PURCHASED] = purchased }
    }

    /** Counts one more alert sent to the ring, stopping at [cap]. Returns the count after. */
    suspend fun noteAlertLit(cap: Int): Int {
        var count = 0
        appContext.dataStore.edit { prefs ->
            count = ((prefs[KEY_LIT_ALERT_COUNT] ?: 0) + 1).coerceAtMost(cap)
            prefs[KEY_LIT_ALERT_COUNT] = count
        }
        return count
    }

    suspend fun setReviewRequestedMillis(millis: Long) {
        appContext.dataStore.edit { it[KEY_REVIEW_REQUESTED_MS] = millis }
    }

    suspend fun setOnlyWhenFaceDown(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_ONLY_WHEN_FACE_DOWN] = enabled }
    }

    suspend fun setSuppressDuringDnd(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_SUPPRESS_DND] = enabled }
    }

    suspend fun setPocketMode(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_POCKET_MODE] = enabled }
    }

    suspend fun setCameraHold(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_CAMERA_HOLD] = enabled }
    }

    suspend fun setAutomationIntentsEnabled(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_AUTOMATION_INTENTS_ENABLED] = enabled }
    }

    suspend fun setQuietHoursEnabled(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_QUIET_HOURS_ENABLED] = enabled }
    }

    suspend fun setQuietHoursWindow(startMinutes: Int, endMinutes: Int) {
        appContext.dataStore.edit { prefs ->
            prefs[KEY_QUIET_HOURS_START] = startMinutes
            prefs[KEY_QUIET_HOURS_END] = endMinutes
        }
    }

    suspend fun setQuietHoursRepeat(repeat: QuietHoursRepeat) {
        editQuietHoursSchedule { it.copy(repeat = repeat) }
    }

    suspend fun setQuietHoursWeekend(startMinutes: Int, endMinutes: Int) {
        editQuietHoursSchedule { it.copy(weekend = QuietWindow(startMinutes, endMinutes)) }
    }

    suspend fun setQuietHoursDay(day: DayOfWeek, window: QuietWindow) {
        editQuietHoursSchedule { it.copy(days = it.days + (day to window)) }
    }

    private suspend fun editQuietHoursSchedule(change: (QuietHoursSchedule) -> QuietHoursSchedule) {
        appContext.dataStore.edit { prefs ->
            val schedule = QuietHoursSchedule.fromJson(prefs[KEY_QUIET_HOURS_SCHEDULE_JSON])
            prefs[KEY_QUIET_HOURS_SCHEDULE_JSON] = change(schedule).toJson().toString()
        }
    }

    suspend fun setCallLightsEnabled(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_CALL_LIGHTS_ENABLED] = enabled }
    }

    suspend fun setOtherContactsEnabled(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_OTHER_CONTACTS_ENABLED] = enabled }
    }

    suspend fun setFavouriteCallsEnabled(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_FAV_CALLS_ENABLED] = enabled }
    }

    suspend fun setUnknownNumbersEnabled(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_UNKNOWN_NUMBERS_ENABLED] = enabled }
    }

    suspend fun setMissedCallsEnabled(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_MISSED_CALLS_ENABLED] = enabled }
    }

    suspend fun setInCallEnabled(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_IN_CALL_ENABLED] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_NOTIFICATIONS_ENABLED] = enabled }
    }

    /** [seconds] of [NOTIFICATION_DURATION_UNTIL_DISMISSED] keeps the lights on until dismissal. */
    suspend fun setNotificationDurationSeconds(seconds: Int) {
        appContext.dataStore.edit { it[KEY_NOTIFICATION_DURATION_SEC] = seconds }
    }

    suspend fun setMultiAlertMode(mode: MultiAlertMode) {
        appContext.dataStore.edit { it[KEY_MULTI_ALERT_MODE] = mode.id }
    }

    suspend fun setSplitAnimation(animation: SplitAnimation) {
        appContext.dataStore.edit { it[KEY_SPLIT_ANIMATION] = animation.id }
    }

    suspend fun setSplitLook(look: SplitLook) {
        val clamped = look.clamped()
        appContext.dataStore.edit { prefs ->
            prefs[KEY_SPLIT_DIMMEST] = clamped.dimmest
            prefs[KEY_SPLIT_BRIGHTEST] = clamped.brightest
            prefs[KEY_SPLIT_STEADY] = clamped.steady
        }
    }

    suspend fun setSplitSpeed(speed: Float) {
        appContext.dataStore.edit { it[KEY_SPLIT_SPEED] = clampSpeed(speed) }
    }

    suspend fun setSplitAnnounceNew(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_SPLIT_ANNOUNCE_NEW] = enabled }
    }

    private fun readSplitLook(prefs: Preferences): SplitLook {
        val d = SplitLook()
        return SplitLook(
            dimmest = prefs[KEY_SPLIT_DIMMEST] ?: d.dimmest,
            brightest = prefs[KEY_SPLIT_BRIGHTEST] ?: d.brightest,
            steady = prefs[KEY_SPLIT_STEADY] ?: d.steady
        ).clamped()
    }

    suspend fun setCallRuleSort(sort: RuleSort) {
        appContext.dataStore.edit { it[KEY_CALL_RULES_SORT] = sort.name }
    }

    suspend fun setMessageRuleSort(sort: RuleSort) {
        appContext.dataStore.edit { it[KEY_MESSAGE_CONTACT_RULES_SORT] = sort.name }
    }

    suspend fun setAppRuleSort(sort: RuleSort) {
        appContext.dataStore.edit { it[KEY_APP_RULES_SORT] = sort.name }
    }

    /** Falls back to the pre-1.1.3 on/off cycle switch for installs that never picked a mode. */
    private fun readMultiAlertMode(prefs: Preferences): MultiAlertMode =
        MultiAlertMode.fromId(prefs[KEY_MULTI_ALERT_MODE])
            ?: if (prefs[KEY_CYCLE_NOTIFICATIONS] == true) MultiAlertMode.CYCLE else MultiAlertMode.LATEST

    suspend fun setDefaultNotifEnabled(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_DEFAULT_NOTIF_ENABLED] = enabled }
    }

    suspend fun setFavouriteNotifEnabled(enabled: Boolean) {
        appContext.dataStore.edit { it[KEY_FAV_NOTIF_ENABLED] = enabled }
    }

    private fun MutablePreferences.putOrRemove(key: Preferences.Key<Int>, value: Int?) {
        if (value != null) this[key] = value else remove(key)
    }

    private fun MutablePreferences.writeStyle(target: BuiltInStyle, style: RuleStyle) {
        this[target.pattern] = style.pattern.name
        this[target.color] = style.color
        this[target.faceDown] = style.faceDown.name
        this[target.dnd] = style.dndMode.name
        this[target.quiet] = style.quietHoursMode.name
        putOrRemove(target.quietStart, style.quietHoursStartMinutes)
        putOrRemove(target.quietEnd, style.quietHoursEndMinutes)
        this[target.brightness] = clampBrightness(style.brightness)
        this[target.speed] = clampSpeed(style.speed)
    }

    private fun readStyle(
        prefs: Preferences,
        target: BuiltInStyle,
        defaultPattern: PatternMode,
        defaultColor: Long,
        defaultFaceDown: FaceDownMode,
        defaultDnd: DndMode,
        defaultQuiet: QuietHoursMode,
        defaultQuietStart: Int?,
        defaultQuietEnd: Int?,
        defaultBrightness: Float,
        defaultSpeed: Float
    ) = RuleStyle(
        pattern = enumOr(prefs[target.pattern], defaultPattern),
        color = prefs[target.color] ?: defaultColor,
        faceDown = enumOr(prefs[target.faceDown], defaultFaceDown),
        dndMode = enumOr(prefs[target.dnd], defaultDnd),
        quietHoursMode = enumOr(prefs[target.quiet], defaultQuiet),
        quietHoursStartMinutes = prefs[target.quietStart] ?: defaultQuietStart,
        quietHoursEndMinutes = prefs[target.quietEnd] ?: defaultQuietEnd,
        brightness = clampBrightness(prefs[target.brightness] ?: defaultBrightness),
        speed = clampSpeed(prefs[target.speed] ?: defaultSpeed)
    )

    suspend fun setBuiltInStyle(target: BuiltInStyle, style: RuleStyle) {
        appContext.dataStore.edit { it.writeStyle(target, style) }
    }

    suspend fun setDefaultNotifStyle(style: RuleStyle, autoColor: Boolean) {
        appContext.dataStore.edit { prefs ->
            prefs.writeStyle(BuiltInStyle.DEFAULT_NOTIF, style)
            prefs[KEY_DEFAULT_NOTIF_AUTO_COLOR] = autoColor
        }
    }

    suspend fun setGemini(settings: GeminiSettings) {
        appContext.dataStore.edit { it[KEY_GEMINI_JSON] = settings.toJson().toString() }
    }

    suspend fun setDndIndicator(settings: DndIndicatorSettings) {
        appContext.dataStore.edit { it[KEY_DND_INDICATOR_JSON] = settings.toJson().toString() }
    }

    suspend fun setCameraLight(settings: CameraLightSettings) {
        appContext.dataStore.edit { it[KEY_CAMERA_LIGHT_JSON] = settings.toJson().toString() }
    }

    suspend fun setChannelOrder(order: List<LightChannel>) {
        appContext.dataStore.edit { it[KEY_CHANNEL_ORDER] = LightChannel.encode(LightChannel.normalize(order)) }
    }

    /** Until the list is first reordered, the order the two toggles it replaced gave. */
    private fun readChannelOrder(prefs: Preferences): List<LightChannel> {
        prefs[KEY_CHANNEL_ORDER]?.let { return LightChannel.decode(it) }
        return LightChannel.fromLegacy(
            batteryOverNotifications = BatterySettings.fromJson(prefs[KEY_BATTERY_JSON]).overridesNotifications,
            dndOverBattery = DndIndicatorSettings.fromJson(prefs[KEY_DND_INDICATOR_JSON]).overridesBattery
        )
    }

    suspend fun setBattery(settings: BatterySettings) {
        appContext.dataStore.edit { it[KEY_BATTERY_JSON] = settings.toJson().toString() }
    }

    suspend fun saveContactRule(rule: ContactRule) {
        appContext.dataStore.edit { prefs ->
            val updated = upsertRule(readContactRules(prefs[KEY_CALL_RULES_JSON]), rule) {
                it.id == rule.id || it.name.equals(rule.name, ignoreCase = true)
            }
            prefs[KEY_CALL_RULES_JSON] = encodeRuleArray(updated) { it.toJson() }
        }
    }

    suspend fun deleteContactRule(ruleId: String) {
        appContext.dataStore.edit { prefs ->
            val currentRules = readContactRules(prefs[KEY_CALL_RULES_JSON]).filterNot { it.id == ruleId }
            prefs[KEY_CALL_RULES_JSON] = encodeRuleArray(currentRules) { it.toJson() }
        }
    }

    suspend fun saveMessageContactRule(rule: MessageContactRule) {
        appContext.dataStore.edit { prefs ->
            val updated = upsertRule(readMessageRules(prefs[KEY_MESSAGE_CONTACT_RULES_JSON]), rule) {
                it.id == rule.id || it.name.equals(rule.name, ignoreCase = true)
            }
            prefs[KEY_MESSAGE_CONTACT_RULES_JSON] = encodeRuleArray(updated) { it.toJson() }
        }
    }

    suspend fun deleteMessageContactRule(ruleId: String) {
        appContext.dataStore.edit { prefs ->
            val currentRules = readMessageRules(prefs[KEY_MESSAGE_CONTACT_RULES_JSON]).filterNot { it.id == ruleId }
            prefs[KEY_MESSAGE_CONTACT_RULES_JSON] = encodeRuleArray(currentRules) { it.toJson() }
        }
    }

    suspend fun saveAppRule(rule: AppNotificationRule) {
        appContext.dataStore.edit { prefs ->
            val currentRules = readAppRules(prefs[KEY_APP_RULES_JSON]).toMutableList()
            val index = currentRules.indexOfFirst { it.packageName == rule.packageName }
            if (index >= 0) {
                currentRules[index] = rule
            } else {
                currentRules.add(rule)
            }
            prefs[KEY_APP_RULES_JSON] = encodeRuleArray(currentRules) { it.toJson() }
        }
    }

    suspend fun deleteAppRule(packageName: String) {
        appContext.dataStore.edit { prefs ->
            val currentRules = readAppRules(prefs[KEY_APP_RULES_JSON]).filterNot { it.packageName == packageName }
            prefs[KEY_APP_RULES_JSON] = encodeRuleArray(currentRules) { it.toJson() }
        }
    }

    suspend fun saveTextRule(rule: TextNotificationRule) {
        appContext.dataStore.edit { prefs ->
            val currentRules = readTextRules(prefs[KEY_TEXT_RULES_JSON]).toMutableList()
            val index = currentRules.indexOfFirst { it.id == rule.id }
            if (index >= 0) {
                currentRules[index] = rule
            } else {
                currentRules.add(rule)
            }
            prefs[KEY_TEXT_RULES_JSON] = encodeRuleArray(currentRules) { it.toJson() }
        }
    }

    suspend fun deleteTextRule(ruleId: String) {
        appContext.dataStore.edit { prefs ->
            val currentRules = readTextRules(prefs[KEY_TEXT_RULES_JSON]).filterNot { it.id == ruleId }
            prefs[KEY_TEXT_RULES_JSON] = encodeRuleArray(currentRules) { it.toJson() }
        }
    }

    suspend fun snapshot(): SettingsSnapshot = buildSnapshot(appContext.dataStore.data.first())

    /** Every setting, as a backup file's contents (see [SettingsBackup] for what's left out). */
    suspend fun exportBackup(): String = SettingsBackup.encode(
        appContext.dataStore.data.first().asMap().mapKeys { it.key.name },
        BuildConfig.VERSION_CODE
    )

    /**
     * Replaces the settings with a backup's, keeping what [SettingsBackup] leaves out. Everything
     * watching the store (the lights, the screens) picks the change up by itself. False, with
     * nothing changed, when [raw] isn't a backup.
     */
    suspend fun restoreBackup(raw: String): Boolean {
        val values = SettingsBackup.decode(raw)
            .onFailure { DebugLog.w("AppStore", "Not restoring: ${it.message}") }
            .getOrNull() ?: return false
        val mismatched = values.entries.firstOrNull { (name, value) -> !isCompatibleBackupValue(name, value) }
        if (mismatched != null) {
            DebugLog.w("AppStore", "Not restoring: unexpected type for '${mismatched.key}'")
            return false
        }
        val preserved = SettingsBackup.EXCLUDED + setOf(KEY_ONBOARDING_COMPLETED.name, KEY_CONNECT_PROMPT_SHOWN.name)
        appContext.dataStore.edit { prefs ->
            prefs.asMap().keys.filter { it.name !in preserved }.forEach { prefs.remove(it) }
            values.forEach { (name, value) ->
                when (value) {
                    is Boolean -> prefs[booleanPreferencesKey(name)] = value
                    is Int -> prefs[intPreferencesKey(name)] = value
                    is Long -> prefs[longPreferencesKey(name)] = value
                    is Float -> prefs[floatPreferencesKey(name)] = value
                    is Double -> prefs[doublePreferencesKey(name)] = value
                    is String -> prefs[stringPreferencesKey(name)] = value
                    is Set<*> -> prefs[stringSetPreferencesKey(name)] = value.filterIsInstance<String>().toSet()
                }
            }
        }
        DebugLog.i("AppStore", "Restored ${values.size} settings from a backup")
        return true
    }

    private fun buildSnapshot(prefs: Preferences): SettingsSnapshot {
        val d = DEFAULT_SETTINGS_SNAPSHOT
        val other = readStyle(
            prefs, BuiltInStyle.OTHER_CONTACTS, d.otherContactsPattern, d.otherContactsColor,
            d.otherContactsFaceDownMode, d.otherContactsDndMode, d.otherContactsQuietHoursMode,
            d.otherContactsQuietHoursStartMinutes, d.otherContactsQuietHoursEndMinutes,
            d.otherContactsBrightness, d.otherContactsSpeed
        )
        val favCalls = readStyle(
            prefs, BuiltInStyle.FAVOURITE_CALLS, d.favouriteCallsPattern, d.favouriteCallsColor,
            d.favouriteCallsFaceDownMode, d.favouriteCallsDndMode, d.favouriteCallsQuietHoursMode,
            d.favouriteCallsQuietHoursStartMinutes, d.favouriteCallsQuietHoursEndMinutes,
            d.favouriteCallsBrightness, d.favouriteCallsSpeed
        )
        val unknown = readStyle(
            prefs, BuiltInStyle.UNKNOWN_NUMBERS, d.unknownNumbersPattern, d.unknownNumbersColor,
            d.unknownNumbersFaceDownMode, d.unknownNumbersDndMode, d.unknownNumbersQuietHoursMode,
            d.unknownNumbersQuietHoursStartMinutes, d.unknownNumbersQuietHoursEndMinutes,
            d.unknownNumbersBrightness, d.unknownNumbersSpeed
        )
        val missed = readStyle(
            prefs, BuiltInStyle.MISSED_CALLS, d.missedCallsPattern, d.missedCallsColor,
            d.missedCallsFaceDownMode, d.missedCallsDndMode, d.missedCallsQuietHoursMode,
            d.missedCallsQuietHoursStartMinutes, d.missedCallsQuietHoursEndMinutes,
            d.missedCallsBrightness, d.missedCallsSpeed
        )
        val inCall = readStyle(
            prefs, BuiltInStyle.IN_CALL, d.inCallPattern, d.inCallColor,
            d.inCallFaceDownMode, d.inCallDndMode, d.inCallQuietHoursMode,
            d.inCallQuietHoursStartMinutes, d.inCallQuietHoursEndMinutes,
            d.inCallBrightness, d.inCallSpeed
        )
        val defaultNotif = readStyle(
            prefs, BuiltInStyle.DEFAULT_NOTIF, d.defaultNotifPattern, d.defaultNotifColor,
            d.defaultNotifFaceDownMode, d.defaultNotifDndMode, d.defaultNotifQuietHoursMode,
            d.defaultNotifQuietHoursStartMinutes, d.defaultNotifQuietHoursEndMinutes,
            d.defaultNotifBrightness, d.defaultNotifSpeed
        )
        val favNotif = readStyle(
            prefs, BuiltInStyle.FAVOURITE_NOTIF, d.favouriteNotifPattern, d.favouriteNotifColor,
            d.favouriteNotifFaceDownMode, d.favouriteNotifDndMode, d.favouriteNotifQuietHoursMode,
            d.favouriteNotifQuietHoursStartMinutes, d.favouriteNotifQuietHoursEndMinutes,
            d.favouriteNotifBrightness, d.favouriteNotifSpeed
        )
        return SettingsSnapshot(
            isOnlyWhenFaceDown = prefs[KEY_ONLY_WHEN_FACE_DOWN] ?: d.isOnlyWhenFaceDown,
            suppressDuringDnd = prefs[KEY_SUPPRESS_DND] ?: d.suppressDuringDnd,
            pocketMode = prefs[KEY_POCKET_MODE] ?: d.pocketMode,
            cameraHold = prefs[KEY_CAMERA_HOLD] ?: d.cameraHold,
            automationIntentsEnabled = prefs[KEY_AUTOMATION_INTENTS_ENABLED] ?: d.automationIntentsEnabled,
            quietHoursEnabled = prefs[KEY_QUIET_HOURS_ENABLED] ?: d.quietHoursEnabled,
            quietHoursStartMinutes = prefs[KEY_QUIET_HOURS_START] ?: d.quietHoursStartMinutes,
            quietHoursEndMinutes = prefs[KEY_QUIET_HOURS_END] ?: d.quietHoursEndMinutes,
            quietHoursSchedule = QuietHoursSchedule.fromJson(prefs[KEY_QUIET_HOURS_SCHEDULE_JSON]),
            isCallLightsEnabled = prefs[KEY_CALL_LIGHTS_ENABLED] ?: d.isCallLightsEnabled,
            contactRules = readContactRules(prefs[KEY_CALL_RULES_JSON]),
            callRuleSort = enumOr(prefs[KEY_CALL_RULES_SORT], d.callRuleSort),
            isOtherContactsEnabled = prefs[KEY_OTHER_CONTACTS_ENABLED] ?: d.isOtherContactsEnabled,
            otherContactsColor = other.color,
            otherContactsPattern = other.pattern,
            otherContactsFaceDownMode = other.faceDown,
            otherContactsDndMode = other.dndMode,
            otherContactsQuietHoursMode = other.quietHoursMode,
            otherContactsQuietHoursStartMinutes = other.quietHoursStartMinutes,
            otherContactsQuietHoursEndMinutes = other.quietHoursEndMinutes,
            otherContactsBrightness = other.brightness,
            otherContactsSpeed = other.speed,
            isFavouriteCallsEnabled = prefs[KEY_FAV_CALLS_ENABLED] ?: d.isFavouriteCallsEnabled,
            favouriteCallsColor = favCalls.color,
            favouriteCallsPattern = favCalls.pattern,
            favouriteCallsFaceDownMode = favCalls.faceDown,
            favouriteCallsDndMode = favCalls.dndMode,
            favouriteCallsQuietHoursMode = favCalls.quietHoursMode,
            favouriteCallsQuietHoursStartMinutes = favCalls.quietHoursStartMinutes,
            favouriteCallsQuietHoursEndMinutes = favCalls.quietHoursEndMinutes,
            favouriteCallsBrightness = favCalls.brightness,
            favouriteCallsSpeed = favCalls.speed,
            isUnknownNumbersEnabled = prefs[KEY_UNKNOWN_NUMBERS_ENABLED] ?: d.isUnknownNumbersEnabled,
            unknownNumbersColor = unknown.color,
            unknownNumbersPattern = unknown.pattern,
            unknownNumbersFaceDownMode = unknown.faceDown,
            unknownNumbersDndMode = unknown.dndMode,
            unknownNumbersQuietHoursMode = unknown.quietHoursMode,
            unknownNumbersQuietHoursStartMinutes = unknown.quietHoursStartMinutes,
            unknownNumbersQuietHoursEndMinutes = unknown.quietHoursEndMinutes,
            unknownNumbersBrightness = unknown.brightness,
            unknownNumbersSpeed = unknown.speed,
            isMissedCallsEnabled = prefs[KEY_MISSED_CALLS_ENABLED] ?: d.isMissedCallsEnabled,
            missedCallsColor = missed.color,
            missedCallsPattern = missed.pattern,
            missedCallsFaceDownMode = missed.faceDown,
            missedCallsDndMode = missed.dndMode,
            missedCallsQuietHoursMode = missed.quietHoursMode,
            missedCallsQuietHoursStartMinutes = missed.quietHoursStartMinutes,
            missedCallsQuietHoursEndMinutes = missed.quietHoursEndMinutes,
            missedCallsBrightness = missed.brightness,
            missedCallsSpeed = missed.speed,
            isInCallEnabled = prefs[KEY_IN_CALL_ENABLED] ?: d.isInCallEnabled,
            inCallColor = inCall.color,
            inCallPattern = inCall.pattern,
            inCallFaceDownMode = inCall.faceDown,
            inCallDndMode = inCall.dndMode,
            inCallQuietHoursMode = inCall.quietHoursMode,
            inCallQuietHoursStartMinutes = inCall.quietHoursStartMinutes,
            inCallQuietHoursEndMinutes = inCall.quietHoursEndMinutes,
            inCallBrightness = inCall.brightness,
            inCallSpeed = inCall.speed,
            isNotificationsEnabled = prefs[KEY_NOTIFICATIONS_ENABLED] ?: d.isNotificationsEnabled,
            notificationDurationSeconds = prefs[KEY_NOTIFICATION_DURATION_SEC] ?: d.notificationDurationSeconds,
            multiAlertMode = readMultiAlertMode(prefs),
            splitAnimation = SplitAnimation.fromId(prefs[KEY_SPLIT_ANIMATION]),
            splitLook = readSplitLook(prefs),
            splitSpeed = clampSpeed(prefs[KEY_SPLIT_SPEED] ?: d.splitSpeed),
            splitAnnounceNew = prefs[KEY_SPLIT_ANNOUNCE_NEW] ?: d.splitAnnounceNew,
            isDefaultNotifEnabled = prefs[KEY_DEFAULT_NOTIF_ENABLED] ?: d.isDefaultNotifEnabled,
            defaultNotifColor = defaultNotif.color,
            defaultNotifPattern = defaultNotif.pattern,
            defaultNotifFaceDownMode = defaultNotif.faceDown,
            isDefaultNotifAutoColor = prefs[KEY_DEFAULT_NOTIF_AUTO_COLOR] ?: d.isDefaultNotifAutoColor,
            defaultNotifDndMode = defaultNotif.dndMode,
            defaultNotifQuietHoursMode = defaultNotif.quietHoursMode,
            defaultNotifQuietHoursStartMinutes = defaultNotif.quietHoursStartMinutes,
            defaultNotifQuietHoursEndMinutes = defaultNotif.quietHoursEndMinutes,
            defaultNotifBrightness = defaultNotif.brightness,
            defaultNotifSpeed = defaultNotif.speed,
            isFavouriteNotifEnabled = prefs[KEY_FAV_NOTIF_ENABLED] ?: d.isFavouriteNotifEnabled,
            favouriteNotifColor = favNotif.color,
            favouriteNotifPattern = favNotif.pattern,
            favouriteNotifFaceDownMode = favNotif.faceDown,
            favouriteNotifDndMode = favNotif.dndMode,
            favouriteNotifQuietHoursMode = favNotif.quietHoursMode,
            favouriteNotifQuietHoursStartMinutes = favNotif.quietHoursStartMinutes,
            favouriteNotifQuietHoursEndMinutes = favNotif.quietHoursEndMinutes,
            favouriteNotifBrightness = favNotif.brightness,
            favouriteNotifSpeed = favNotif.speed,
            messageContactRules = readMessageRules(prefs[KEY_MESSAGE_CONTACT_RULES_JSON]),
            appRules = readAppRules(prefs[KEY_APP_RULES_JSON]),
            textRules = readTextRules(prefs[KEY_TEXT_RULES_JSON]),
            messageRuleSort = enumOr(prefs[KEY_MESSAGE_CONTACT_RULES_SORT], d.messageRuleSort),
            appRuleSort = enumOr(prefs[KEY_APP_RULES_SORT], d.appRuleSort),
            battery = BatterySettings.fromJson(prefs[KEY_BATTERY_JSON]),
            gemini = GeminiSettings.fromJson(prefs[KEY_GEMINI_JSON]),
            dndIndicator = DndIndicatorSettings.fromJson(prefs[KEY_DND_INDICATOR_JSON]),
            cameraLight = CameraLightSettings.fromJson(prefs[KEY_CAMERA_LIGHT_JSON]),
            channelOrder = readChannelOrder(prefs)
        )
    }

    private fun readContactRules(raw: String?): List<ContactRule> {
        val parsed = parseRuleArray(raw, lastGoodContactRules, ContactRule::fromJson)
        lastGoodContactRules = parsed
        return parsed
    }

    private fun readMessageRules(raw: String?): List<MessageContactRule> {
        val parsed = parseRuleArray(raw, lastGoodMessageRules, MessageContactRule::fromJson)
        lastGoodMessageRules = parsed
        return parsed
    }

    private fun readAppRules(raw: String?): List<AppNotificationRule> {
        val parsed = parseRuleArray(raw, lastGoodAppRules, AppNotificationRule::fromJson)
        lastGoodAppRules = parsed
        return parsed
    }

    private fun readTextRules(raw: String?): List<TextNotificationRule> {
        val parsed = parseRuleArray(raw, lastGoodTextRules, TextNotificationRule::fromJson)
        lastGoodTextRules = parsed
        return parsed
    }
}

/** Stored as the notification duration when Newest only should stay lit until dismissal. */
const val NOTIFICATION_DURATION_UNTIL_DISMISSED = 0

data class SettingsSnapshot(
    val isOnlyWhenFaceDown: Boolean,
    val suppressDuringDnd: Boolean,
    val pocketMode: Boolean,
    // Everything but the recording light stays dark while a rear camera is open.
    val cameraHold: Boolean,
    // Opt-in external broadcast hook for Tasker, MacroDroid, and Home Assistant.
    val automationIntentsEnabled: Boolean,
    val quietHoursEnabled: Boolean,
    val quietHoursStartMinutes: Int,
    val quietHoursEndMinutes: Int,
    val quietHoursSchedule: QuietHoursSchedule = QuietHoursSchedule(),
    val isCallLightsEnabled: Boolean,
    val contactRules: List<ContactRule>,
    val callRuleSort: RuleSort,
    val isOtherContactsEnabled: Boolean,
    val otherContactsColor: Long,
    val otherContactsPattern: PatternMode,
    val otherContactsFaceDownMode: FaceDownMode,
    val otherContactsDndMode: DndMode,
    val otherContactsQuietHoursMode: QuietHoursMode,
    val otherContactsQuietHoursStartMinutes: Int?,
    val otherContactsQuietHoursEndMinutes: Int?,
    val otherContactsBrightness: Float,
    val otherContactsSpeed: Float,
    val isFavouriteCallsEnabled: Boolean,
    val favouriteCallsColor: Long,
    val favouriteCallsPattern: PatternMode,
    val favouriteCallsFaceDownMode: FaceDownMode,
    val favouriteCallsDndMode: DndMode,
    val favouriteCallsQuietHoursMode: QuietHoursMode,
    val favouriteCallsQuietHoursStartMinutes: Int?,
    val favouriteCallsQuietHoursEndMinutes: Int?,
    val favouriteCallsBrightness: Float,
    val favouriteCallsSpeed: Float,
    val isUnknownNumbersEnabled: Boolean,
    val unknownNumbersColor: Long,
    val unknownNumbersPattern: PatternMode,
    val unknownNumbersFaceDownMode: FaceDownMode,
    val unknownNumbersDndMode: DndMode,
    val unknownNumbersQuietHoursMode: QuietHoursMode,
    val unknownNumbersQuietHoursStartMinutes: Int?,
    val unknownNumbersQuietHoursEndMinutes: Int?,
    val unknownNumbersBrightness: Float,
    val unknownNumbersSpeed: Float,
    val isMissedCallsEnabled: Boolean,
    val missedCallsColor: Long,
    val missedCallsPattern: PatternMode,
    val missedCallsFaceDownMode: FaceDownMode,
    val missedCallsDndMode: DndMode,
    val missedCallsQuietHoursMode: QuietHoursMode,
    val missedCallsQuietHoursStartMinutes: Int?,
    val missedCallsQuietHoursEndMinutes: Int?,
    val missedCallsBrightness: Float,
    val missedCallsSpeed: Float,
    val isInCallEnabled: Boolean,
    val inCallColor: Long,
    val inCallPattern: PatternMode,
    val inCallFaceDownMode: FaceDownMode,
    val inCallDndMode: DndMode,
    val inCallQuietHoursMode: QuietHoursMode,
    val inCallQuietHoursStartMinutes: Int?,
    val inCallQuietHoursEndMinutes: Int?,
    val inCallBrightness: Float,
    val inCallSpeed: Float,
    val isNotificationsEnabled: Boolean,
    val notificationDurationSeconds: Int,
    val multiAlertMode: MultiAlertMode,
    val splitAnimation: SplitAnimation,
    val splitLook: SplitLook,
    val splitSpeed: Float,
    // Off by default, so the split ring keeps going straight to its arcs until opted in.
    val splitAnnounceNew: Boolean = false,
    val isDefaultNotifEnabled: Boolean,
    val defaultNotifColor: Long,
    val defaultNotifPattern: PatternMode,
    val defaultNotifFaceDownMode: FaceDownMode,
    val isDefaultNotifAutoColor: Boolean,
    val defaultNotifDndMode: DndMode,
    val defaultNotifQuietHoursMode: QuietHoursMode,
    val defaultNotifQuietHoursStartMinutes: Int?,
    val defaultNotifQuietHoursEndMinutes: Int?,
    val defaultNotifBrightness: Float,
    val defaultNotifSpeed: Float,
    val isFavouriteNotifEnabled: Boolean,
    val favouriteNotifColor: Long,
    val favouriteNotifPattern: PatternMode,
    val favouriteNotifFaceDownMode: FaceDownMode,
    val favouriteNotifDndMode: DndMode,
    val favouriteNotifQuietHoursMode: QuietHoursMode,
    val favouriteNotifQuietHoursStartMinutes: Int?,
    val favouriteNotifQuietHoursEndMinutes: Int?,
    val favouriteNotifBrightness: Float,
    val favouriteNotifSpeed: Float,
    val messageContactRules: List<MessageContactRule>,
    val appRules: List<AppNotificationRule>,
    // Checked in saved order, so the first matching rule wins; there is no sort for them.
    val textRules: List<TextNotificationRule> = emptyList(),
    val messageRuleSort: RuleSort,
    val appRuleSort: RuleSort,
    val battery: BatterySettings,
    val gemini: GeminiSettings = GeminiSettings(),
    val dndIndicator: DndIndicatorSettings = DndIndicatorSettings(),
    val cameraLight: CameraLightSettings = CameraLightSettings(),
    // Which channel goes over which on the ring, highest first.
    val channelOrder: List<LightChannel> = LightChannel.DEFAULT_ORDER
) {
    /** CYCLE and SPLIT both keep every waiting alert queued; only LATEST uses the timed single alert. */
    val isCycleNotifications: Boolean get() = multiAlertMode.keepsQueue

    /** The Conditions page's quiet window for each day, Monday first. */
    fun quietHoursWeek(weekendDays: Set<DayOfWeek>): List<QuietWindow> =
        quietHoursSchedule.week(QuietWindow(quietHoursStartMinutes, quietHoursEndMinutes), weekendDays)

    fun findRuleForContactName(contactName: String): ContactRule? =
        firstEnabledNameMatch(contactName, contactRules, ContactRule::name, ContactRule::isEnabled)

    fun findMessageRuleForSender(senderName: String): MessageContactRule? =
        firstEnabledNameMatch(senderName, messageContactRules, MessageContactRule::name, MessageContactRule::isEnabled)

    fun findTextRule(packageName: String, title: String?, messages: List<String>): TextNotificationRule? =
        textRules.firstOrNull { it.isEnabled && it.match.matches(packageName, title, messages) }

    fun findRuleForPackage(packageName: String): AppNotificationRule? {
        if (packageName.isBlank()) return null
        return appRules.firstOrNull { it.isEnabled && it.packageName.equals(packageName, ignoreCase = true) }
    }
}

/**
 * The single source of truth for every setting's default value, shared by
 * [AppStore.buildSnapshot]'s per-key fallbacks and [com.mwilky.hilight.plus.ui.HomeViewModel]'s
 * initial UI state, so the two can't silently drift apart.
 */
val DEFAULT_SETTINGS_SNAPSHOT = SettingsSnapshot(
    isOnlyWhenFaceDown = false,
    suppressDuringDnd = false,
    pocketMode = true,
    cameraHold = true,
    automationIntentsEnabled = false,
    quietHoursEnabled = false,
    quietHoursStartMinutes = 22 * 60,
    quietHoursEndMinutes = 7 * 60,
    isCallLightsEnabled = true,
    contactRules = emptyList(),
    callRuleSort = RuleSort.ADDED,
    isOtherContactsEnabled = true,
    otherContactsColor = 0xFF4285F4,
    otherContactsPattern = PatternMode.PULSE,
    otherContactsFaceDownMode = FaceDownMode.INHERIT,
    otherContactsDndMode = DndMode.INHERIT,
    otherContactsQuietHoursMode = QuietHoursMode.INHERIT,
    otherContactsQuietHoursStartMinutes = null,
    otherContactsQuietHoursEndMinutes = null,
    otherContactsBrightness = DEFAULT_BRIGHTNESS,
    otherContactsSpeed = DEFAULT_SPEED,
    // Favourites are off by default so existing installs keep their current lighting until opted in.
    isFavouriteCallsEnabled = false,
    favouriteCallsColor = 0xFFFFD600,
    favouriteCallsPattern = PatternMode.PULSE,
    favouriteCallsFaceDownMode = FaceDownMode.INHERIT,
    favouriteCallsDndMode = DndMode.INHERIT,
    favouriteCallsQuietHoursMode = QuietHoursMode.INHERIT,
    favouriteCallsQuietHoursStartMinutes = null,
    favouriteCallsQuietHoursEndMinutes = null,
    favouriteCallsBrightness = DEFAULT_BRIGHTNESS,
    favouriteCallsSpeed = DEFAULT_SPEED,
    isUnknownNumbersEnabled = true,
    unknownNumbersColor = 0xFFFBBC05,
    unknownNumbersPattern = PatternMode.PULSE,
    unknownNumbersFaceDownMode = FaceDownMode.INHERIT,
    unknownNumbersDndMode = DndMode.INHERIT,
    unknownNumbersQuietHoursMode = QuietHoursMode.INHERIT,
    unknownNumbersQuietHoursStartMinutes = null,
    unknownNumbersQuietHoursEndMinutes = null,
    unknownNumbersBrightness = DEFAULT_BRIGHTNESS,
    unknownNumbersSpeed = DEFAULT_SPEED,
    // Off by default so missed-call notifications keep following notification rules until opted in.
    isMissedCallsEnabled = false,
    missedCallsColor = 0xFFFF6D00,
    missedCallsPattern = PatternMode.PULSE,
    missedCallsFaceDownMode = FaceDownMode.INHERIT,
    missedCallsDndMode = DndMode.INHERIT,
    missedCallsQuietHoursMode = QuietHoursMode.INHERIT,
    missedCallsQuietHoursStartMinutes = null,
    missedCallsQuietHoursEndMinutes = null,
    missedCallsBrightness = DEFAULT_BRIGHTNESS,
    missedCallsSpeed = DEFAULT_SPEED,
    // Off until switched on; then a green breathe at full brightness and its own pace. A dim, slow
    // fade only has a few levels to step through and shows them.
    isInCallEnabled = false,
    inCallColor = 0xFF00C853,
    inCallPattern = PatternMode.BREATHE,
    inCallFaceDownMode = FaceDownMode.INHERIT,
    inCallDndMode = DndMode.INHERIT,
    inCallQuietHoursMode = QuietHoursMode.INHERIT,
    inCallQuietHoursStartMinutes = null,
    inCallQuietHoursEndMinutes = null,
    inCallBrightness = DEFAULT_BRIGHTNESS,
    inCallSpeed = DEFAULT_SPEED,
    isNotificationsEnabled = true,
    notificationDurationSeconds = 30,
    multiAlertMode = MultiAlertMode.LATEST,
    splitAnimation = SplitAnimation.BREATHE,
    splitLook = SplitLook(),
    splitSpeed = DEFAULT_SPEED,
    isDefaultNotifEnabled = true,
    defaultNotifColor = 0xFFFFFFFF,
    defaultNotifPattern = PatternMode.PULSE,
    defaultNotifFaceDownMode = FaceDownMode.INHERIT,
    isDefaultNotifAutoColor = true,
    defaultNotifDndMode = DndMode.INHERIT,
    defaultNotifQuietHoursMode = QuietHoursMode.INHERIT,
    defaultNotifQuietHoursStartMinutes = null,
    defaultNotifQuietHoursEndMinutes = null,
    defaultNotifBrightness = DEFAULT_BRIGHTNESS,
    defaultNotifSpeed = DEFAULT_SPEED,
    isFavouriteNotifEnabled = false,
    favouriteNotifColor = 0xFFFFD600,
    favouriteNotifPattern = PatternMode.PULSE,
    favouriteNotifFaceDownMode = FaceDownMode.INHERIT,
    favouriteNotifDndMode = DndMode.INHERIT,
    favouriteNotifQuietHoursMode = QuietHoursMode.INHERIT,
    favouriteNotifQuietHoursStartMinutes = null,
    favouriteNotifQuietHoursEndMinutes = null,
    favouriteNotifBrightness = DEFAULT_BRIGHTNESS,
    favouriteNotifSpeed = DEFAULT_SPEED,
    messageContactRules = emptyList(),
    appRules = emptyList(),
    messageRuleSort = RuleSort.ADDED,
    appRuleSort = RuleSort.ADDED,
    battery = BatterySettings()
)

private inline fun <reified T : Enum<T>> enumOr(raw: String?, default: T): T {
    if (raw.isNullOrBlank()) return default
    return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
}

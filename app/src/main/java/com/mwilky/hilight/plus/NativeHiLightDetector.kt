package com.mwilky.hilight.plus

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/**
 * Native favourite-caller lighting read from Settings.Secure.
 * Unknown (unread) is not treated as disabled.
 */
data class StockHiLightState(
    val favoriteCallsActive: Boolean = false,
    val known: Boolean = false,
    // Stock Gemini feedback (listening, thinking, replying), read separately.
    val geminiFeedbackActive: Boolean = false,
    val geminiKnown: Boolean = false,
    // Stock "Messages from favourites", only on builds that have the toggle (see [favoriteMessagesAvailable]).
    val favoriteMessagesActive: Boolean = false,
    val favoriteMessagesKnown: Boolean = false,
    val favoriteMessagesAvailable: Boolean = false,
    // Whether this phone's Settings has the stock HiLight switches at all. GrapheneOS doesn't.
    val hasStockSettings: Boolean = true
) {
    // Without the switches only a setting that is explicitly on is worth showing.
    val showFavoriteCalls: Boolean get() = hasStockSettings || favoriteCallsActive
    val showGeminiFeedback: Boolean get() = hasStockSettings || geminiFeedbackActive
    val showFavoriteMessages: Boolean get() = favoriteMessagesAvailable && (hasStockSettings || favoriteMessagesActive)
    val showAny: Boolean get() = showFavoriteCalls || showGeminiFeedback || showFavoriteMessages
    val anyActive: Boolean get() = favoriteCallsActive || geminiFeedbackActive || favoriteMessagesActive
}

/**
 * Detects whether native Pixel Favorite Calls is active in Settings.Secure
 * under key `light_animation_favorite_calls_enabled`.
 */
object NativeHiLightDetector {

    private const val TAG = "NativeHiLightDetector"

    const val KEY_FAVORITE_CALLS = "light_animation_favorite_calls_enabled"
    const val KEY_GEMINI_FEEDBACK = "light_animation_feedback_enabled"
    const val KEY_FAVORITE_MESSAGES = "light_animation_favorite_messages_enabled"

    private const val SETTINGS_PACKAGE = "com.android.settings"
    // The stock HiLight page, which only Google's build of Settings has.
    private const val HILIGHT_PAGE = "com.google.android.settings.system.lights.LightAnimationsSettingsActivity"

    // "Messages from favourites" arrived with Android 17 QPR2 (SDK 37.2; QPR1 is 37.1).
    private const val FAVORITE_MESSAGES_SDK_FULL = 37 * 100_000 + 2

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val checkJob = AtomicReference<Job?>(null)
    private val _state = MutableStateFlow(StockHiLightState())
    val state: StateFlow<StockHiLightState> = _state.asStateFlow()

    private var observerRegistered = false
    @Volatile
    private var appContext: Context? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            DebugLog.d(TAG, "ContentObserver triggered with uri: $uri")
            appContext?.let { check(it) }
        }
    }

    fun check(context: Context) {
        val app = context.applicationContext
        appContext = app
        val cr = app.contentResolver

        if (!observerRegistered) {
            try {
                for (key in listOf(KEY_FAVORITE_CALLS, KEY_GEMINI_FEEDBACK, KEY_FAVORITE_MESSAGES)) {
                    val uri = Settings.Secure.getUriFor(key) ?: continue
                    cr.registerContentObserver(uri, true, observer)
                    observerRegistered = true
                    DebugLog.d(TAG, "Registered ContentObserver on Settings.Secure for '$key'")
                }
            } catch (e: Throwable) {
                DebugLog.w(TAG, "Failed to register ContentObserver: $e")
            }
        }

        val job = scope.launch {
            _state.value = readFavoriteCalls(app)
        }
        checkJob.getAndSet(job)?.cancel()
    }

    private fun readFavoriteCalls(app: Context): StockHiLightState {
        val buildHasMessages = Build.VERSION.SDK_INT_FULL >= FAVORITE_MESSAGES_SDK_FULL
        val hasStockSettings = hasStockSettings(app)
        if (app is Application) {
            val bridge = DaemonBridge.get(app)
            if (bridge.isConnected()) {
                val value = bridge.getSecureString(KEY_FAVORITE_CALLS)
                val gemini = bridge.getSecureString(KEY_GEMINI_FEEDBACK)
                val messages = bridge.getSecureString(KEY_FAVORITE_MESSAGES)
                val parsed = stockHiLightState(value, gemini, messages, buildHasMessages, hasStockSettings)
                DebugLog.i(TAG, "Privileged read: '$KEY_FAVORITE_CALLS'='$value', '$KEY_GEMINI_FEEDBACK'='$gemini', '$KEY_FAVORITE_MESSAGES'='$messages' => $parsed")
                return parsed
            }
        }
        return stockHiLightState(null, null, null, buildHasMessages, hasStockSettings)
    }

    /**
     * Whether Settings has the stock HiLight switches. Google's build of Settings always counts, so
     * a renamed page doesn't silence the warnings on a stock Pixel.
     */
    private fun hasStockSettings(app: Context): Boolean {
        val pm = app.packageManager
        val hasPage = try {
            pm.getActivityInfo(ComponentName(SETTINGS_PACKAGE, HILIGHT_PAGE), 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
        if (hasPage) return true
        return try {
            pm.getApplicationInfo(SETTINGS_PACKAGE, 0).className?.startsWith("com.google.") == true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun openHiLightSettings(context: Context) {
        val intents = listOf(
            Intent().apply {
                component = ComponentName(SETTINGS_PACKAGE, HILIGHT_PAGE)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            },
            Intent().apply {
                component = ComponentName(SETTINGS_PACKAGE, "com.android.settings.Settings\$SystemDashboardActivity")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            },
            Intent(Settings.ACTION_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        )

        for (intent in intents) {
            try {
                context.startActivity(intent)
                return
            } catch (_: Throwable) {
            }
        }
    }
}

/**
 * The stock settings from their raw values. Where Settings doesn't have the switches, a key that was
 * never written means there is no such setting, not the stock default of on.
 */
internal fun stockHiLightState(
    calls: String?,
    gemini: String?,
    messages: String?,
    buildHasMessages: Boolean,
    hasStockSettings: Boolean
): StockHiLightState {
    fun orOff(value: String?) = if (!hasStockSettings && value != null && value.isBlank()) "0" else value
    return parseFavoriteCallsSetting(orOff(calls))
        .withGeminiFeedback(orOff(gemini))
        .withFavoriteMessages(messages, buildHasMessages && hasStockSettings)
        .copy(hasStockSettings = hasStockSettings)
}

/** Adds the stock Gemini feedback setting, read the same way as favourite calls. */
internal fun StockHiLightState.withGeminiFeedback(value: String?): StockHiLightState {
    val parsed = parseFavoriteCallsSetting(value)
    return copy(geminiFeedbackActive = parsed.favoriteCallsActive, geminiKnown = parsed.known)
}

/**
 * Adds the stock "Messages from favourites" setting. Unlike favourite calls, Settings shows it off
 * until the user first turns it on, so an unwritten key means off. On builds without the toggle it
 * only counts once the key has a value.
 */
internal fun StockHiLightState.withFavoriteMessages(value: String?, buildHasToggle: Boolean): StockHiLightState {
    if (!buildHasToggle && value.isNullOrBlank()) return this
    val parsed = if (value != null && value.isBlank()) StockHiLightState(known = true) else parseFavoriteCallsSetting(value)
    return copy(
        favoriteMessagesActive = parsed.favoriteCallsActive,
        favoriteMessagesKnown = parsed.known,
        favoriteMessagesAvailable = true
    )
}

/**
 * The stock keys aren't written until the user first toggles them, and Settings shows them on by
 * default, so a successful read that finds no value (empty) means on. A failed read (null) stays
 * unknown.
 */
internal fun parseFavoriteCallsSetting(value: String?): StockHiLightState {
    if (value == null) return StockHiLightState(known = false)
    if (value.isBlank()) return StockHiLightState(favoriteCallsActive = true, known = true)
    val active = value == "1" || value.equals("true", ignoreCase = true)
    return StockHiLightState(favoriteCallsActive = active, known = true)
}

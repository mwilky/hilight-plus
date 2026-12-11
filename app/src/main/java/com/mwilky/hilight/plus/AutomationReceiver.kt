package com.mwilky.hilight.plus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives opt-in automation broadcasts from Tasker, MacroDroid, and Home Assistant Companion App.
 * Does nothing unless the user explicitly enables external intents in Settings and holds an active
 * trial or full licence.
 */
class AutomationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val extras = intent.extras?.let { Bundle(it) }

        scope.launch {
            try {
                handle(appContext, action, extras)
            } catch (t: Throwable) {
                DebugLog.w(TAG, "Automation intent failed ($action): ${t.message}", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handle(context: Context, action: String, extras: Bundle?) {
        val controller = LightController.get(context)
        val snapshot = controller.store.snapshot()
        if (!snapshot.automationIntentsEnabled) {
            DebugLog.d(TAG, "Ignoring $action: external intents disabled in Settings")
            return
        }
        if (!controller.licensing.isEntitled.value) {
            DebugLog.d(TAG, "Ignoring $action: trial expired")
            return
        }

        when (action) {
            AutomationIntents.ACTION_TRIGGER_LIGHT -> {
                val req = AutomationIntents.parseTrigger(
                    pattern = extras?.getString(AutomationIntents.EXTRA_PATTERN),
                    color = extras?.anyNumberOrString(AutomationIntents.EXTRA_COLOR),
                    durationSec = extras?.anyNumberOrString(AutomationIntents.EXTRA_DURATION_SEC),
                    brightness = extras?.anyNumberOrString(AutomationIntents.EXTRA_BRIGHTNESS),
                    speed = extras?.anyNumberOrString(AutomationIntents.EXTRA_SPEED),
                    respectConditions = extras?.anyBooleanOrString(AutomationIntents.EXTRA_RESPECT_CONDITIONS)
                )
                if (req.pattern == PatternMode.OFF) {
                    controller.stopAutomation()
                    return
                }
                controller.triggerAutomation(
                    pattern = req.pattern,
                    color = req.color,
                    brightness = req.brightness,
                    speed = req.speed,
                    durationMs = req.durationMs,
                    requiresFaceDown = req.respectConditions && snapshot.isOnlyWhenFaceDown,
                    dndMode = if (req.respectConditions) DndMode.INHERIT else DndMode.ALWAYS,
                    quietHoursMode = if (req.respectConditions) QuietHoursMode.INHERIT else QuietHoursMode.ALWAYS,
                    respectConditions = req.respectConditions
                )
            }

            AutomationIntents.ACTION_STOP_LIGHT -> {
                controller.stopAutomation()
            }

            AutomationIntents.ACTION_PAUSE_LIGHTS -> {
                val req = AutomationIntents.parsePause(
                    features = extras?.getString(AutomationIntents.EXTRA_FEATURES),
                    minutes = extras?.anyNumberOrString(AutomationIntents.EXTRA_MINUTES),
                    untilMorning = extras?.anyBooleanOrString(AutomationIntents.EXTRA_UNTIL_MORNING)
                )
                val now = System.currentTimeMillis()
                val untilMillis = when {
                    req.untilMorning -> {
                        val main = QuietWindow(snapshot.quietHoursStartMinutes, snapshot.quietHoursEndMinutes)
                        val week = snapshot.quietHoursSchedule.week(main, localeWeekendDays())
                        val morning = pauseMorningMinutes(
                            snapshot.quietHoursEnabled,
                            week,
                            currentWeekMinutes(now)
                        )
                        nextTimeOfDayMillis(now, morning)
                    }
                    req.minutes != null -> now + req.minutes * 60_000L
                    else -> PauseState.UNTIL_RESUMED
                }
                DebugLog.i(TAG, "Automation pause: features=${PauseFeature.encode(req.features)}, until=$untilMillis")
                controller.store.setPause(req.features, untilMillis)
            }

            AutomationIntents.ACTION_RESUME_LIGHTS -> {
                DebugLog.i(TAG, "Automation resume")
                controller.store.endPause()
            }
        }
    }

    private fun Bundle.anyNumberOrString(key: String): Any? {
        if (!containsKey(key)) return null
        getString(key)?.let { return it }
        val asInt = getInt(key, Int.MIN_VALUE)
        if (asInt != Int.MIN_VALUE) return asInt
        val asLong = getLong(key, Long.MIN_VALUE)
        if (asLong != Long.MIN_VALUE) return asLong
        val asFloat = getFloat(key, Float.NaN)
        if (!asFloat.isNaN()) return asFloat
        val asDouble = getDouble(key, Double.NaN)
        if (!asDouble.isNaN()) return asDouble
        return null
    }

    private fun Bundle.anyBooleanOrString(key: String): Any? {
        if (!containsKey(key)) return null
        getString(key)?.let { return it }
        val whenFalse = getBoolean(key, false)
        val whenTrue = getBoolean(key, true)
        return if (whenFalse == whenTrue) whenFalse else null
    }

    private fun currentWeekMinutes(nowMillis: Long): Int {
        val dt = java.time.Instant.ofEpochMilli(nowMillis).atZone(java.time.ZoneId.systemDefault())
        return (dt.dayOfWeek.value - 1) * 24 * 60 + dt.hour * 60 + dt.minute
    }

    companion object {
        private const val TAG = "AutomationReceiver"
        private val SUPPORTED_ACTIONS = setOf(
            AutomationIntents.ACTION_TRIGGER_LIGHT,
            AutomationIntents.ACTION_STOP_LIGHT,
            AutomationIntents.ACTION_PAUSE_LIGHTS,
            AutomationIntents.ACTION_RESUME_LIGHTS
        )
        private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    }
}

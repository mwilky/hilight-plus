package com.mwilky.hilight.plus.core

import android.annotation.SuppressLint
import android.os.SystemClock
import com.mwilky.hilight.plus.BatteryPattern
import com.mwilky.hilight.plus.DebugLog
import com.mwilky.hilight.plus.DndMode
import com.mwilky.hilight.plus.GeminiState
import com.mwilky.hilight.plus.LowBatteryPattern
import com.mwilky.hilight.plus.PauseFeature
import com.mwilky.hilight.plus.PauseState
import com.mwilky.hilight.plus.QuietHoursMode
import com.mwilky.hilight.plus.QuietWindow
import com.mwilky.hilight.plus.SplitAnimation
import com.mwilky.hilight.plus.SplitLook
import com.mwilky.hilight.plus.clampBrightness
import com.mwilky.hilight.plus.currentMinutesOfWeek

/**
 * Clean, lightweight render engine driving the Pixel 11 rear LEDs.
 * Supports multi-notification cyclic rendering across active unread alerts.
 *
 * Whatever the ring should show is handed to the lights hardware as one looping [RingEffect]
 * when it changes, and the hardware plays it by itself, including while the CPU sleeps. The loop
 * then only wakes for state changes and timers. Without effect support it falls back to pushing
 * frames at ~30 FPS.
 */
class LightEngine {

    /** Visual appearance of a pattern-rendered layer. */
    data class AlertLook(
        val pattern: String,
        val color: Long,
        val brightness: Float,
        val speedMs: Long
    )

    /** Visibility gates evaluated against live device orientation, DND, and quiet hours. */
    data class AlertConditions(
        val requiresFaceDown: Boolean = false,
        val dndMode: DndMode = DndMode.ALWAYS,
        val quietHoursMode: QuietHoursMode = QuietHoursMode.ALWAYS,
        val quietStartOverride: Int? = null,
        val quietEndOverride: Int? = null
    )

    data class QueuedAlert(
        val key: String,
        val look: AlertLook,
        val expiresAtMs: Long,
        val conditions: AlertConditions
    )

    private val lights = PixelLightsManager()
    private val renderer = PatternRenderer()
    private val lock = Any()

    @Volatile
    private var running = false
    private var renderThread: Thread? = null

    // State
    private var sessionPriority = 10
    // The priority the lights session is opened at: [sessionPriority], or above the camera's
    // mute while the recording light shows.
    private var openPriority = sessionPriority
    private var deviceFaceDown = false
    private var dndActive = false
    private var dndSuppressEnabled = false
    private var quietHoursEnabled = false
    // Monday first, as the app sends it.
    private var quietHoursWeek = List(7) { QuietWindow(22 * 60, 7 * 60) }
    // A pause from the tile or the app keeps its features dark until it runs out. Whether the
    // last tick had one in force, so the moment it runs out is handled once.
    private var pause: PauseState? = null
    private var pauseInForce = false
    // The ring sits round the rear lenses, so while any app has a rear camera open it stays
    // dark, as if everything were paused, rather than tint photos or video.
    private var rearCameraActive = false
    // Whether an open rear camera keeps everything but the recording light dark.
    private var cameraHoldEnabled = true
    // Lit in a pocket or bag, the ring only glows through fabric, so it stays dark the same way.
    // Alerts keep waiting and show once the phone comes out.
    private var inPocket = false

    private data class BatteryConfig(
        val enabled: Boolean,
        val chargingPattern: BatteryPattern,
        val lowPattern: LowBatteryPattern,
        val autoColor: Boolean,
        val color: Long,
        val showCharging: Boolean,
        val lowWarningEnabled: Boolean,
        val lowThresholdPercent: Int,
        val fullTimeoutMinutes: Int?,
        val overridesNotifications: Boolean,
        val conditions: AlertConditions
    )

    // Battery indicator layer: renders in the idle slot beneath calls and (unless configured to
    // override them) notifications. Null config means the feature hasn't been set up / is off.
    private var batteryConfig: BatteryConfig? = null
    private var batteryLevel = 100
    private var batteryCharging = false
    private var batteryFull = false
    private var batteryFullSinceMs: Long? = null

    // The battery layer is the only thing that renders indefinitely, so it must never be left
    // holding the LEDs on a reading the app can no longer update - if the app process dies or
    // the binder drops while charging, nothing would otherwise turn them off. The app heartbeats
    // the battery state; once that stops arriving, the layer goes dark on its own.
    private var batteryStateUpdatedAtMs = 0L

    private data class CallAlert(
        val look: AlertLook,
        val startedAtMs: Long,
        val conditions: AlertConditions
    )

    // Incoming calls override notification output without deleting its state.
    private var incomingCallAlert: CallAlert? = null

    // The "on a call" look, shown while a call is under way. The app repeats it as a heartbeat;
    // once that stops (the app died mid-call), it goes dark by itself after [IN_CALL_STALE_MS].
    private var inCallAlert: CallAlert? = null
    private var inCallUpdatedAtMs = 0L

    private data class RecordingLight(
        val look: AlertLook,
        val startedAtMs: Long
    )

    // The recording light, shown while a rear camera records video: the one thing that may light
    // the ring while the camera is open. It goes when the camera closes, and the app repeats it as
    // a heartbeat, so it also goes dark by itself after [RECORDING_STALE_MS] if the app dies.
    private var recordingLight: RecordingLight? = null
    private var recordingUpdatedAtMs = 0L

    private data class DirectAlert(
        val look: AlertLook,
        val conditions: AlertConditions
    )

    // Standard-mode notification / transient alert state.
    private var directAlert: DirectAlert? = null
    private val directAlertTimer = PausableAlertTimer()
    /** When an untimed latest-only alert began; it then lasts until cleared. Null for a timed one. */
    private var directAlertSinceMs: Long? = null

    private data class TestAlert(
        val look: AlertLook,
        val startedAtMs: Long,
        val expiresAtMs: Long,
        // Set when previewing the split ring instead of a pattern.
        val split: SplitTest? = null
    )

    private data class SplitTest(val colors: List<Long>, val animation: SplitAnimation, val look: SplitLook, val speed: Float)

    // In-app "test on LEDs" preview. Takes top render priority and ignores face-down/DND/quiet-hours
    // gating, but never touches the notification queue or direct alert state, so it can't disturb them.
    private var testAlert: TestAlert? = null

    private data class AutomationAlert(
        val look: AlertLook,
        val startedAtMs: Long,
        val expiresAtMs: Long,
        val conditions: AlertConditions,
        val respectConditions: Boolean
    )

    // External automation trigger (Tasker / MacroDroid / Home Assistant). Bounded by a strict
    // timeout and yields to test previews, recording indicator, DND flash, and ringing calls.
    private var automationAlert: AutomationAlert? = null

    /** How the ring looks during one Gemini state, and the conditions it shows under. */
    data class GeminiLookSpec(
        val look: AlertLook,
        val conditions: AlertConditions
    )

    // Taking over from stock Gemini feedback: what Gemini is doing, when it started, and how each
    // state looks. Sits above notifications and battery and below calls. A state its conditions
    // hide leaves the ring to whatever is beneath.
    private var geminiEnabled = false
    private var geminiLooks: Map<GeminiState, GeminiLookSpec> = emptyMap()
    private var geminiState: GeminiState? = null
    private var geminiStateSinceMs = 0L

    /** The Do Not Disturb indicator: its look while DND is on, and when it may show. */
    data class DndIndicatorSpec(
        val showIndicator: Boolean,
        val look: AlertLook,
        // How long after DND turns on the look stays; null for as long as it's on.
        val showForMs: Long?,
        val flashOnChange: Boolean,
        val overridesBattery: Boolean,
        val conditions: AlertConditions
    )

    // Do Not Disturb indicator layer: its look shares the idle slot with the battery layer, beneath
    // calls, Gemini and notifications; its brief on/off flash goes over all but calls. Null when
    // the feature is off.
    private var dndIndicator: DndIndicatorSpec? = null
    // Whether the app has reported DND since this process started: the first report only catches
    // up with how things already were, so it never flashes.
    private var dndKnown = false
    private var dndActiveSinceMs = 0L
    // Like the battery layer, the indicator can stay on for hours, so it goes dark by itself once
    // the app stops confirming DND is still on: nothing else could turn it off if the app died.
    private var dndStateUpdatedAtMs = 0L

    private data class DndFlash(val turningOn: Boolean, val startedAtMs: Long)

    private var dndFlash: DndFlash? = null

    // Multi-Notification Cyclic Queue
    /** A running timer: [totalMs] long, ending at [endsAtMs] on the elapsed-realtime clock. */
    private data class Countdown(
        val key: String,
        val totalMs: Long,
        val endsAtMs: Long,
        val conditions: AlertConditions
    )

    /** A progress bar [fraction] done, in an app rule's [color], last sent at [updatedAtMs]. */
    private data class Fill(
        val key: String,
        val fraction: Float,
        val color: Long,
        val brightness: Float,
        val conditions: AlertConditions,
        val updatedAtMs: Long
    )

    // The progress slot holds a countdown or a fill, never both. A countdown holds its own end
    // time, so it goes dark on time even if the app never clears it; a fill has no end, so it
    // goes dark when the app stops repeating it.
    private var countdown: Countdown? = null
    private var fill: Fill? = null
    private var nextCountdownStepAtMs: Long? = null
    // A long countdown goes to the hardware in parts: when the part last sent runs out.
    private var countdownEffectEndsAtMs: Long? = null
    private var countdownParts = 0

    private val activeAlerts = mutableListOf<QueuedAlert>()
    private var currentAlertIndex = 0
    private var cycleStartTimeMs = 0L
    private var needsSessionReset = false

    // Split-ring display of the queue: with two or more visible alerts each gets its own arc
    // instead of taking turns. A single visible alert still plays its own pattern.
    private var splitRing = false
    private var splitAnimation = SplitAnimation.BREATHE
    private var splitLook = SplitLook()
    private var splitSpeed = 1f
    // The arcs on show and when that set appeared, so a changed set restarts the animation
    // (Spotlight on the newest arc, Rotate with the newest at the top).
    private var splitKeys: List<String>? = null
    private var splitStartedAtMs = 0L
    // Announcing a new arrival: while the split ring is up, a newly posted notification plays one
    // loop of its own pattern before the arcs come back. Which one, and when it was posted.
    private var splitAnnounceNew = false
    // Which channel goes over which, highest first.
    private var channelOrder = LightChannel.DEFAULT_ORDER
    private data class SplitIntro(val key: String, val startedAtMs: Long)
    private var splitIntro: SplitIntro? = null

    // Hardware effects: what the open session is showing, so an effect is only sent when that
    // changes, and whether the render loop is pushing frames (fallback) and so needs to tick fast.
    private var shownEffectKey: List<Any?>? = null
    private var shownEffectInfo: String? = null
    private var effectsFailed = false
    private var framesDriving = true
    private var directGeneration = 0
    private var wakePending = false
    // When the queue's next turn is due, so the loop wakes to send it.
    private var nextTurnAtMs: Long? = null
    // A hidden API, fine here: the engine runs in the shell daemon, outside the app restrictions.
    @SuppressLint("PrivateApi")
    private val forceFramesProperty = runCatching {
        Class.forName("android.os.SystemProperties")
            .getMethod("getBoolean", String::class.java, Boolean::class.javaPrimitiveType)
    }.getOrNull()

    // What the ring was last showing, so each change is logged once rather than every frame.
    private var lastRenderReason: String? = null
    private var lastTickElapsedMs = 0L
    private var lastTickUptimeMs = 0L

    fun start(): Boolean {
        synchronized(lock) {
            if (running) return true
            if (!lights.connect()) {
                DebugLog.e(TAG, "Failed to connect to lights backend")
                return false
            }
            running = true
            renderThread = Thread(::renderLoop, "HiLightPlus-Engine").apply {
                isDaemon = false
                start()
            }
            DebugLog.i(TAG, "LightEngine started with ${lights.ledCount} LEDs")
            return true
        }
    }

    fun stop() {
        synchronized(lock) {
            running = false
            lights.blank()
            renderThread?.interrupt()
            renderThread = null
        }
    }

    val ledCount: Int
        get() = lights.ledCount

    /**
     * Starts a call override until explicitly stopped.
     */
    fun startIncomingCall(
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        requiresFaceDown: Boolean = false,
        dndMode: DndMode = DndMode.ALWAYS,
        quietHoursMode: QuietHoursMode = QuietHoursMode.ALWAYS,
        quietStartOverride: Int? = null,
        quietEndOverride: Int? = null
    ) {
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            incomingCallAlert = CallAlert(
                AlertLook(pattern, color, brightness, speedMs),
                now,
                AlertConditions(requiresFaceDown, dndMode, quietHoursMode, quietStartOverride, quietEndOverride)
            )
            syncNotificationTimer(now)
            needsSessionReset = true
            DebugLog.i(TAG, "startIncomingCall: pattern=$pattern, color=${hex(color)}, requiresFaceDown=$requiresFaceDown, dndMode=$dndMode, quietHoursMode=$quietHoursMode")
            wake()
        }
    }

    /**
     * Shows the "on a call" look until [stopInCall], or until no repeat arrives for
     * [IN_CALL_STALE_MS]. A repeat of the same look keeps its animation running.
     */
    fun startInCall(
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        requiresFaceDown: Boolean,
        dndMode: DndMode,
        quietHoursMode: QuietHoursMode,
        quietStartOverride: Int?,
        quietEndOverride: Int?
    ) {
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            inCallUpdatedAtMs = now
            val current = inCallAlert
            val next = CallAlert(
                AlertLook(pattern, color, brightness, speedMs),
                current?.startedAtMs ?: now,
                AlertConditions(requiresFaceDown, dndMode, quietHoursMode, quietStartOverride, quietEndOverride)
            )
            if (next == current) return
            inCallAlert = next
            needsSessionReset = true
            DebugLog.i(TAG, "startInCall: pattern=$pattern, color=${hex(color)}, requiresFaceDown=$requiresFaceDown, dndMode=$dndMode, quietHoursMode=$quietHoursMode")
            wake()
        }
    }

    /**
     * Shows the recording light until [stopRecordingLight], the rear camera closing, or no repeat
     * for [RECORDING_STALE_MS]. A repeat of the same look keeps its animation running.
     */
    fun startRecordingLight(pattern: String, color: Long, brightness: Float, speedMs: Long) {
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            recordingUpdatedAtMs = now
            val current = recordingLight
            val next = RecordingLight(AlertLook(pattern, color, brightness, speedMs), current?.startedAtMs ?: now)
            if (next == current) return
            recordingLight = next
            needsSessionReset = true
            DebugLog.i(TAG, "startRecordingLight: pattern=$pattern, color=${hex(color)}")
            wake()
        }
    }

    fun stopRecordingLight() {
        synchronized(lock) {
            if (recordingLight == null) return
            recordingLight = null
            recordingUpdatedAtMs = 0L
            DebugLog.i(TAG, "stopRecordingLight")
            needsSessionReset = true
            wake()
        }
    }

    fun stopInCall() {
        synchronized(lock) {
            if (inCallAlert == null) return
            inCallAlert = null
            inCallUpdatedAtMs = 0L
            DebugLog.i(TAG, "stopInCall")
            needsSessionReset = true
            wake()
        }
    }

    fun stopIncomingCall() {
        synchronized(lock) {
            if (incomingCallAlert == null) return
            incomingCallAlert = null
            DebugLog.i(TAG, "stopIncomingCall")
            val now = SystemClock.elapsedRealtime()
            syncNotificationTimer(now)
            cycleStartTimeMs = now
            needsSessionReset = true
            wake()
        }
    }

    /**
     * Replaces the standard-mode notification / transient alert.
     * Existing suppression remains in effect. A [durationMs] of 0 or less lasts until cleared.
     */
    fun triggerAlert(
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        durationMs: Long,
        requiresFaceDown: Boolean = false,
        dndMode: DndMode = DndMode.ALWAYS,
        quietHoursMode: QuietHoursMode = QuietHoursMode.ALWAYS,
        quietStartOverride: Int? = null,
        quietEndOverride: Int? = null
    ) {
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            directAlert = DirectAlert(
                AlertLook(pattern, color, brightness, speedMs),
                AlertConditions(requiresFaceDown, dndMode, quietHoursMode, quietStartOverride, quietEndOverride)
            )
            if (durationMs <= 0L) {
                directAlertSinceMs = now
                directAlertTimer.clear()
            } else {
                directAlertSinceMs = null
                directAlertTimer.start(
                    durationMs = durationMs,
                    nowMs = now,
                    paused = !shouldRunNotificationTimer()
                )
            }
            activeAlerts.clear()
            currentAlertIndex = 0
            needsSessionReset = true
            DebugLog.i(TAG, "triggerAlert: pattern=$pattern, color=$color, durationMs=$durationMs, requiresFaceDown=$requiresFaceDown, dndMode=$dndMode, quietHoursMode=$quietHoursMode")
            directGeneration++
            wake()
        }
    }

    /**
     * Enqueues or updates an alert in the multi-notification cyclic queue.
     */
    fun postAlert(
        key: String,
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        durationMs: Long,
        requiresFaceDown: Boolean = false,
        dndMode: DndMode = DndMode.ALWAYS,
        quietHoursMode: QuietHoursMode = QuietHoursMode.ALWAYS,
        quietStartOverride: Int? = null,
        quietEndOverride: Int? = null
    ) {
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            val expiresAt = if (durationMs <= 0L) Long.MAX_VALUE else now + durationMs
            val conditions = AlertConditions(requiresFaceDown, dndMode, quietHoursMode, quietStartOverride, quietEndOverride)
            val alert = QueuedAlert(
                key = key,
                look = AlertLook(pattern, color, brightness, speedMs),
                expiresAtMs = expiresAt,
                conditions = conditions
            )

            // Remove any existing entry with this key
            activeAlerts.removeAll { it.key == key }
            // Add latest alert to the queue
            activeAlerts.add(alert)

            // If this is the only active alert, start its cycle timer fresh
            if (activeAlerts.size == 1) {
                currentAlertIndex = 0
                cycleStartTimeMs = now
            }
            if (conditions.isNotificationVisible()) {
                needsSessionReset = true
                // Only matters once there are arcs to come back to; a lone alert plays its own
                // pattern anyway. Checked as the ring is drawn, since the others may yet go.
                if (splitRing && splitAnnounceNew) splitIntro = SplitIntro(key, now)
            }
            DebugLog.i(TAG, "postAlert [key=$key]: pattern=$pattern, color=$color, speedMs=$speedMs (queue size=${activeAlerts.size}, requiresFaceDown=$requiresFaceDown, dndMode=$dndMode, quietHoursMode=$quietHoursMode)")
            wake()
        }
    }

    /**
     * Renders a transient preview pattern with top priority, ignoring face-down/DND/quiet-hours
     * gating. Does not touch the notification queue or direct alert, so whatever was playing
     * resumes automatically once the test expires or is cancelled.
     */
    fun testAlert(pattern: String, color: Long, brightness: Float, speedMs: Long, durationMs: Long) {
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            testAlert = TestAlert(AlertLook(pattern, color, brightness, speedMs), now, now + durationMs.coerceIn(0L, MAX_TEST_MS))
            needsSessionReset = true
            DebugLog.i(TAG, "testAlert: pattern=$pattern, color=$color, durationMs=$durationMs")
            wake()
        }
    }

    /**
     * The split ring's version of [testAlert]: [colors] (newest first) as arcs in [animation], on
     * the same test channel, so it expires, cancels and gives the ring back the same way.
     */
    fun testSplit(colors: LongArray, animation: SplitAnimation, look: SplitLook, speed: Float, durationMs: Long) {
        if (colors.isEmpty()) return
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            val split = SplitTest(colors.take(PatternRenderer.MAX_SPLIT_SEGMENTS), animation, look, speed)
            testAlert = TestAlert(AlertLook("split", 0L, 1f, 0L), now, now + durationMs.coerceIn(0L, MAX_TEST_MS), split)
            needsSessionReset = true
            DebugLog.i(TAG, "testSplit: ${split.colors.size} arcs, ${animation.id}, $look, speed=$speed, durationMs=$durationMs")
            wake()
        }
    }

    fun cancelTestAlert() {
        synchronized(lock) {
            if (testAlert == null) return
            testAlert = null
            needsSessionReset = true
            DebugLog.i(TAG, "cancelTestAlert")
            wake()
        }
    }

    /**
     * Plays a finite external automation trigger (Tasker, MacroDroid, Home Assistant) without
     * disturbing queued notifications or background layers. Always expires within [MAX_AUTOMATION_MS].
     */
    fun triggerAutomation(
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        durationMs: Long,
        requiresFaceDown: Boolean = false,
        dndMode: DndMode = DndMode.INHERIT,
        quietHoursMode: QuietHoursMode = QuietHoursMode.INHERIT,
        respectConditions: Boolean = true
    ) {
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            val boundedMs = durationMs.coerceIn(MIN_AUTOMATION_MS, MAX_AUTOMATION_MS)
            automationAlert = AutomationAlert(
                look = AlertLook(pattern, color, brightness, speedMs),
                startedAtMs = now,
                expiresAtMs = now + boundedMs,
                conditions = AlertConditions(requiresFaceDown, dndMode, quietHoursMode),
                respectConditions = respectConditions
            )
            needsSessionReset = true
            DebugLog.i(TAG, "triggerAutomation: pattern=$pattern, color=${hex(color)}, durationMs=$boundedMs, respectConditions=$respectConditions")
            wake()
        }
    }

    fun stopAutomation() {
        synchronized(lock) {
            if (automationAlert == null) return
            automationAlert = null
            needsSessionReset = true
            DebugLog.i(TAG, "stopAutomation")
            wake()
        }
    }

    /** Replaces the Gemini looks. Turning the feature off drops any state on show. */
    fun setGeminiConfig(enabled: Boolean, looks: Map<GeminiState, GeminiLookSpec>) {
        synchronized(lock) {
            geminiEnabled = enabled
            geminiLooks = looks
            if (!enabled) geminiState = null
            needsSessionReset = true
            wake()
            DebugLog.i(TAG, "setGeminiConfig: enabled=$enabled, looks=${looks.keys.map { it.id }}")
        }
    }

    /** What Gemini is doing now, from its log; null when idle. */
    fun setGeminiState(state: GeminiState?) {
        synchronized(lock) {
            if (geminiState == state) return
            geminiState = if (geminiEnabled) state else null
            geminiStateSinceMs = SystemClock.elapsedRealtime()
            needsSessionReset = true
            wake()
        }
    }

    fun setDeviceFaceDown(faceDown: Boolean) {
        synchronized(lock) {
            if (deviceFaceDown == faceDown) return
            deviceFaceDown = faceDown
            val now = SystemClock.elapsedRealtime()
            syncNotificationTimer(now)
            cycleStartTimeMs = now
            needsSessionReset = true
            DebugLog.i(TAG, "setDeviceFaceDown: $faceDown")
            wake()
        }
    }

    fun setDndActive(active: Boolean) {
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            // Refreshed even when nothing changed: the app repeats it as the indicator's heartbeat.
            dndStateUpdatedAtMs = now
            val known = dndKnown
            dndKnown = true
            if (dndActive == active) return
            dndActive = active
            if (active) dndActiveSinceMs = now
            dndFlash = if (known && dndIndicator?.flashOnChange == true) DndFlash(active, now) else null
            onLiveConditionChanged()
            DebugLog.i(TAG, "setDndActive: $active${if (dndFlash != null) " (flash)" else ""}")
        }
    }

    /** Replaces the Do Not Disturb indicator; null turns it off. */
    fun setDndIndicatorConfig(spec: DndIndicatorSpec?) {
        synchronized(lock) {
            if (dndIndicator == spec) return
            dndIndicator = spec
            if (spec?.flashOnChange != true) dndFlash = null
            onLiveConditionChanged()
            DebugLog.i(TAG, "setDndIndicatorConfig: ${spec?.let { "${it.look.pattern}, indicator=${it.showIndicator}, showFor=${it.showForMs}, flash=${it.flashOnChange}, overBattery=${it.overridesBattery}" } ?: "off"}")
        }
    }

    fun setDndSuppressEnabled(enabled: Boolean) {
        synchronized(lock) {
            if (dndSuppressEnabled == enabled) return
            dndSuppressEnabled = enabled
            onLiveConditionChanged()
            DebugLog.i(TAG, "setDndSuppressEnabled: $enabled")
        }
    }

    fun setSplitRing(enabled: Boolean) {
        synchronized(lock) {
            if (splitRing == enabled) return
            splitRing = enabled
            splitIntro = null
            DebugLog.i(TAG, "setSplitRing: $enabled")
            wake()
        }
    }

    fun setSplitAnimation(animation: SplitAnimation) {
        synchronized(lock) {
            if (splitAnimation == animation) return
            splitAnimation = animation
            splitKeys = null
            DebugLog.i(TAG, "setSplitAnimation: ${animation.id}")
            wake()
        }
    }

    fun setSplitSpeed(speed: Float) {
        synchronized(lock) {
            if (splitSpeed == speed) return
            splitSpeed = speed
            DebugLog.i(TAG, "setSplitSpeed: $speed")
            wake()
        }
    }

    fun setSplitAnnounceNew(enabled: Boolean) {
        synchronized(lock) {
            if (splitAnnounceNew == enabled) return
            splitAnnounceNew = enabled
            if (!enabled) splitIntro = null
            DebugLog.i(TAG, "setSplitAnnounceNew: $enabled")
            wake()
        }
    }

    fun setChannelOrder(order: List<LightChannel>) {
        synchronized(lock) {
            if (channelOrder == order) return
            channelOrder = order
            DebugLog.i(TAG, "setChannelOrder: ${LightChannel.encode(order)}")
            wake()
        }
    }

    fun setSplitLook(look: SplitLook) {
        synchronized(lock) {
            if (splitLook == look) return
            splitLook = look
            DebugLog.i(TAG, "setSplitLook: $look")
            wake()
        }
    }

    fun setQuietHours(enabled: Boolean, week: List<QuietWindow>) {
        synchronized(lock) {
            if (quietHoursEnabled == enabled && quietHoursWeek == week) return
            quietHoursEnabled = enabled
            quietHoursWeek = week
            onLiveConditionChanged()
            DebugLog.i(TAG, "setQuietHours: enabled=$enabled, ${describeQuietWeek()}")
        }
    }

    /** "every day 22:00-07:00", or each day's window from Monday, "-" for none. */
    private fun describeQuietWeek(): String {
        fun time(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)
        val windows = quietHoursWeek.map { if (it.isEmpty) "-" else "${time(it.start)}-${time(it.end)}" }
        return if (windows.distinct().size == 1) "every day ${windows[0]}" else windows.joinToString(" ")
    }

    /** Keeps [features] dark until [untilEpochMs] (wall clock). No features, or a time passed, ends it. */
    fun setPause(untilEpochMs: Long, features: Set<PauseFeature>) {
        synchronized(lock) {
            val next = PauseState(untilEpochMs, features).takeIf { features.isNotEmpty() && untilEpochMs > 0L }
            if (next == pause) return
            pause = next
            pauseInForce = next?.isActive() == true
            onLiveConditionChanged()
            DebugLog.i(TAG, "setPause: ${describePause()}")
        }
    }

    fun setRearCameraActive(active: Boolean) {
        synchronized(lock) {
            if (rearCameraActive == active) return
            rearCameraActive = active
            // Recording can't outlast the camera, so the light never waits on the app to say so.
            if (!active && recordingLight != null) {
                recordingLight = null
                recordingUpdatedAtMs = 0L
                DebugLog.i(TAG, "Rear camera closed: recording light off")
            }
            onLiveConditionChanged()
            DebugLog.i(TAG, "setRearCameraActive: $active")
        }
    }

    fun setCameraHoldEnabled(enabled: Boolean) {
        synchronized(lock) {
            if (cameraHoldEnabled == enabled) return
            cameraHoldEnabled = enabled
            onLiveConditionChanged()
            DebugLog.i(TAG, "setCameraHoldEnabled: $enabled")
        }
    }

    /** Everything but the recording light is held dark: a rear camera is open and the hold is on. */
    private val cameraHeld: Boolean
        get() = rearCameraActive && cameraHoldEnabled

    fun setInPocket(pocketed: Boolean) {
        synchronized(lock) {
            if (inPocket == pocketed) return
            inPocket = pocketed
            onLiveConditionChanged()
            DebugLog.i(TAG, "setInPocket: $pocketed")
        }
    }

    private fun paused(feature: PauseFeature): Boolean = cameraHeld || inPocket || pause?.pauses(feature) == true

    private fun describePause(): String {
        val p = pause ?: return "none"
        val features = p.features.joinToString(",") { it.id }
        return when {
            p.untilResumed -> "$features until resumed"
            p.isActive() -> "$features for ${(p.untilMillis - System.currentTimeMillis()) / 1000}s"
            else -> "$features, ended"
        }
    }

    /**
     * Replaces the battery indicator configuration. Takes effect on the next tick.
     */
    fun setBatteryConfig(
        enabled: Boolean,
        chargingPattern: BatteryPattern,
        lowPattern: LowBatteryPattern,
        autoColor: Boolean,
        color: Long,
        showCharging: Boolean,
        lowWarningEnabled: Boolean,
        lowThresholdPercent: Int,
        fullTimeoutMinutes: Int?,
        overridesNotifications: Boolean,
        requiresFaceDown: Boolean,
        dndMode: DndMode,
        quietHoursMode: QuietHoursMode,
        quietStartOverride: Int?,
        quietEndOverride: Int?
    ) {
        synchronized(lock) {
            batteryConfig = BatteryConfig(
                enabled, chargingPattern, lowPattern, autoColor, color, showCharging,
                lowWarningEnabled, lowThresholdPercent, fullTimeoutMinutes,
                overridesNotifications,
                AlertConditions(requiresFaceDown, dndMode, quietHoursMode, quietStartOverride, quietEndOverride)
            )
            onLiveConditionChanged()
            DebugLog.i(TAG, "setBatteryConfig: enabled=$enabled, chargingPattern=$chargingPattern, requiresFaceDown=$requiresFaceDown, dndMode=$dndMode")
        }
    }

    /**
     * Updates the live battery reading. Only triggers a re-render when something changed.
     */
    fun setBatteryState(levelPercent: Int, charging: Boolean, full: Boolean) {
        synchronized(lock) {
            val now = SystemClock.elapsedRealtime()
            // Refreshed even when nothing changed: this doubles as the app's heartbeat, and a
            // heartbeat that reports the same reading still proves the app is still there.
            batteryStateUpdatedAtMs = now
            if (batteryLevel == levelPercent && batteryCharging == charging && batteryFull == full) return
            batteryFullSinceMs = if (full && !batteryFull) now else if (!full) null else batteryFullSinceMs
            batteryLevel = levelPercent
            batteryCharging = charging
            batteryFull = full
            onLiveConditionChanged()
            DebugLog.i(TAG, "setBatteryState: level=$levelPercent, charging=$charging, full=$full")
        }
    }

    /**
     * Shows a timer [totalMs] long with [remainingMs] to go as a draining ring, beneath calls,
     * Gemini and notifications. Replaces any countdown already showing.
     */
    fun setCountdown(
        key: String,
        totalMs: Long,
        remainingMs: Long,
        requiresFaceDown: Boolean,
        dndMode: DndMode,
        quietHoursMode: QuietHoursMode,
        quietStartOverride: Int? = null,
        quietEndOverride: Int? = null
    ) {
        synchronized(lock) {
            val total = totalMs.coerceAtMost(MAX_COUNTDOWN_MS)
            val remaining = remainingMs.coerceAtMost(total)
            fill = null
            countdownEffectEndsAtMs = null
            countdownParts = 0
            if (remaining <= 0L) {
                countdown = null
            } else {
                countdown = Countdown(
                    key, total, SystemClock.elapsedRealtime() + remaining,
                    AlertConditions(requiresFaceDown, dndMode, quietHoursMode, quietStartOverride, quietEndOverride)
                )
            }
            DebugLog.i(TAG, "setCountdown: ${remaining / 1000}s left of ${total / 1000}s, requiresFaceDown=$requiresFaceDown, dndMode=$dndMode, quietHoursMode=$quietHoursMode")
            wake()
        }
    }

    /**
     * Shows a progress bar [fraction] done as a filling ring in [color], in the same slot as a
     * countdown, which it replaces. It goes dark unless sent again within [FILL_STALE_MS].
     */
    fun setFill(
        key: String,
        fraction: Float,
        color: Long,
        brightness: Float,
        requiresFaceDown: Boolean,
        dndMode: DndMode,
        quietHoursMode: QuietHoursMode,
        quietStartOverride: Int?,
        quietEndOverride: Int?
    ) {
        synchronized(lock) {
            val previous = fill
            countdown = null
            countdownEffectEndsAtMs = null
            countdownParts = 0
            fill = Fill(
                key, fraction.coerceIn(0f, 1f), color, clampBrightness(brightness),
                AlertConditions(requiresFaceDown, dndMode, quietHoursMode, quietStartOverride, quietEndOverride),
                SystemClock.elapsedRealtime()
            )
            // Repeats are the app's heartbeat and a bar creeps along a percent at a time; only a
            // change the ring shows is worth a line.
            val count = lights.ledCount
            if (previous == null || previous.key != key || previous.color != color ||
                ProgressFill.litCount(previous.fraction, count) != ProgressFill.litCount(fraction, count)
            ) {
                DebugLog.i(TAG, "setFill: ${(fraction * 100).toInt()}% ${hex(color)}, requiresFaceDown=$requiresFaceDown, dndMode=$dndMode, quietHoursMode=$quietHoursMode")
            }
            wake()
        }
    }

    /** Clears the progress slot, countdown or fill. */
    fun clearCountdown() {
        synchronized(lock) {
            if (countdown == null && fill == null) return
            countdown = null
            countdownEffectEndsAtMs = null
            countdownParts = 0
            fill = null
            DebugLog.i(TAG, "clearCountdown")
            wake()
        }
    }

    private fun onLiveConditionChanged() {
        val now = SystemClock.elapsedRealtime()
        syncNotificationTimer(now)
        cycleStartTimeMs = now
        needsSessionReset = true
        wake()
    }

    /**
     * Removes an active alert by key (e.g. when dismissed on device).
     */
    fun removeAlert(key: String) {
        synchronized(lock) {
            val removed = activeAlerts.removeAll { it.key == key }
            if (splitIntro?.key == key) splitIntro = null
            if (removed) {
                if (currentAlertIndex >= activeAlerts.size) {
                    currentAlertIndex = 0
                    cycleStartTimeMs = SystemClock.elapsedRealtime()
                }
                DebugLog.i(TAG, "removeAlert [key=$key] (remaining queue=${activeAlerts.size})")
                wake()
                if (!hasOtherActiveLayer() && activeAlerts.isEmpty() && directAlert == null) {
                    lights.blank()
                }
            }
        }
    }

    /**
     * Clears notification / transient alerts without interrupting a call.
     */
    fun clearAlert() {
        synchronized(lock) {
            DebugLog.i(TAG, "clearAlert (queue=${activeAlerts.size}, latest=${directAlert != null})")
            wake()
            directAlert = null
            directAlertSinceMs = null
            directAlertTimer.clear()
            activeAlerts.clear()
            currentAlertIndex = 0
            splitIntro = null
            if (!hasOtherActiveLayer()) {
                lights.blank()
            }
        }
    }

    fun turnOff() {
        synchronized(lock) {
            DebugLog.i(TAG, "turnOff")
            wake()
            incomingCallAlert = null
            inCallAlert = null
            inCallUpdatedAtMs = 0L
            recordingLight = null
            recordingUpdatedAtMs = 0L
            directAlert = null
            directAlertSinceMs = null
            directAlertTimer.clear()
            activeAlerts.clear()
            currentAlertIndex = 0
            splitIntro = null
            testAlert = null
            automationAlert = null
            geminiState = null
            countdown = null
            countdownEffectEndsAtMs = null
            countdownParts = 0
            fill = null
            // Also drop the battery reading, so the layer can't simply light back up on the next
            // tick and undo the blank. It resumes when the app pushes a fresh reading.
            batteryStateUpdatedAtMs = 0L
            batteryCharging = false
            batteryFull = false
            batteryFullSinceMs = null
            // Same for the DND indicator: dark until the app reports DND again.
            dndStateUpdatedAtMs = 0L
            dndFlash = null
            lights.blank()
        }
    }

    private fun renderLoop() {
        while (running) {
            try {
                tick()
                // While the hardware plays an effect there's nothing to push, so sleep until
                // something changes or a timer is due.
                synchronized(lock) {
                    if (!wakePending) {
                        val waitMs = if (framesDriving) FRAME_MS else idleWaitMs(SystemClock.elapsedRealtime())
                        lockObject.wait(waitMs)
                    }
                    wakePending = false
                }
            } catch (e: InterruptedException) {
                break
            } catch (t: Throwable) {
                DebugLog.w(TAG, "Render loop error: ${t.message}", t)
                try {
                    Thread.sleep(250)
                } catch (ignored: InterruptedException) {
                    break
                }
            }
        }
    }

    // Any wraps java.lang.Object, whose monitor methods Kotlin hides.
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val lockObject get() = lock as java.lang.Object

    /** Wakes the render loop for a state change. Call with [lock] held. */
    private fun wake() {
        wakePending = true
        lockObject.notifyAll()
    }

    /** How long the loop can sleep while an effect plays: until the next timer, at most a second. */
    private fun idleWaitMs(now: Long): Long {
        var due = now + IDLE_TICK_MS
        testAlert?.let { due = minOf(due, it.expiresAtMs) }
        automationAlert?.let { due = minOf(due, it.expiresAtMs) }
        if (directAlert != null && directAlertSinceMs == null) due = minOf(due, now + directAlertTimer.remainingMs(now))
        activeAlerts.forEach { if (it.expiresAtMs != Long.MAX_VALUE) due = minOf(due, it.expiresAtMs) }
        nextTurnAtMs?.let { due = minOf(due, it) }
        countdown?.let { due = minOf(due, it.endsAtMs) }
        if (inCallAlert != null) due = minOf(due, maxOf(now, inCallUpdatedAtMs + IN_CALL_STALE_MS))
        if (recordingLight != null) due = minOf(due, maxOf(now, recordingUpdatedAtMs + RECORDING_STALE_MS))
        fill?.let { due = minOf(due, maxOf(now, it.updatedAtMs + FILL_STALE_MS)) }
        nextCountdownStepAtMs?.let { due = minOf(due, maxOf(now, it)) }
        geminiState?.let { due = minOf(due, geminiStateSinceMs + GeminiLogParser.maxDurationMs(it)) }
        splitIntro?.let { intro ->
            activeAlerts.firstOrNull { it.key == intro.key }?.let { due = minOf(due, maxOf(now, intro.startedAtMs + splitIntroMs(it))) }
        }
        // Only deadlines still ahead: one already passed would keep waking the loop every frame.
        dndFlash?.let { due = minOf(due, maxOf(now, it.startedAtMs + PatternRenderer.DND_FLASH_MS)) }
        dndIndicator?.showForMs?.let { showFor ->
            val end = dndActiveSinceMs + showFor
            if (dndActive && end > now) due = minOf(due, end)
        }
        return (due - now).coerceIn(FRAME_MS, IDLE_TICK_MS)
    }

    private fun effectsEnabled(): Boolean {
        if (!lights.supportsEffects || effectsFailed) return false
        // `adb shell setprop debug.hilightplus.frames true` forces the frame route, for comparison.
        val forced = runCatching { forceFramesProperty?.invoke(null, FORCE_FRAMES_PROPERTY, false) as? Boolean }.getOrNull()
        return forced != true
    }

    /** Opens or reopens the lights session when required, invalidating any cached effect key. */
    private fun ensureSession() {
        if (needsSessionReset || !lights.isSessionOpen) {
            lights.openSession(openPriority)
            needsSessionReset = false
            shownEffectKey = null
        }
    }

    /**
     * Shows [key]'s look as a hardware effect, building it with [build] only when the look
     * changed since it was last sent. Looks that don't move go out as effects too: a frame sent
     * while the hardware plays an effect may not replace it. [iterations] above 0 lets the
     * hardware stop by itself after that many loops; [remainingMs] instead sets as many loops as
     * cover that time. The hardware then holds the effect's last keyframe, so a stopping effect
     * must end on black (see [RingEffect.sample]'s endDark) or the ring stays lit.
     */
    private fun showEffect(key: List<Any?>, iterations: Int = 0, remainingMs: Long? = null, build: () -> RingEffect) {
        framesDriving = false
        ensureSession()
        if (key == shownEffectKey && lights.isSessionOpen) return
        val effect = build()
        val loops = remainingMs?.let { loopsFor(it, effect.durationMs) } ?: iterations
        val shown = lights.playEffect(effect, loops)
        if (!shown) {
            // Refused, not a lost session: frames from here on, until the daemon restarts.
            if (lights.isSessionOpen) {
                effectsFailed = true
                DebugLog.w(TAG, "Light effect refused; falling back to frames")
            }
            framesDriving = true
            shownEffectKey = null
            return
        }
        shownEffectKey = key
        val kind = if (effect.isStatic) "static effect" else "effect"
        shownEffectInfo = "$kind ${effect.durationMs}ms x${if (loops > 0) loops else "∞"}, ${effect.leds.maxOf { it.colors.size }} keyframes"
        DebugLog.i(TAG, "Ring effect: $shownEffectInfo")
    }

    /** One loop of a rule pattern, lasting [loopMs], as a hardware effect. */
    private fun patternEffect(look: AlertLook, loopMs: Long, endDark: Boolean, holdForMs: Long? = null): RingEffect =
        RingEffect.sample(loopMs, lights.effectPeriodMs, lights.ledCount, endDark, holdForMs) { t ->
            renderer.renderFrame(look.pattern, look.color, look.brightness, look.speedMs, t, lights.ledCount)
        }

    private fun batteryFrame(config: BatteryConfig, low: Boolean, elapsedMs: Long, ledCount: Int): IntArray =
        renderer.renderBatteryFrame(
            pattern = config.chargingPattern,
            lowPattern = config.lowPattern,
            levelPercent = batteryLevel,
            charging = batteryCharging,
            full = batteryFull,
            low = low,
            autoColor = config.autoColor,
            fixedColor = config.color,
            brightness = 1.0f,
            elapsedTimeMs = elapsedMs,
            ledCount = ledCount
        )

    /** Loops needed to cover [remainingMs], so a timed alert's effect ends by itself. */
    private fun loopsFor(remainingMs: Long, loopMs: Long): Int =
        ((remainingMs + loopMs - 1) / maxOf(1L, loopMs)).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()

    private sealed interface RenderTarget {
        val reason: String

        class Off(override val reason: String) : RenderTarget

        class Pattern(
            override val reason: String,
            val look: AlertLook,
            val elapsedMs: Long,
            val effectKey: List<Any?>,
            val effectRemainingMs: Long? = null
        ) : RenderTarget

        class Split(
            override val reason: String,
            val colors: LongArray,
            val animation: SplitAnimation,
            val look: SplitLook,
            val speed: Float,
            val startedAtMs: Long,
            val effectKey: List<Any?>,
            val effectRemainingMs: Long? = null
        ) : RenderTarget

        class Battery(
            override val reason: String,
            val config: BatteryConfig
        ) : RenderTarget

        class CountdownTarget(
            override val reason: String,
            val countdown: Countdown
        ) : RenderTarget

        class FillTarget(
            override val reason: String,
            val fill: Fill,
            val litCount: Int
        ) : RenderTarget
    }

    private fun dndTarget(show: DndShow, now: Long): RenderTarget.Pattern {
        val spec = show.spec
        return when (show) {
            is DndShow.Flash -> {
                val pattern = if (show.flash.turningOn) PatternRenderer.DND_FLASH_ON else PatternRenderer.DND_FLASH_OFF
                val elapsed = now - show.flash.startedAtMs
                RenderTarget.Pattern(
                    reason = "dnd flash ${if (show.flash.turningOn) "on" else "off"}",
                    look = spec.look.copy(pattern = pattern, speedMs = PatternRenderer.DND_FLASH_MS),
                    elapsedMs = elapsed,
                    effectKey = listOf("dndFlash", show.flash, spec),
                    effectRemainingMs = PatternRenderer.DND_FLASH_MS - elapsed
                )
            }
            is DndShow.Look -> RenderTarget.Pattern(
                reason = "dnd ${spec.look.pattern}",
                look = spec.look,
                elapsedMs = now - dndActiveSinceMs,
                effectKey = listOf("dnd", spec, dndActiveSinceMs),
                effectRemainingMs = spec.showForMs?.let { dndActiveSinceMs + it - now }
            )
        }
    }

    private fun tick() {
        synchronized(lock) {
            if (!running) return

            val now = SystemClock.elapsedRealtime()
            // Gaps only matter while frames drive the ring; an effect keeps playing through them.
            if (framesDriving) noteFrameGap(now, SystemClock.uptimeMillis()) else lastTickElapsedMs = 0L
            val nowMinutes = currentMinutesOfWeek()
            syncPauseState(now)
            syncNotificationTimer(now)
            pruneExpired(now)

            nextCountdownStepAtMs = null
            nextTurnAtMs = null
            val count = lights.ledCount
            val target = resolveTarget(now, nowMinutes, count)
            if (target !is RenderTarget.Split) splitKeys = null

            noteRender(target.reason)
            dispatchTarget(target, now, count)
        }
    }

    private fun syncPauseState(now: Long) {
        val pauseNow = pause?.isActive() == true
        if (pauseNow != pauseInForce) {
            pauseInForce = pauseNow
            // Ran out (or back in force after a clock change): what was held back lights
            // again from the start of its pattern, or goes dark.
            DebugLog.i(TAG, if (pauseNow) "Pause back in force" else "Pause ended")
            cycleStartTimeMs = now
            needsSessionReset = true
        }
    }

    /** Clears timed alerts, heartbeats, and transient states whose deadlines have passed. */
    private fun pruneExpired(now: Long) {
        if (inCallAlert != null && now - inCallUpdatedAtMs >= IN_CALL_STALE_MS) {
            inCallAlert = null
            DebugLog.w(TAG, "On-a-call look not repeated for ${IN_CALL_STALE_MS / 1000}s; clearing it")
        }
        if (recordingLight != null && now - recordingUpdatedAtMs >= RECORDING_STALE_MS) {
            recordingLight = null
            DebugLog.w(TAG, "Recording light not repeated for ${RECORDING_STALE_MS / 1000}s; clearing it")
        }
        if (testAlert != null && now >= testAlert!!.expiresAtMs) {
            testAlert = null
            DebugLog.d(TAG, "Test alert expired")
        }
        if (automationAlert != null && now >= automationAlert!!.expiresAtMs) {
            automationAlert = null
            DebugLog.d(TAG, "Automation alert expired")
        }
        geminiState?.let {
            if (now - geminiStateSinceMs >= GeminiLogParser.maxDurationMs(it)) {
                DebugLog.w(TAG, "Gemini ${it.id} ran past its limit; treating Gemini as idle")
                geminiState = null
            }
        }
        if (directAlert != null && directAlertSinceMs == null && directAlertTimer.remainingMs(now) == 0L) {
            directAlert = null
            directAlertTimer.clear()
            DebugLog.i(TAG, "Latest-only alert timed out")
        }
        if (activeAlerts.isNotEmpty()) {
            val beforeSize = activeAlerts.size
            activeAlerts.removeAll { it.expiresAtMs != Long.MAX_VALUE && it.expiresAtMs <= now }
            if (activeAlerts.size != beforeSize && currentAlertIndex >= activeAlerts.size) {
                currentAlertIndex = 0
                cycleStartTimeMs = now
            }
        }
        if (dndFlash?.let { now - it.startedAtMs >= PatternRenderer.DND_FLASH_MS } == true) dndFlash = null
        // Dropped here too, not only where the split ring is drawn: with a single alert
        // waiting that code never runs, and a stale announcement would keep the loop awake.
        splitIntro?.let { intro ->
            val alert = activeAlerts.firstOrNull { it.key == intro.key }
            if (alert == null || now - intro.startedAtMs >= splitIntroMs(alert)) splitIntro = null
        }
        if (countdown?.let { now >= it.endsAtMs } == true) {
            countdown = null
            countdownEffectEndsAtMs = null
            countdownParts = 0
            DebugLog.i(TAG, "Countdown finished")
        }
        if (fill?.let { now - it.updatedAtMs >= FILL_STALE_MS } == true) {
            fill = null
            DebugLog.w(TAG, "Progress fill not repeated for ${FILL_STALE_MS / 1000}s; clearing it")
        }
    }

    /** Evaluates live visibility gates and channel order to decide what the ring should show. */
    private fun resolveTarget(now: Long, nowMinutes: Int, count: Int): RenderTarget {
        val call = incomingCallAlert
        val callVisible = call != null && !paused(PauseFeature.CALLS) && call.conditions.isVisible(nowMinutes)

        val inCall = inCallAlert
        // Held to the ear, the proximity sensor reads as a pocket, so pocket mode doesn't
        // apply here; the rear camera and a pause still do.
        val inCallVisible = inCall != null && !cameraHeld && pause?.pauses(PauseFeature.CALLS) != true &&
            inCall.conditions.isVisible(nowMinutes)

        // Only while the rear camera is open, so a lost stop can't leave it lit. Pocket mode
        // doesn't apply: a hand over the sensor while filming would read as a pocket.
        val recording = recordingLight?.takeIf { rearCameraActive && pause?.pauses(PauseFeature.CAMERA) != true }
        // While a video records, the camera service mutes the rear lights with a blank session
        // at priority 1000, so the recording light opens its session above that.
        val priority = if (recording != null) RECORDING_SESSION_PRIORITY else sessionPriority
        if (priority != openPriority) {
            openPriority = priority
            needsSessionReset = true
        }

        val test = testAlert
        val automation = automationAlert?.takeIf { automationVisible(it, nowMinutes) }
        val geminiLook = geminiState?.takeIf { geminiEnabled && !paused(PauseFeature.GEMINI) }
            ?.let { state -> geminiLooks[state]?.let { state to it } }
            ?.takeIf { (_, spec) -> spec.conditions.isVisible(nowMinutes) }
        val direct = directAlert
        val battery = batteryConfig
        val batteryEligible = battery != null &&
            batteryVisible(battery, nowMinutes) &&
            batteryLayerWantsToRender(battery, now)
        val dndShow = dndLayerNow(now, nowMinutes)
        val timer = countdown?.takeIf { !paused(PauseFeature.NOTIFICATIONS) && it.conditions.isVisible(nowMinutes) }
        val filling = fill?.takeIf { !paused(PauseFeature.NOTIFICATIONS) && it.conditions.isVisible(nowMinutes) }

        return when {
            test?.split != null -> RenderTarget.Split(
                reason = "test split ${test.split.animation.id} ${test.split.colors.size} arcs",
                colors = test.split.colors.toLongArray(),
                animation = test.split.animation,
                look = test.split.look,
                speed = test.split.speed,
                startedAtMs = test.startedAtMs,
                effectKey = listOf("test", test),
                effectRemainingMs = test.expiresAtMs - now
            )
            test != null -> RenderTarget.Pattern(
                reason = "test ${test.look.pattern}",
                look = test.look,
                elapsedMs = now - test.startedAtMs,
                effectKey = listOf("test", test),
                effectRemainingMs = test.expiresAtMs - now
            )
            recording != null -> RenderTarget.Pattern(
                // Goes over every channel: anything else showing with the camera open would be in
                // the shot next to it.
                reason = "recording ${recording.look.pattern} ${hex(recording.look.color)}",
                look = recording.look,
                elapsedMs = now - recording.startedAtMs,
                effectKey = listOf("recording", recording)
            )
            dndShow is DndShow.Flash -> {
                // The on/off flash is the answer to the user switching DND, and only lasts a
                // moment, so it goes over every channel; whatever it covered carries on once
                // it's done.
                dndTarget(dndShow, now)
            }
            automation != null && !callVisible -> RenderTarget.Pattern(
                reason = "automation ${automation.look.pattern} ${hex(automation.look.color)}",
                look = automation.look,
                elapsedMs = now - automation.startedAtMs,
                effectKey = listOf("automation", automation),
                effectRemainingMs = automation.expiresAtMs - now
            )
            else -> selectChannelTarget(
                now = now,
                nowMinutes = nowMinutes,
                count = count,
                call = call,
                callVisible = callVisible,
                inCall = inCall,
                inCallVisible = inCallVisible,
                geminiLook = geminiLook,
                direct = direct,
                timer = timer,
                filling = filling,
                dndShow = dndShow,
                battery = battery,
                batteryEligible = batteryEligible
            )
        }
    }

    /** Sends [target] to the lights hardware as a looping effect or a single frame. */
    private fun dispatchTarget(target: RenderTarget, now: Long, count: Int) {
        val useEffects = effectsEnabled()
        framesDriving = !useEffects
        val period = lights.effectPeriodMs

        when (target) {
            is RenderTarget.Off -> renderOff()
            is RenderTarget.FillTarget -> {
                val f = target.fill
                if (useEffects) {
                    // Keyed on what the ring shows, so a bar creeping along within one LED, or the
                    // app's heartbeat, doesn't send the same look again.
                    showEffect(listOf("fill", f.key, target.litCount, f.color, f.brightness)) {
                        RingEffect.sample(ProgressFill.LOOP_MS, period, count) { t ->
                            ProgressFill.frame(f.fraction, f.color, f.brightness, t, count)
                        }
                    }
                } else {
                    pushFrame(ProgressFill.frame(f.fraction, f.color, f.brightness, now, count))
                }
            }
            is RenderTarget.CountdownTarget -> {
                val c = target.countdown
                val total = c.totalMs
                val remaining = c.endsAtMs - now
                val changes = CountdownRing.changesAhead(total, remaining, count)
                nextCountdownStepAtMs = changes.firstOrNull()?.let { c.endsAtMs - it }
                if (useEffects) {
                    // One effect runs as much of the countdown as the hardware will take, so the
                    // ring keeps draining while the phone sleeps. It is sent again at each step
                    // while awake, which puts the ring right if the hardware drifted, and when a
                    // part of a long countdown runs out.
                    if (countdownEffectEndsAtMs?.let { now >= it } == true) countdownParts++
                    showEffect(listOf("countdown", c, changes.size, countdownParts), iterations = 1) {
                        CountdownRing.effect(total, remaining, period, count).also { countdownEffectEndsAtMs = now + it.durationMs }
                    }
                    countdownEffectEndsAtMs?.let { partEnd ->
                        nextCountdownStepAtMs = minOf(nextCountdownStepAtMs ?: partEnd, partEnd)
                    }
                } else {
                    pushFrame(CountdownRing.frame(total, remaining, count))
                }
            }
            is RenderTarget.Battery -> {
                val config = target.config
                val low = !batteryCharging && !batteryFull && config.lowWarningEnabled &&
                    batteryLevel <= config.lowThresholdPercent
                if (useEffects) {
                    val loopMs = PatternRenderer.batteryLoopMs(config.chargingPattern, batteryCharging, batteryFull, low, config.lowPattern)
                    showEffect(listOf("battery", config, batteryLevel, batteryCharging, batteryFull, low)) {
                        RingEffect.sample(loopMs, period, count) { t -> batteryFrame(config, low, t, count) }
                    }
                } else {
                    pushFrame(batteryFrame(config, low, now, count))
                }
            }
            is RenderTarget.Split -> {
                if (useEffects) {
                    val loopMs = PatternRenderer.splitLoopMs(target.animation, target.colors.size, count, target.speed)
                    val remaining = target.effectRemainingMs
                    showEffect(target.effectKey, remainingMs = remaining) {
                        RingEffect.sample(loopMs, period, count, endDark = remaining != null, holdForMs = remaining) { t ->
                            renderer.renderSplitFrame(target.colors, target.look, t, count, target.animation, target.speed)
                        }
                    }
                } else {
                    pushFrame(
                        renderer.renderSplitFrame(
                            colors = target.colors,
                            look = target.look,
                            elapsedTimeMs = now - target.startedAtMs,
                            ledCount = count,
                            animation = target.animation,
                            speed = target.speed
                        )
                    )
                }
            }
            is RenderTarget.Pattern -> {
                if (target.look.pattern.equals("off", ignoreCase = true)) {
                    renderOff()
                } else if (useEffects) {
                    val loopMs = target.look.speedMs.coerceAtLeast(200L)
                    val remaining = target.effectRemainingMs
                    showEffect(target.effectKey, remainingMs = remaining) {
                        patternEffect(target.look, loopMs, endDark = remaining != null, holdForMs = remaining)
                    }
                } else {
                    pushFrame(
                        renderer.renderFrame(
                            pattern = target.look.pattern,
                            colorLong = target.look.color,
                            brightness = target.look.brightness,
                            speedMs = target.look.speedMs,
                            elapsedTimeMs = target.elapsedMs,
                            ledCount = count
                        )
                    )
                }
            }
        }
    }

    private fun pushFrame(frame: IntArray) {
        shownEffectKey = null
        ensureSession()
        lights.pushFrame(frame)
    }

    private fun renderOff() {
        shownEffectKey = null
        if (lights.isSessionOpen) {
            lights.blank()
        } else {
            lights.retryPendingCloses()
        }
    }

    /** Picks the highest-priority channel in [channelOrder] with something to render. */
    private fun selectChannelTarget(
        now: Long,
        nowMinutes: Int,
        count: Int,
        call: CallAlert?,
        callVisible: Boolean,
        inCall: CallAlert?,
        inCallVisible: Boolean,
        geminiLook: Pair<GeminiState, GeminiLookSpec>?,
        direct: DirectAlert?,
        timer: Countdown?,
        filling: Fill?,
        dndShow: DndShow?,
        battery: BatteryConfig?,
        batteryEligible: Boolean
    ): RenderTarget {
        // The channels in the user's order. The first with something to show takes the
        // ring; one with nothing, paused or hidden by its conditions lets the next through.
        for (channel in channelOrder) {
            when (channel) {
                LightChannel.CALLS -> if (call != null && callVisible) {
                    return RenderTarget.Pattern(
                        reason = "call ${call.look.pattern} ${hex(call.look.color)}",
                        look = call.look,
                        elapsedMs = now - call.startedAtMs,
                        effectKey = listOf("call", call)
                    )
                }
                LightChannel.IN_CALL -> if (inCall != null && inCallVisible) {
                    return RenderTarget.Pattern(
                        reason = "on a call ${inCall.look.pattern} ${hex(inCall.look.color)}",
                        look = inCall.look,
                        elapsedMs = now - inCall.startedAtMs,
                        effectKey = listOf("inCall", inCall)
                    )
                }
                LightChannel.GEMINI -> if (geminiLook != null) {
                    val (state, spec) = geminiLook
                    return RenderTarget.Pattern(
                        reason = "gemini ${state.id} ${spec.look.pattern}",
                        look = spec.look,
                        elapsedMs = now - geminiStateSinceMs,
                        effectKey = listOf("gemini", state, geminiStateSinceMs, spec)
                    )
                }
                LightChannel.NOTIFICATIONS -> {
                    selectNotificationTarget(now, nowMinutes, direct)?.let { return it }
                }
                LightChannel.PROGRESS -> when {
                    timer != null -> return RenderTarget.CountdownTarget(
                        reason = "countdown ${timer.totalMs / 1000}s timer",
                        countdown = timer
                    )
                    filling != null -> {
                        val lit = ProgressFill.litCount(filling.fraction, count)
                        return RenderTarget.FillTarget(
                            reason = "progress $lit/$count ${hex(filling.color)}",
                            fill = filling,
                            litCount = lit
                        )
                    }
                }
                LightChannel.DND -> if (dndShow != null) {
                    return dndTarget(dndShow, now)
                }
                LightChannel.BATTERY -> if (batteryEligible && battery != null) {
                    val reason = when {
                        batteryCharging -> "battery charging"
                        batteryFull -> "battery full"
                        else -> "battery low"
                    }
                    return RenderTarget.Battery(reason = reason, config = battery)
                }
            }
        }
        val reason = when {
            call != null -> "off (call hidden by conditions)"
            inCall != null -> "off (on a call, hidden by conditions)"
            direct != null || activeAlerts.isNotEmpty() -> "off (notifications hidden by conditions)"
            else -> "off"
        }
        return RenderTarget.Off(reason)
    }

    private fun selectNotificationTarget(now: Long, nowMinutes: Int, direct: DirectAlert?): RenderTarget? {
        if (direct != null && direct.conditions.isNotificationVisible(nowMinutes)) {
            val since = directAlertSinceMs
            return RenderTarget.Pattern(
                reason = "latest-only ${direct.look.pattern} ${hex(direct.look.color)}",
                look = direct.look,
                elapsedMs = if (since != null) now - since else directAlertTimer.elapsedMs(now),
                effectKey = listOf("latest", directGeneration, direct),
                // Untimed, the effect loops until the alert is cleared.
                effectRemainingMs = if (since != null) null else directAlertTimer.remainingMs(now)
            )
        }
        val eligibleStart = if (activeAlerts.isEmpty()) null else firstEligibleAlertIndex(currentAlertIndex)
        if (eligibleStart == null) return null

        val splitAlerts = if (splitRing) visibleAlertsNewestFirst(nowMinutes) else emptyList()
        if (splitAlerts.size >= 2) {
            val introAlert = splitIntroAlert(splitAlerts, now)
            if (introAlert != null) {
                // A new arrival announces itself with one loop of its own pattern, timed so
                // the hardware stops by itself; the arcs come back on the next tick after.
                val intro = splitIntro!!
                val elapsed = now - intro.startedAtMs
                return RenderTarget.Pattern(
                    reason = "split intro ${introAlert.key} ${introAlert.look.pattern}",
                    look = introAlert.look,
                    elapsedMs = elapsed,
                    effectKey = listOf("splitIntro", intro, introAlert),
                    effectRemainingMs = splitIntroMs(introAlert) - elapsed
                )
            }
            val keys = splitAlerts.take(PatternRenderer.MAX_SPLIT_SEGMENTS).map { it.key }
            if (keys != splitKeys) {
                splitKeys = keys
                splitStartedAtMs = now
            }
            val colors = LongArray(minOf(splitAlerts.size, PatternRenderer.MAX_SPLIT_SEGMENTS)) { splitAlerts[it].look.color }
            return RenderTarget.Split(
                reason = "split ${splitAnimation.id} $keys",
                colors = colors,
                animation = splitAnimation,
                look = splitLook,
                speed = splitSpeed,
                startedAtMs = splitStartedAtMs,
                effectKey = listOf("split", colors.toList(), splitLook, splitAnimation, splitSpeed)
            )
        }

        val turns = visibleAlertsNewestFirst(nowMinutes)
        if (currentAlertIndex != eligibleStart) {
            currentAlertIndex = eligibleStart
            cycleStartTimeMs = now
        }

        // Check if current alert's animation cycle has completed
        val currentAlert = activeAlerts[currentAlertIndex]
        val singleCycleDuration = currentAlert.look.speedMs.coerceAtLeast(300L)
        if (now - cycleStartTimeMs >= singleCycleDuration) {
            val next = firstEligibleAlertIndex((currentAlertIndex + 1) % activeAlerts.size)
            currentAlertIndex = next ?: currentAlertIndex
            cycleStartTimeMs = now
        }

        val activeAlertToRender = activeAlerts[currentAlertIndex.coerceIn(0, activeAlerts.size - 1)]
        val turnDuration = activeAlertToRender.look.speedMs.coerceAtLeast(300L)
        // A lone alert simply loops. With several, each turn is its own effect, sent
        // when the turn starts: one effect holding every turn wouldn't fit the hardware.
        val effectKey = if (turns.size <= 1) {
            listOf("queue", activeAlertToRender)
        } else {
            nextTurnAtMs = cycleStartTimeMs + turnDuration
            listOf("turn", currentAlertIndex, cycleStartTimeMs, activeAlertToRender)
        }
        return RenderTarget.Pattern(
            reason = "queue ${turns.map { it.key }}",
            look = activeAlertToRender.look,
            // Clamp elapsed time strictly within [0, turnDuration]
            elapsedMs = (now - cycleStartTimeMs).coerceIn(0L, turnDuration),
            effectKey = effectKey
        )
    }

    /**
     * The LEDs hold whatever frame was pushed last, so a gap between ticks while lit shows up as
     * the ring frozen mid-animation. Uptime stops while the CPU is suspended and elapsed time
     * doesn't, which tells a device that slept apart from a render loop that was blocked.
     */
    private fun noteFrameGap(elapsedMs: Long, uptimeMs: Long) {
        if (lastTickElapsedMs != 0L && lights.isSessionOpen) {
            val gap = elapsedMs - lastTickElapsedMs
            if (gap > FRAME_GAP_LOG_MS) {
                val asleep = gap - (uptimeMs - lastTickUptimeMs)
                if (asleep > FRAME_GAP_LOG_MS) {
                    DebugLog.w(TAG, "Ring froze for ${gap}ms: device was asleep for ${asleep}ms (showing: $lastRenderReason)")
                } else {
                    DebugLog.w(TAG, "Ring froze for ${gap}ms while awake: render loop blocked (showing: $lastRenderReason)")
                }
            }
        }
        lastTickElapsedMs = elapsedMs
        lastTickUptimeMs = uptimeMs
    }

    private fun noteRender(reason: String) {
        if (reason == lastRenderReason) return
        lastRenderReason = reason
        DebugLog.i(TAG, "Ring -> $reason")
    }

    /**
     * See [PixelLightsManager.ringMismatch]. Catches up with any deadline that passed while the
     * CPU slept first, so a timed effect the hardware already ended doesn't look like a mismatch.
     */
    fun ringMismatch(): String? = synchronized(lock) {
        tick()
        lights.ringMismatch()
    }

    /** Everything the engine is holding, for a debug report. */
    fun describeState(): String = synchronized(lock) {
        val now = SystemClock.elapsedRealtime()
        buildString {
            val lastFrame = if (lastTickElapsedMs == 0L) "n/a" else "${now - lastTickElapsedMs}ms ago"
            appendLine("ring=$lastRenderReason, sessionOpen=${lights.isSessionOpen}, unclosedSessions=${lights.unclosedSessionCount}, leds=${lights.ledCount}, running=$running, renderThreadAlive=${renderThread?.isAlive}, lastFrame=$lastFrame")
            appendLine("route=${if (framesDriving) "frames" else "effects"}, effectsSupported=${lights.supportsEffects}, effectsFailed=$effectsFailed, period=${lights.effectPeriodMs}ms, showing=${shownEffectKey?.let { shownEffectInfo }}")
            appendLine("channels=${LightChannel.encode(channelOrder)}")
            appendLine("faceDown=$deviceFaceDown, dndActive=$dndActive, dndSuppress=$dndSuppressEnabled, quietHours=$quietHoursEnabled ${describeQuietWeek()}, splitRing=$splitRing (${splitAnimation.id}, $splitLook, speed $splitSpeed, announceNew=$splitAnnounceNew${splitIntro?.let { ", announcing ${it.key}" } ?: ""})")
            appendLine("pause=${describePause()}, rearCamera=$rearCameraActive, cameraHold=$cameraHoldEnabled, inPocket=$inPocket")
            appendLine("recording=${recordingLight?.let { "${it.look.pattern} ${hex(it.look.color)}, for ${(now - it.startedAtMs) / 1000}s, updated ${(now - recordingUpdatedAtMs) / 1000}s ago" }}")
            appendLine("test=${testAlert?.let { "${it.look.pattern} ${hex(it.look.color)}, ${it.expiresAtMs - now}ms left" }}")
            appendLine("automation=${automationAlert?.let { "${it.look.pattern} ${hex(it.look.color)}, ${it.expiresAtMs - now}ms left, respect=${it.respectConditions}, ${it.conditions.summary()}" }}")
            appendLine("gemini=${if (geminiEnabled) "on, ${geminiState?.id ?: "idle"}${geminiState?.let { ", for ${(now - geminiStateSinceMs) / 1000}s" } ?: ""}, looks=${geminiLooks.map { "${it.key.id}:${it.value.look.pattern}" }}" else "off"}")
            val dndAge = if (dndStateUpdatedAtMs == 0L) "never" else "${(now - dndStateUpdatedAtMs) / 1000}s ago"
            appendLine("dndIndicator=${dndIndicator?.let { "${it.look.pattern} ${hex(it.look.color)}, indicator=${it.showIndicator}, showFor=${it.showForMs}, flash=${it.flashOnChange}, overBattery=${it.overridesBattery}, faceDown=${it.conditions.requiresFaceDown}, quiet=${it.conditions.quietHoursMode}" } ?: "off"}, dnd on for ${if (dndActive) "${(now - dndActiveSinceMs) / 1000}s" else "-"}, updated $dndAge, flash=${dndFlash?.let { if (it.turningOn) "on" else "off" }}")
            appendLine("call=${incomingCallAlert?.let { "${it.look.pattern} ${hex(it.look.color)}, ringing ${(now - it.startedAtMs) / 1000}s, ${it.conditions.summary()}" }}")
            appendLine("inCall=${inCallAlert?.let { "${it.look.pattern} ${hex(it.look.color)}, for ${(now - it.startedAtMs) / 1000}s, updated ${(now - inCallUpdatedAtMs) / 1000}s ago, ${it.conditions.summary()}" }}")
            appendLine("latestOnly=${directAlert?.let { "${it.look.pattern} ${hex(it.look.color)}, ${if (directAlertSinceMs != null) "until cleared" else "${directAlertTimer.remainingMs(now)}ms left"}, ${it.conditions.summary()}" }}")
            appendLine("queue (${activeAlerts.size}):")
            activeAlerts.forEach {
                val expiry = if (it.expiresAtMs == Long.MAX_VALUE) "until dismissed" else "${it.expiresAtMs - now}ms left"
                appendLine("  ${it.key}: ${it.look.pattern} ${hex(it.look.color)}, $expiry, ${it.conditions.summary()}")
            }
            appendLine("countdown=${countdown?.let { "${(it.endsAtMs - now) / 1000}s left of ${it.totalMs / 1000}s, ${it.conditions.summary()}" }}")
            appendLine("fill=${fill?.let { "${(it.fraction * 100).toInt()}% ${hex(it.color)}, updated ${(now - it.updatedAtMs) / 1000}s ago, ${it.conditions.summary()}" }}")
            val stateAge = if (batteryStateUpdatedAtMs == 0L) "never" else "${(now - batteryStateUpdatedAtMs) / 1000}s ago"
            append("battery=${batteryConfig?.let { "enabled=${it.enabled}, pattern=${it.chargingPattern}, overrides=${it.overridesNotifications}" }}, level=$batteryLevel, charging=$batteryCharging, full=$batteryFull, updated $stateAge")
        }
    }

    private fun hex(color: Long): String = "#%08X".format(color and 0xFFFFFFFFL)

    /** One loop of [alert]'s pattern, the same length as its turn when alerts take turns. */
    private fun splitIntroMs(alert: QueuedAlert): Long = alert.look.speedMs.coerceAtLeast(300L)

    /**
     * The alert announcing itself before the split ring, if one is: still waiting and visible,
     * and with its one loop not yet played out. An announcement that's over is dropped.
     */
    private fun splitIntroAlert(visible: List<QueuedAlert>, now: Long): QueuedAlert? {
        val intro = splitIntro ?: return null
        val alert = visible.firstOrNull { it.key == intro.key }
        if (alert == null || now - intro.startedAtMs >= splitIntroMs(alert)) {
            splitIntro = null
            return null
        }
        return alert
    }

    /** Queue order is post order, so the newest alert is last; the split ring shows newest at the top. */
    private fun visibleAlertsNewestFirst(nowMinutes: Int): List<QueuedAlert> =
        activeAlerts.asReversed().filter { alert ->
            !paused(PauseFeature.NOTIFICATIONS) && alert.conditions.isVisible(nowMinutes)
        }

    private fun firstEligibleAlertIndex(startIndex: Int): Int? {
        if (activeAlerts.isEmpty() || paused(PauseFeature.NOTIFICATIONS)) return null
        val nowMinutes = currentMinutesOfWeek()
        val start = startIndex.coerceAtLeast(0) % activeAlerts.size
        for (offset in activeAlerts.indices) {
            val i = (start + offset) % activeAlerts.size
            if (activeAlerts[i].conditions.isVisible(nowMinutes)) return i
        }
        return null
    }

    private fun shouldRunNotificationTimer(): Boolean =
        directAlert?.conditions?.isNotificationVisible() == true

    private fun callBlocksNotifications(nowMinutes: Int): Boolean {
        val call = incomingCallAlert ?: return false
        if (channelOrder.indexOf(LightChannel.CALLS) >= channelOrder.indexOf(LightChannel.NOTIFICATIONS)) return false
        return !paused(PauseFeature.CALLS) && call.conditions.isVisible(nowMinutes)
    }

    private fun AlertConditions.isNotificationVisible(nowMinutes: Int = currentMinutesOfWeek()): Boolean =
        !paused(PauseFeature.NOTIFICATIONS) && AlertRenderPolicy.canShowNotification(
            callActive = callBlocksNotifications(nowMinutes),
            requiresFaceDown = requiresFaceDown,
            deviceFaceDown = deviceFaceDown,
            dndMode = dndMode,
            dndSuppressEnabled = dndSuppressEnabled,
            dndActive = dndActive,
            quietHoursMode = quietHoursMode,
            quietHoursEnabled = quietHoursEnabled,
            quietHoursWeek = quietHoursWeek,
            quietStartOverride = quietStartOverride,
            quietEndOverride = quietEndOverride,
            nowMinutes = nowMinutes
        )

    private fun AlertConditions.isVisible(nowMinutes: Int = currentMinutesOfWeek()): Boolean =
        AlertRenderPolicy.canShowAlert(
            requiresFaceDown = requiresFaceDown,
            deviceFaceDown = deviceFaceDown,
            dndMode = dndMode,
            dndSuppressEnabled = dndSuppressEnabled,
            dndActive = dndActive,
            quietHoursMode = quietHoursMode,
            quietHoursEnabled = quietHoursEnabled,
            quietHoursWeek = quietHoursWeek,
            quietStartOverride = quietStartOverride,
            quietEndOverride = quietEndOverride,
            nowMinutes = nowMinutes
        )

    private fun AlertConditions.summary(): String =
        "faceDown=$requiresFaceDown, dnd=$dndMode, quiet=$quietHoursMode"

    private fun batteryVisible(config: BatteryConfig, nowMinutes: Int): Boolean =
        config.enabled && !paused(PauseFeature.BATTERY) && config.conditions.isVisible(nowMinutes)

    /** Whether the battery has something worth showing right now (charging, freshly full, or low). */
    private fun batteryLayerWantsToRender(config: BatteryConfig, now: Long): Boolean {
        // No reading yet, or the app stopped heartbeating: refuse to light rather than hold the
        // LEDs on a stale state nothing can clear.
        if (batteryStateUpdatedAtMs == 0L) return false
        if (now - batteryStateUpdatedAtMs > BATTERY_STATE_STALE_MS) return false
        // Charging and its "full" tail are one switch; the low-battery warning is independent.
        if (batteryCharging) return config.showCharging
        if (batteryFull) {
            if (!config.showCharging) return false
            val since = batteryFullSinceMs ?: return true
            val timeoutMinutes = config.fullTimeoutMinutes ?: return true
            return (now - since) < timeoutMinutes * 60_000L
        }
        return config.lowWarningEnabled && batteryLevel <= config.lowThresholdPercent
    }

    private fun batteryActiveNow(): Boolean {
        val config = batteryConfig ?: return false
        return batteryVisible(config, currentMinutesOfWeek()) &&
            batteryLayerWantsToRender(config, SystemClock.elapsedRealtime())
    }

    private fun automationVisible(alert: AutomationAlert, nowMinutes: Int): Boolean {
        if (cameraHeld) return false
        if (!alert.respectConditions) return true
        if (inPocket) return false
        if (pause?.let { it.isActive() && it.pausesEverything } == true) return false
        return alert.conditions.isVisible(nowMinutes)
    }

    /** Whether any non-notification layer has something to show, so blanking alerts won't disturb it. */
    private fun hasOtherActiveLayer(): Boolean =
        incomingCallAlert != null || inCallAlert != null || recordingLight != null ||
            testAlert != null || automationAlert != null || geminiState != null || idleLayerActiveNow()

    /** Whether a layer that fills the idle slot (battery or DND) has something to show, so the ring shouldn't be blanked. */
    private fun idleLayerActiveNow(): Boolean =
        countdown != null || fill != null || batteryActiveNow() || dndLayerNow(SystemClock.elapsedRealtime(), currentMinutesOfWeek()) != null

    private sealed interface DndShow {
        val spec: DndIndicatorSpec

        data class Flash(override val spec: DndIndicatorSpec, val flash: DndFlash) : DndShow
        data class Look(override val spec: DndIndicatorSpec) : DndShow
    }

    /** What the DND layer would show now, before the idle slot decides between it and the battery. */
    private fun dndLayerNow(now: Long, nowMinutes: Int): DndShow? {
        val spec = dndIndicator ?: return null
        val visible = !paused(PauseFeature.DND) && spec.conditions.isVisible(nowMinutes)
        val flash = dndFlash
        return when (
            AlertRenderPolicy.dndLayer(
                visible = visible,
                stateUpdatedAtMs = dndStateUpdatedAtMs,
                dndActive = dndActive,
                dndActiveSinceMs = dndActiveSinceMs,
                flashStartedAtMs = flash?.startedAtMs,
                showIndicator = spec.showIndicator,
                showForMs = spec.showForMs,
                nowMs = now
            )
        ) {
            AlertRenderPolicy.DndLayer.NONE -> null
            AlertRenderPolicy.DndLayer.FLASH -> DndShow.Flash(spec, flash!!)
            AlertRenderPolicy.DndLayer.LOOK -> DndShow.Look(spec)
        }
    }

    private fun syncNotificationTimer(now: Long) {
        if (directAlert == null) return
        if (shouldRunNotificationTimer()) {
            directAlertTimer.resume(now)
        } else {
            directAlertTimer.pause(now)
        }
    }

    companion object {
        private const val TAG = "LightEngine"
        private const val FRAME_MS = 33L // ~30 FPS
        private const val FRAME_GAP_LOG_MS = 1_000L
        // Longest the loop sleeps while an effect plays, so conditions like quiet hours and the
        // battery heartbeat are still checked about once a second.
        private const val IDLE_TICK_MS = 1_000L
        private const val FORCE_FRAMES_PROPERTY = "debug.hilightplus.frames"

        // Comfortably longer than the app's battery heartbeat, so a missed beat or two doesn't
        // blink the display, but short enough that a dead app can't strand the LEDs on.
        private const val BATTERY_STATE_STALE_MS = 3 * 60_000L

        // A test always hands the ring back, even if a caller (or a mismatched app build) asks
        // for a duration that would otherwise leave it lit for good.
        private const val MAX_TEST_MS = 60_000L

        // External automation triggers always carry a hard timeout so a script can't strand LEDs on.
        const val MIN_AUTOMATION_MS = 1_000L
        const val MAX_AUTOMATION_MS = 300_000L

        // Clock's longest timer is under 100 hours; nothing sensible asks for more.
        private const val MAX_COUNTDOWN_MS = 100 * 3_600_000L

        // Three missed heartbeats from the app, as for the battery reading.
        private const val FILL_STALE_MS = 3 * 60_000L

        // Three missed heartbeats from the app while a call is under way.
        const val IN_CALL_STALE_MS = 3 * 60_000L

        // Three missed heartbeats from the app while recording. Short, as a light left on by a
        // dead app would show in whatever is filmed next.
        const val RECORDING_STALE_MS = 45_000L

        // One above the blank session the camera service puts over the rear lights while
        // recording (LightsService.setMutedState), so only the recording light gets through.
        const val RECORDING_SESSION_PRIORITY = 1001
    }
}

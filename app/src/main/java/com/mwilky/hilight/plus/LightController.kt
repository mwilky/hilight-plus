package com.mwilky.hilight.plus

import android.app.Application
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import com.mwilky.hilight.plus.adb.SetupNotifier
import com.mwilky.hilight.plus.core.DeviceOrientationDetector
import com.mwilky.hilight.plus.core.PatternRenderer
import com.mwilky.hilight.plus.core.PocketDetector
import com.mwilky.hilight.plus.core.ProgressFill
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Coordinates persistent preferences ([AppStore]) and privileged hardware lighting execution ([DaemonBridge]).
 */
class LightController private constructor(private val app: Application) {

    // First, so everything constructed below already logs into the shareable log.
    val debugLog = DebugLogStore.get(app).also {
        DebugLog.i(TAG, "App process started (${BuildConfig.VERSION_NAME}, pid ${Process.myPid()})")
    }
    val store = AppStore.get(app)
    val daemon = DaemonBridge.get(app)
    val licensing = Licensing(app, store, daemon)

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    @Volatile
    private var lastDndActive = false
    private val rearCamera = RearCameraWatcher(app) {
        daemon.setRearCameraActive(it)
        syncRecordingLight()
    }
    private val videoRecording = VideoRecordingWatcher(app) { syncRecordingLight() }

    // The recording light's settings as last read, whether it's showing, and its heartbeat.
    // Only touched on the main thread.
    private var lastCameraLight = CameraLightSettings()
    private var lastCameraLightEntitled = true
    private var recordingLightOn = false
    private var recordingHeartbeat: Job? = null
    private var automationSensorJob: Job? = null

    private val dndReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED) return
            setDndActive(
                isSystemDndActive(
                    context.getSystemService(NotificationManager::class.java).currentInterruptionFilter
                )
            )
        }
    }

    // Latest known battery reading and settings, kept so the orientation monitor can be
    // re-evaluated whenever either changes, without re-reading the DataStore.
    @Volatile
    private var lastBatterySettings = BatterySettings()
    @Volatile
    private var lastEntitled = true
    @Volatile
    private var lastBatteryRequiresFaceDown = false
    @Volatile
    private var lastBatteryLevel = 100
    @Volatile
    private var lastBatteryCharging = false
    @Volatile
    private var lastBatteryFull = false

    // The DND indicator as last pushed (already folding in the licence), for its heartbeat and
    // orientation monitor.
    @Volatile
    private var lastDndIndicatorOn = false
    @Volatile
    private var lastDndIndicatorRequiresFaceDown = false

    // What the progress slot was last asked to show: a fill has no end of its own, so the daemon
    // drops it unless it hears it again, and it's sent again on the heartbeat below.
    @Volatile
    private var lastProgress: ProgressShow? = null

    // A ring left on one of our old sessions (the render loop can't reach it any more) is only
    // noticed by the user when they pick the phone up, so that's when to check for it.
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_USER_PRESENT) return
            scope.launch { healStuckRing() }
        }
    }
    private var lastAutoResetMs = 0L

    // Once the review prompt's threshold is reached there's nothing more to count, so stop writing.
    @Volatile
    private var litAlertsCapped = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_BATTERY_CHANGED) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level < 0 || scale <= 0) return
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            onBatteryStateChanged(
                percent = (level * 100) / scale,
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING,
                full = status == BatteryManager.BATTERY_STATUS_FULL
            )
        }
    }

    init {
        lastDndActive = isSystemDndActive(
            app.getSystemService(NotificationManager::class.java).currentInterruptionFilter
        )
        app.registerReceiver(
            dndReceiver,
            IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED),
            Context.RECEIVER_EXPORTED
        )

        // Exported because SystemUI, not the system server, sends USER_PRESENT, and a
        // not-exported receiver never gets it. Only the system may send this action.
        app.registerReceiver(
            unlockReceiver,
            IntentFilter(Intent.ACTION_USER_PRESENT),
            Context.RECEIVER_EXPORTED
        )

        // Sticky broadcast: registering returns the current battery state immediately.
        app.registerReceiver(
            batteryReceiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            Context.RECEIVER_NOT_EXPORTED
        )?.let { batteryReceiver.onReceive(app, it) }

        rearCamera.start(Handler(Looper.getMainLooper()))
        videoRecording.start(Handler(Looper.getMainLooper()))

        DeviceOrientationDetector.onOrientationChanged = { faceDown ->
            daemon.setDeviceFaceDown(faceDown)
            PocketDetector.onFaceDownChanged()
        }
        PocketDetector.onPocketChanged = { inPocket ->
            daemon.setInPocket(inPocket)
        }

        daemon.onAvailabilityChanged = {
            if (daemon.state.value == DaemonBridge.State.CONNECTED) {
                daemon.setDeviceFaceDown(DeviceOrientationDetector.lastKnownFaceDown)
                daemon.setInPocket(PocketDetector.inPocket)
                daemon.setDndActive(lastDndActive)
                daemon.setRearCameraActive(rearCamera.inUse)
                // A fresh daemon has no recording light; this sends it again if one should show.
                scope.launch {
                    recordingLightOn = false
                    syncRecordingLight()
                }
                scope.launch { pushLiveConditions() }
            }
        }

        scope.launch {
            daemon.state.collect { NativeHiLightDetector.check(app) }
        }
        scope.launch {
            licensing.isEntitled.collect { daemon.setEntitled(it) }
        }
        scope.launch {
            store.isNotificationsEnabled.collect { enabled ->
                if (!enabled) daemon.clearAlert()
            }
        }
        scope.launch {
            store.isCallLightsEnabled.collect { enabled ->
                if (!enabled) {
                    daemon.stopIncomingCall()
                    daemon.stopInCall()
                }
            }
        }
        scope.launch {
            store.suppressDuringDnd.collect { enabled ->
                daemon.setDndSuppressEnabled(enabled)
            }
        }
        scope.launch {
            store.pocketMode.collect { enabled ->
                PocketDetector.setEnabled(app, enabled)
            }
        }
        scope.launch {
            store.cameraHold.collect { enabled ->
                daemon.setCameraHoldEnabled(enabled)
            }
        }
        scope.launch {
            store.automationIntentsEnabled.collect { enabled ->
                if (!enabled) stopAutomation()
            }
        }
        scope.launch {
            store.multiAlertMode.collect { mode ->
                daemon.setSplitRing(mode == MultiAlertMode.SPLIT)
            }
        }
        scope.launch {
            store.splitAnimation.collect { animation ->
                daemon.setSplitAnimation(animation)
            }
        }
        scope.launch {
            store.splitLook.collect { look ->
                daemon.setSplitLook(look)
            }
        }
        scope.launch {
            store.splitSpeed.collect { speed ->
                daemon.setSplitSpeed(speed)
            }
        }
        scope.launch {
            store.splitAnnounceNew.collect { enabled ->
                daemon.setSplitAnnounceNew(enabled)
            }
        }
        scope.launch {
            store.channelOrder.collect { order ->
                daemon.setChannelOrder(order)
            }
        }
        scope.launch {
            DeviceOrientationDetector.motionStalled.collect { stalled ->
                if (stalled) SetupNotifier.showMotionStalled(app) else SetupNotifier.cancelMotionStalled(app)
            }
        }
        scope.launch {
            combine(
                store.quietHoursEnabled,
                store.quietHoursStartMinutes,
                store.quietHoursEndMinutes,
                store.quietHoursSchedule
            ) { enabled, start, end, schedule -> Triple(enabled, QuietWindow(start, end), schedule) }
                .collect { (enabled, main, schedule) -> pushQuietHours(enabled, main, schedule) }
        }
        scope.launch {
            store.pause.collect { daemon.setPause(it) }
        }
        // Every way of pausing or resuming lands here, as does a pause running out, so the tile
        // follows all of them.
        scope.launch {
            store.activePause.collect { PauseTileService.refresh(app) }
        }
        scope.launch {
            combine(
                store.battery,
                store.isOnlyWhenFaceDown,
                licensing.isEntitled
            ) { settings, globalFaceDown, entitled -> Triple(settings, entitled, globalFaceDown) }
                .collect { (settings, entitled, globalFaceDown) -> pushBatteryConfig(settings, entitled, globalFaceDown) }
        }
        scope.launch {
            combine(store.gemini, licensing.isEntitled, store.isOnlyWhenFaceDown) { settings, entitled, globalFaceDown ->
                Triple(settings, settings.enabled && entitled, globalFaceDown)
            }.collect { (settings, enabled, globalFaceDown) ->
                daemon.setGeminiConfig(settings, enabled, globalFaceDown)
                syncGeminiOrientationMonitor(settings, enabled, globalFaceDown)
            }
        }
        scope.launch {
            combine(store.dndIndicator, licensing.isEntitled, store.isOnlyWhenFaceDown) { settings, entitled, globalFaceDown ->
                Triple(settings, settings.enabled && entitled, globalFaceDown)
            }.collect { (settings, enabled, globalFaceDown) ->
                lastDndIndicatorOn = enabled
                lastDndIndicatorRequiresFaceDown = settings.faceDownMode.requiresFaceDown(globalFaceDown)
                daemon.setDndIndicatorConfig(settings, enabled, globalFaceDown)
                // The daemon only trusts a recent DND reading, and none is sent while the
                // indicator is off, so give it a fresh one now.
                daemon.setDndActive(lastDndActive)
                syncDndOrientationMonitor()
            }
        }
        scope.launch {
            combine(store.cameraLight, licensing.isEntitled) { settings, entitled -> settings to entitled }
                .collect { (settings, entitled) ->
                    lastCameraLight = settings
                    lastCameraLightEntitled = entitled
                    syncRecordingLight()
                }
        }
        // Heartbeat: the daemon renders the battery layer indefinitely from its own cached
        // reading, so it treats silence as "the app is gone" and goes dark. Keep telling it we're
        // here while the layer could be showing something.
        scope.launch {
            while (isActive) {
                delay(BATTERY_HEARTBEAT_MS)
                if (batteryLayerCouldRender()) {
                    daemon.setBatteryState(lastBatteryLevel, lastBatteryCharging, lastBatteryFull)
                }
                // Same for the DND indicator, which also stays on for as long as DND does.
                if (lastDndIndicatorOn && lastDndActive) {
                    daemon.setDndActive(lastDndActive)
                }
                // And a progress bar, which has no end of its own.
                lastProgress?.takeIf { !it.isTimer }?.let { daemon.setProgress(it, 0L) }
            }
        }
    }

    /**
     * Restarts the daemon when the LEDs don't show what it sent, which clears a session it lost
     * hold of. At most once per [AUTO_RESET_MIN_GAP_MS], so a check that keeps failing (another
     * system feature legitimately using the ring) can't restart it on every unlock.
     */
    private suspend fun healStuckRing() {
        if (!withContext(Dispatchers.IO) { daemon.isRingStuck() }) {
            DebugLog.d(TAG, "Ring check after unlock: matches")
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (lastAutoResetMs != 0L && now - lastAutoResetMs < AUTO_RESET_MIN_GAP_MS) {
            DebugLog.w(TAG, "Ring looks stuck again soon after an automatic reset; leaving it")
            return
        }
        lastAutoResetMs = now
        DebugLog.w(TAG, "Ring looks stuck after unlock -> resetting the lights service")
        daemon.resetDaemon()
    }

    /** Counts an alert sent to the ring, for the review prompt. */
    private fun noteAlertLit() {
        if (litAlertsCapped) return
        scope.launch {
            if (store.noteAlertLit(ReviewPrompt.MIN_LIT_ALERTS) >= ReviewPrompt.MIN_LIT_ALERTS) litAlertsCapped = true
        }
    }

    // --- Production Alert & Event Controls ---

    /**
     * Triggers a transient alert effect for [durationMs] (e.g. notifications, preview effects).
     */
    fun triggerAlertEffect(
        pattern: PatternMode,
        color: Long,
        brightness: Float = 1.0f,
        speed: Float = DEFAULT_SPEED,
        speedMs: Long = 1000L,
        durationMs: Long = 3000L,
        requiresFaceDown: Boolean = false,
        dndMode: DndMode = DndMode.ALWAYS,
        quietHoursMode: QuietHoursMode = QuietHoursMode.ALWAYS,
        quietStartMinutes: Int? = null,
        quietEndMinutes: Int? = null
    ) {
        val calculatedSpeed = pattern.speedMs(speed, speedMs)
        noteAlertLit()
        daemon.triggerAlert(
            pattern = pattern.id,
            color = color,
            brightness = brightness,
            speedMs = calculatedSpeed,
            durationMs = durationMs,
            requiresFaceDown = requiresFaceDown,
            dndMode = dndMode,
            quietHoursMode = quietHoursMode,
            quietStartMinutes = quietStartMinutes ?: -1,
            quietEndMinutes = quietEndMinutes ?: -1
        )
    }

    /**
     * Enqueues or updates a notification alert in the multi-notification cyclic queue.
     */
    fun postNotificationAlert(
        key: String,
        pattern: PatternMode,
        color: Long,
        brightness: Float = 1.0f,
        speed: Float = DEFAULT_SPEED,
        speedMs: Long = 1000L,
        durationMs: Long = 0L,
        requiresFaceDown: Boolean = false,
        dndMode: DndMode = DndMode.ALWAYS,
        quietHoursMode: QuietHoursMode = QuietHoursMode.ALWAYS,
        quietStartMinutes: Int? = null,
        quietEndMinutes: Int? = null
    ) {
        val calculatedSpeed = pattern.speedMs(speed, speedMs)
        noteAlertLit()
        daemon.postAlert(
            key = key,
            pattern = pattern.id,
            color = color,
            brightness = brightness,
            speedMs = calculatedSpeed,
            durationMs = durationMs,
            requiresFaceDown = requiresFaceDown,
            dndMode = dndMode,
            quietHoursMode = quietHoursMode,
            quietStartMinutes = quietStartMinutes ?: -1,
            quietEndMinutes = quietEndMinutes ?: -1
        )
    }

    /**
     * Removes an active notification alert by key when dismissed or swiped away.
     */
    fun removeNotificationAlert(key: String) {
        daemon.removeAlert(key)
    }

    /** Shows a running timer on the ring; see [TimerCountdown]. It follows the Conditions page. */
    fun showProgress(show: ProgressShow) {
        val remaining = if (show.isTimer) show.endsAtElapsedMs - SystemClock.elapsedRealtime() else 0L
        if (show.isTimer && remaining <= 0L) {
            clearProgress()
            return
        }
        val previous = lastProgress
        val logWorthy = previous == null || previous.key != show.key || previous.isTimer != show.isTimer ||
            (show.isTimer && previous != show) ||
            (!show.isTimer && (ProgressFill.litCount(previous.fraction, 8) != ProgressFill.litCount(show.fraction, 8) || previous.color != show.color))
        if (logWorthy) {
            DebugLog.i(
                TAG,
                if (show.isTimer) "Progress: ${remaining / 1000}s left of ${show.totalMs / 1000}s timer"
                else "Progress: ${(show.fraction * 100).toInt()}% bar"
            )
        }
        lastProgress = show
        daemon.setProgress(show, remaining)
    }

    fun clearProgress() {
        lastProgress = null
        daemon.clearProgress()
    }

    /**
     * Previews a pattern/color on the physical LEDs from the rule editor. Ignores face-down,
     * DND and quiet-hours gating, and never disturbs whatever notification is actually active.
     */
    fun testPattern(
        pattern: PatternMode,
        color: Long,
        durationMs: Long = 3000L,
        brightness: Float = DEFAULT_BRIGHTNESS,
        speed: Float = DEFAULT_SPEED
    ) {
        daemon.testAlert(
            pattern = pattern.id,
            color = color,
            brightness = brightness,
            speedMs = pattern.speedMs(speed),
            durationMs = durationMs
        )
    }

    /**
     * Previews the split ring on the physical LEDs, like [testPattern]: [colors] newest first,
     * whatever the Multiple alerts mode, and cancelled by [cancelTestPattern].
     */
    fun testSplit(colors: LongArray, animation: SplitAnimation, look: SplitLook, speed: Float, durationMs: Long) {
        daemon.testSplit(colors, animation, look, speed, durationMs)
    }

    /** Diagnostic: lights only LED [index] for [durationMs], via the same test channel as [testPattern]. */
    fun testSingleLed(index: Int, durationMs: Long) {
        daemon.testAlert(
            pattern = PatternRenderer.SINGLE_LED_PREFIX + index,
            color = 0xFFFF0000,
            brightness = 1.0f,
            speedMs = 1000L,
            durationMs = durationMs
        )
    }

    /**
     * Cancels an in-progress LED test preview, e.g. when the rule editor is closed early.
     */
    fun cancelTestPattern() {
        daemon.cancelTestAlert()
    }

    /**
     * Plays an opt-in external automation trigger for [durationMs] and retains orientation/pocket
     * sensors only while the trigger is active and respects conditions.
     */
    fun triggerAutomation(
        pattern: PatternMode,
        color: Long,
        brightness: Float = DEFAULT_BRIGHTNESS,
        speed: Float = DEFAULT_SPEED,
        durationMs: Long = AutomationIntents.DEFAULT_DURATION_SEC * 1000L,
        requiresFaceDown: Boolean = false,
        dndMode: DndMode = DndMode.INHERIT,
        quietHoursMode: QuietHoursMode = QuietHoursMode.INHERIT,
        respectConditions: Boolean = true
    ) {
        if (pattern == PatternMode.OFF) {
            stopAutomation()
            return
        }
        val boundedMs = durationMs.coerceIn(
            com.mwilky.hilight.plus.core.LightEngine.MIN_AUTOMATION_MS,
            com.mwilky.hilight.plus.core.LightEngine.MAX_AUTOMATION_MS
        )
        scope.launch {
            automationSensorJob?.cancel()
            if (requiresFaceDown) {
                DeviceOrientationDetector.retainMonitoring(app, DeviceOrientationDetector.TOKEN_AUTOMATION)
            } else {
                DeviceOrientationDetector.releaseMonitoring(DeviceOrientationDetector.TOKEN_AUTOMATION)
            }
            if (respectConditions) {
                PocketDetector.retain(app, PocketDetector.TOKEN_AUTOMATION)
            } else {
                PocketDetector.release(PocketDetector.TOKEN_AUTOMATION)
            }
            automationSensorJob = launch {
                try {
                    delay(boundedMs + 1_000L)
                } finally {
                    DeviceOrientationDetector.releaseMonitoring(DeviceOrientationDetector.TOKEN_AUTOMATION)
                    PocketDetector.release(PocketDetector.TOKEN_AUTOMATION)
                }
            }
        }
        noteAlertLit()
        daemon.triggerAutomation(
            pattern = pattern.id,
            color = color,
            brightness = brightness,
            speedMs = pattern.speedMs(speed, 1000L),
            durationMs = boundedMs,
            requiresFaceDown = requiresFaceDown,
            dndMode = dndMode,
            quietHoursMode = quietHoursMode,
            respectConditions = respectConditions
        )
    }

    fun stopAutomation() {
        scope.launch {
            automationSensorJob?.cancel()
            automationSensorJob = null
            DeviceOrientationDetector.releaseMonitoring(DeviceOrientationDetector.TOKEN_AUTOMATION)
            PocketDetector.release(PocketDetector.TOKEN_AUTOMATION)
        }
        daemon.stopAutomation()
    }

    /**
     * Starts an indefinite incoming call ring alert until answered or ended.
     */
    fun startIncomingCallAlert(
        pattern: PatternMode = PatternMode.PULSE,
        color: Long = 0xFF4285F4,
        brightness: Float = 1.0f,
        speed: Float = DEFAULT_SPEED,
        speedMs: Long = 1000L,
        requiresFaceDown: Boolean = false,
        dndMode: DndMode = DndMode.ALWAYS,
        quietHoursMode: QuietHoursMode = QuietHoursMode.ALWAYS,
        quietStartMinutes: Int? = null,
        quietEndMinutes: Int? = null
    ) {
        val calculatedSpeed = pattern.speedMs(speed, speedMs)
        noteAlertLit()
        daemon.startIncomingCall(
            pattern = pattern.id,
            color = color,
            brightness = brightness,
            speedMs = calculatedSpeed,
            requiresFaceDown = requiresFaceDown,
            dndMode = dndMode,
            quietHoursMode = quietHoursMode,
            quietStartMinutes = quietStartMinutes ?: -1,
            quietEndMinutes = quietEndMinutes ?: -1
        )
    }

    fun setDeviceFaceDown(faceDown: Boolean) {
        daemon.setDeviceFaceDown(faceDown)
    }

    fun setDndActive(dndActive: Boolean) {
        lastDndActive = dndActive
        daemon.setDndActive(dndActive)
        syncDndOrientationMonitor()
    }

    private suspend fun pushLiveConditions() {
        val snapshot = store.snapshot()
        daemon.setDndActive(lastDndActive)
        daemon.setDndSuppressEnabled(snapshot.suppressDuringDnd)
        daemon.setCameraHoldEnabled(snapshot.cameraHold)
        daemon.setSplitRing(snapshot.multiAlertMode == MultiAlertMode.SPLIT)
        daemon.setSplitAnimation(snapshot.splitAnimation)
        daemon.setSplitLook(snapshot.splitLook)
        daemon.setSplitSpeed(snapshot.splitSpeed)
        daemon.setSplitAnnounceNew(snapshot.splitAnnounceNew)
        daemon.setChannelOrder(snapshot.channelOrder)
        pushQuietHours(
            snapshot.quietHoursEnabled,
            QuietWindow(snapshot.quietHoursStartMinutes, snapshot.quietHoursEndMinutes),
            snapshot.quietHoursSchedule
        )
        daemon.setPause(store.pause.first())
        pushBatteryConfig(
            snapshot.battery,
            licensing.isEntitled.value,
            snapshot.isOnlyWhenFaceDown
        )
        daemon.setBatteryState(lastBatteryLevel, lastBatteryCharging, lastBatteryFull)
    }

    /** The daemon only gets each day's window; which days are the weekend is the locale's call. */
    private fun pushQuietHours(enabled: Boolean, main: QuietWindow, schedule: QuietHoursSchedule) {
        daemon.setQuietHours(enabled, main, schedule.week(main, localeWeekendDays()))
    }

    private fun pushBatteryConfig(settings: BatterySettings, entitled: Boolean, globalOnlyWhenFaceDown: Boolean) {
        lastBatterySettings = settings
        lastEntitled = entitled
        lastBatteryRequiresFaceDown = settings.faceDownMode.requiresFaceDown(globalOnlyWhenFaceDown)
        daemon.setBatteryConfig(
            enabled = entitled && settings.enabled,
            chargingPattern = settings.chargingPattern,
            lowPattern = settings.lowPattern,
            autoColor = settings.autoColor,
            color = settings.color,
            showCharging = settings.showCharging,
            lowWarningEnabled = settings.lowWarningEnabled,
            lowThresholdPercent = settings.lowThresholdPercent,
            fullTimeoutMinutes = settings.fullTimeout.minutes,
            overridesNotifications = settings.overridesNotifications,
            requiresFaceDown = lastBatteryRequiresFaceDown,
            dndMode = settings.dndMode,
            quietHoursMode = settings.quietHoursMode,
            quietStartMinutes = settings.quietHoursStartMinutes,
            quietEndMinutes = settings.quietHoursEndMinutes
        )
        syncBatteryOrientationMonitor()
    }

    private fun onBatteryStateChanged(percent: Int, charging: Boolean, full: Boolean) {
        lastBatteryLevel = percent
        lastBatteryCharging = charging
        lastBatteryFull = full
        daemon.setBatteryState(percent, charging, full)
        syncBatteryOrientationMonitor()
    }

    /** Whether the battery layer has anything to show, ignoring where it's allowed to show it. */
    private fun batteryLayerCouldRender(): Boolean {
        if (!lastEntitled || !lastBatterySettings.enabled) return false
        val lowEligible = lastBatterySettings.lowWarningEnabled &&
            !lastBatteryCharging && !lastBatteryFull &&
            lastBatteryLevel <= lastBatterySettings.lowThresholdPercent
        val chargingEligible = lastBatterySettings.showCharging && (lastBatteryCharging || lastBatteryFull)
        return chargingEligible || lowEligible
    }

    /**
     * Only runs the orientation sensor for the battery layer while its face-down mode currently
     * requires it and it actually has something to show (charging, freshly full, or low). The
     * pocket sensor runs whenever it has something to show.
     */
    private fun syncBatteryOrientationMonitor() {
        val lowEligible = lastBatterySettings.lowWarningEnabled &&
            !lastBatteryCharging && !lastBatteryFull &&
            lastBatteryLevel <= lastBatterySettings.lowThresholdPercent
        val chargingEligible = lastBatterySettings.showCharging && (lastBatteryCharging || lastBatteryFull)
        val wantsToRender = chargingEligible || lowEligible
        if (lastEntitled && lastBatterySettings.enabled && lastBatteryRequiresFaceDown && wantsToRender) {
            DeviceOrientationDetector.retainMonitoring(app, DeviceOrientationDetector.TOKEN_BATTERY)
        } else {
            DeviceOrientationDetector.releaseMonitoring(DeviceOrientationDetector.TOKEN_BATTERY)
        }
        if (batteryLayerCouldRender()) {
            PocketDetector.retain(app, PocketDetector.TOKEN_BATTERY)
        } else {
            PocketDetector.release(PocketDetector.TOKEN_BATTERY)
        }
    }

    /**
     * Gemini can start at any moment and the daemon needs to know which way up the phone is when
     * it does, so orientation is watched for as long as a Gemini state requires face-down.
     */
    private fun syncGeminiOrientationMonitor(settings: GeminiSettings, enabled: Boolean, globalOnlyWhenFaceDown: Boolean) {
        val needsFaceDown = enabled && GeminiState.entries.any { state ->
            settings.look(state).let { it.isEnabled && it.faceDownMode.requiresFaceDown(globalOnlyWhenFaceDown) }
        }
        if (needsFaceDown) {
            DeviceOrientationDetector.retainMonitoring(app, DeviceOrientationDetector.TOKEN_GEMINI)
        } else {
            DeviceOrientationDetector.releaseMonitoring(DeviceOrientationDetector.TOKEN_GEMINI)
        }
    }

    /**
     * The DND indicator only shows while DND is on, so that's the only time it needs to know
     * which way up the phone is. Its flash as DND turns off uses the last reading from then.
     */
    private fun syncDndOrientationMonitor() {
        if (lastDndIndicatorOn && lastDndIndicatorRequiresFaceDown && lastDndActive) {
            DeviceOrientationDetector.retainMonitoring(app, DeviceOrientationDetector.TOKEN_DND)
        } else {
            DeviceOrientationDetector.releaseMonitoring(DeviceOrientationDetector.TOKEN_DND)
        }
        if (lastDndIndicatorOn && lastDndActive) {
            PocketDetector.retain(app, PocketDetector.TOKEN_DND)
        } else {
            PocketDetector.release(PocketDetector.TOKEN_DND)
        }
    }

    /**
     * Shows the recording light while a rear camera records video and the light is switched on,
     * and takes it down the moment either stops. While it shows, the look is repeated every
     * [RECORDING_HEARTBEAT_MS] so the daemon can tell this process is still here; the daemon also
     * drops it by itself when the rear camera closes.
     */
    private fun syncRecordingLight() {
        val show = lastCameraLight.enabled && lastCameraLightEntitled && rearCamera.inUse && videoRecording.recording
        if (show) {
            sendRecordingLight()
            if (recordingHeartbeat?.isActive != true) {
                recordingHeartbeat = scope.launch {
                    while (isActive) {
                        delay(RECORDING_HEARTBEAT_MS)
                        sendRecordingLight()
                    }
                }
            }
        } else {
            recordingHeartbeat?.cancel()
            recordingHeartbeat = null
            if (recordingLightOn) daemon.stopRecordingLight()
        }
        recordingLightOn = show
    }

    private fun sendRecordingLight() {
        val settings = lastCameraLight
        daemon.startRecordingLight(
            pattern = settings.pattern.id,
            color = settings.color,
            brightness = settings.brightness,
            speedMs = settings.pattern.speedMs(settings.speed, 1000L)
        )
    }

    /**
     * Stops the call override without deleting pending notification alerts.
     */
    fun stopIncomingCallAlert() {
        daemon.stopIncomingCall()
    }

    /** Shows (or repeats, as the heartbeat) the "on a call" look. */
    fun startInCallLights(
        pattern: PatternMode,
        color: Long,
        brightness: Float,
        speed: Float,
        requiresFaceDown: Boolean,
        dndMode: DndMode,
        quietHoursMode: QuietHoursMode,
        quietStartMinutes: Int?,
        quietEndMinutes: Int?
    ) {
        daemon.startInCall(
            pattern = pattern.id,
            color = color,
            brightness = brightness,
            speedMs = pattern.speedMs(speed, 1000L),
            requiresFaceDown = requiresFaceDown,
            dndMode = dndMode,
            quietHoursMode = quietHoursMode,
            quietStartMinutes = quietStartMinutes ?: -1,
            quietEndMinutes = quietEndMinutes ?: -1
        )
    }

    fun stopInCallLights() {
        daemon.stopInCall()
    }

    /**
     * Clears notification / transient alerts without interrupting an incoming call.
     */
    fun clearAlert() {
        daemon.clearAlert()
    }

    fun refreshStatus() {
        daemon.recheck()
        licensing.refreshPurchases()
    }

    companion object {
        private const val TAG = "LightController"
        private const val AUTO_RESET_MIN_GAP_MS = 30 * 60_000L

        // Well inside the daemon's staleness window, so ordinary jitter never trips it.
        private const val BATTERY_HEARTBEAT_MS = 60_000L

        // A third of the daemon's [com.mwilky.hilight.plus.core.LightEngine.RECORDING_STALE_MS].
        private const val RECORDING_HEARTBEAT_MS = 15_000L

        @Volatile
        private var instance: LightController? = null

        fun get(context: Context): LightController {
            val app = if (context is Application) context else context.applicationContext as Application
            return instance ?: synchronized(this) {
                instance ?: LightController(app).also { instance = it }
            }
        }
    }
}

package com.mwilky.hilight.plus

import com.mwilky.hilight.plus.core.IHiLightService
import com.mwilky.hilight.plus.core.LightChannel
import org.json.JSONObject

/** Typed IPC surface exposed by [DaemonBridge] and backed by [DaemonProxy]. */
interface DaemonCommands {
    /** Whether the LEDs show something other than what the daemon sent. False when unknown. */
    fun isRingStuck(): Boolean

    /** What the daemon is holding right now, for debug reports. Null when it isn't reachable. */
    fun dumpDaemonState(): String?

    fun triggerAlert(
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        durationMs: Long,
        requiresFaceDown: Boolean = false,
        dndMode: DndMode = DndMode.ALWAYS,
        quietHoursMode: QuietHoursMode = QuietHoursMode.ALWAYS,
        quietStartMinutes: Int = -1,
        quietEndMinutes: Int = -1
    )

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
        quietStartMinutes: Int = -1,
        quietEndMinutes: Int = -1
    )

    fun startIncomingCall(
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        requiresFaceDown: Boolean = false,
        dndMode: DndMode = DndMode.ALWAYS,
        quietHoursMode: QuietHoursMode = QuietHoursMode.ALWAYS,
        quietStartMinutes: Int = -1,
        quietEndMinutes: Int = -1
    )

    fun setDeviceFaceDown(faceDown: Boolean)
    fun setDndActive(dndActive: Boolean)
    fun setDndSuppressEnabled(enabled: Boolean)
    fun setQuietHours(enabled: Boolean, main: QuietWindow, week: List<QuietWindow>)
    fun setCameraHoldEnabled(enabled: Boolean)
    fun setRearCameraActive(active: Boolean)
    fun startRecordingLight(pattern: String, color: Long, brightness: Float, speedMs: Long)
    fun stopRecordingLight()
    fun setInPocket(inPocket: Boolean)
    fun setProgress(show: ProgressShow, remainingMs: Long)
    fun clearProgress()
    fun setPause(pause: PauseState?)
    fun setSplitRing(enabled: Boolean)
    fun setSplitAnimation(animation: SplitAnimation)
    fun setSplitLook(look: SplitLook)
    fun stopIncomingCall()

    fun startInCall(
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        requiresFaceDown: Boolean,
        dndMode: DndMode,
        quietHoursMode: QuietHoursMode,
        quietStartMinutes: Int,
        quietEndMinutes: Int
    )

    fun stopInCall()
    fun testAlert(pattern: String, color: Long, brightness: Float, speedMs: Long, durationMs: Long)
    fun setSplitSpeed(speed: Float)
    fun setSplitAnnounceNew(enabled: Boolean)
    fun setChannelOrder(order: List<LightChannel>)
    fun testSplit(colors: LongArray, animation: SplitAnimation, look: SplitLook, speed: Float, durationMs: Long)
    fun cancelTestAlert()
    fun triggerAutomation(
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        durationMs: Long,
        requiresFaceDown: Boolean,
        dndMode: DndMode,
        quietHoursMode: QuietHoursMode,
        respectConditions: Boolean
    )
    fun stopAutomation()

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
        quietStartMinutes: Int?,
        quietEndMinutes: Int?
    )

    fun setBatteryState(levelPercent: Int, charging: Boolean, full: Boolean)
    fun removeAlert(key: String)
    fun clearAlert()
    fun getSecureString(key: String): String?
    fun getGlobalString(key: String): String?
    fun putGlobalString(key: String, value: String): Boolean
    fun setEntitled(entitled: Boolean)
    fun setGeminiConfig(settings: GeminiSettings, enabled: Boolean, globalOnlyWhenFaceDown: Boolean)
    fun setDndIndicatorConfig(settings: DndIndicatorSettings, enabled: Boolean, globalOnlyWhenFaceDown: Boolean)
}

/** Connection hooks [DaemonBridge] supplies to [DaemonProxy]. */
internal interface DaemonTransport {
    val liveService: IHiLightService?
    val currentState: DaemonBridge.State
    fun onRemoteFailure(op: String, error: Throwable)
}

/**
 * Typed AIDL proxy and reconnect replay cache for [DaemonBridge]. Separates wire formatting and
 * cached config replay from Shizuku / Wireless-ADB transport lifecycle management.
 */
internal class DaemonProxy : DaemonCommands {

    @Volatile
    private var transport: DaemonTransport? = null

    fun attachTransport(transport: DaemonTransport) {
        this.transport = transport
    }

    private fun runRemote(op: String, block: (IHiLightService) -> Unit) {
        val t = transport ?: return
        val s = t.liveService
        if (s == null) {
            // Worth seeing in a report: a dropped removeAlert/stopIncomingCall is one way the
            // ring could be left lit.
            DebugLog.w(TAG, "$op dropped: daemon not connected (${t.currentState})")
            return
        }
        runCatching { block(s) }.onFailure { t.onRemoteFailure(op, it) }
    }

    private fun <T> queryRemote(op: String, default: T, block: (IHiLightService) -> T): T {
        val t = transport ?: return default
        val s = t.liveService ?: return default
        return runCatching { block(s) }
            .onFailure { t.onRemoteFailure(op, it) }
            .getOrDefault(default)
    }

    /**
     * Replays cached daemon-side configs after a fresh daemon attaches, so settings pushed while
     * disconnected are never silently lost.
     */
    fun replayCached() {
        lastBatteryConfig?.let { sendBatteryConfig(it) }
        lastBatteryState?.let { sendBatteryState(it) }
        lastEntitled?.let { sendEntitled(it) }
        lastGeminiConfig?.let { sendGeminiConfig(it) }
        lastDndIndicatorConfig?.let { sendDndIndicatorConfig(it) }
    }

    override fun isRingStuck(): Boolean = queryRemote("isRingStuck", false) { it.isRingStuck() }

    override fun dumpDaemonState(): String? = queryRemote("dumpState", null) { it.dumpState() }

    override fun triggerAlert(
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        durationMs: Long,
        requiresFaceDown: Boolean,
        dndMode: DndMode,
        quietHoursMode: QuietHoursMode,
        quietStartMinutes: Int,
        quietEndMinutes: Int
    ) {
        DebugLog.i(TAG, "triggerAlert: pattern=$pattern, color=$color, durationMs=$durationMs, requiresFaceDown=$requiresFaceDown, dndMode=$dndMode, quietHoursMode=$quietHoursMode")
        runRemote("triggerAlert") {
            it.triggerAlert(
                pattern,
                color,
                brightness,
                speedMs,
                durationMs,
                requiresFaceDown,
                dndMode.id,
                quietHoursMode.id,
                quietStartMinutes,
                quietEndMinutes
            )
        }
    }

    override fun postAlert(
        key: String,
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        durationMs: Long,
        requiresFaceDown: Boolean,
        dndMode: DndMode,
        quietHoursMode: QuietHoursMode,
        quietStartMinutes: Int,
        quietEndMinutes: Int
    ) {
        DebugLog.i(TAG, "postAlert [key=$key]: pattern=$pattern, color=$color, durationMs=$durationMs, requiresFaceDown=$requiresFaceDown, dndMode=$dndMode, quietHoursMode=$quietHoursMode")
        runRemote("postAlert") {
            it.postAlert(
                key,
                pattern,
                color,
                brightness,
                speedMs,
                durationMs,
                requiresFaceDown,
                dndMode.id,
                quietHoursMode.id,
                quietStartMinutes,
                quietEndMinutes
            )
        }
    }

    override fun startIncomingCall(
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        requiresFaceDown: Boolean,
        dndMode: DndMode,
        quietHoursMode: QuietHoursMode,
        quietStartMinutes: Int,
        quietEndMinutes: Int
    ) {
        DebugLog.i(TAG, "startIncomingCall: pattern=$pattern, color=$color, requiresFaceDown=$requiresFaceDown, dndMode=$dndMode, quietHoursMode=$quietHoursMode")
        runRemote("startIncomingCall") {
            it.startIncomingCall(
                pattern,
                color,
                brightness,
                speedMs,
                requiresFaceDown,
                dndMode.id,
                quietHoursMode.id,
                quietStartMinutes,
                quietEndMinutes
            )
        }
    }

    override fun setDeviceFaceDown(faceDown: Boolean) {
        runRemote("setDeviceFaceDown") { it.setDeviceFaceDown(faceDown) }
    }

    override fun setDndActive(dndActive: Boolean) {
        runRemote("setDndActive") { it.setDndActive(dndActive) }
    }

    override fun setDndSuppressEnabled(enabled: Boolean) {
        runRemote("setDndSuppressEnabled") { it.setDndSuppressEnabled(enabled) }
    }

    /**
     * [week] is each day's window, Monday first. A daemon from before setQuietHoursWeek answers it
     * with false, and then gets [main] for every day through the old call instead. Never both, or a
     * current daemon would briefly use [main] on every day in between.
     */
    override fun setQuietHours(enabled: Boolean, main: QuietWindow, week: List<QuietWindow>) {
        runRemote("setQuietHours") { service ->
            // A day without quiet hours goes as a start equal to its end.
            val tookWeek = service.setQuietHoursWeek(
                enabled,
                week.map { if (it.isEmpty) 0 else it.startMinutes }.toIntArray(),
                week.map { if (it.isEmpty) 0 else it.endMinutes }.toIntArray()
            )
            if (!tookWeek) service.setQuietHours(enabled, main.startMinutes, main.endMinutes)
        }
    }

    override fun setCameraHoldEnabled(enabled: Boolean) {
        runRemote("setCameraHoldEnabled") { it.setCameraHoldEnabled(enabled) }
    }

    override fun setRearCameraActive(active: Boolean) {
        runRemote("setRearCameraActive") { it.setRearCameraActive(active) }
    }

    override fun startRecordingLight(pattern: String, color: Long, brightness: Float, speedMs: Long) {
        runRemote("startRecordingLight") { it.startRecordingLight(pattern, color, brightness, speedMs) }
    }

    override fun stopRecordingLight() {
        runRemote("stopRecordingLight") { it.stopRecordingLight() }
    }

    override fun setInPocket(inPocket: Boolean) {
        runRemote("setInPocket") { it.setInPocket(inPocket) }
    }

    override fun setProgress(show: ProgressShow, remainingMs: Long) {
        runRemote("setProgress") {
            it.setProgress(
                show.key,
                show.totalMs,
                remainingMs,
                show.fraction,
                show.color,
                show.brightness,
                show.requiresFaceDown,
                show.dndMode.id,
                show.quietHoursMode.id,
                show.quietStartMinutes ?: -1,
                show.quietEndMinutes ?: -1
            )
        }
    }

    override fun clearProgress() {
        runRemote("clearProgress") { it.clearCountdown() }
    }

    override fun setPause(pause: PauseState?) {
        runRemote("setPause") { it.setPause(pause?.untilMillis ?: 0L, pause?.features?.let(PauseFeature::encode).orEmpty()) }
    }

    override fun setSplitRing(enabled: Boolean) {
        runRemote("setSplitRing") { it.setSplitRing(enabled) }
    }

    override fun setSplitAnimation(animation: SplitAnimation) {
        runRemote("setSplitAnimation") { it.setSplitAnimation(animation.id) }
    }

    override fun setSplitLook(look: SplitLook) {
        runRemote("setSplitLook") { it.setSplitLook(look.dimmest, look.brightest, look.steady) }
    }

    override fun stopIncomingCall() {
        DebugLog.i(TAG, "stopIncomingCall called")
        runRemote("stopIncomingCall") { it.stopIncomingCall() }
    }

    override fun startInCall(
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        requiresFaceDown: Boolean,
        dndMode: DndMode,
        quietHoursMode: QuietHoursMode,
        quietStartMinutes: Int,
        quietEndMinutes: Int
    ) {
        runRemote("startInCall") {
            it.startInCall(
                pattern,
                color,
                brightness,
                speedMs,
                requiresFaceDown,
                dndMode.id,
                quietHoursMode.id,
                quietStartMinutes,
                quietEndMinutes
            )
        }
    }

    override fun stopInCall() {
        DebugLog.i(TAG, "stopInCall called")
        runRemote("stopInCall") { it.stopInCall() }
    }

    override fun testAlert(pattern: String, color: Long, brightness: Float, speedMs: Long, durationMs: Long) {
        DebugLog.i(TAG, "testAlert: pattern=$pattern, color=$color, durationMs=$durationMs")
        runRemote("testAlert") { it.testAlert(pattern, color, brightness, speedMs, durationMs) }
    }

    override fun setSplitSpeed(speed: Float) {
        runRemote("setSplitSpeed") { it.setSplitSpeed(speed) }
    }

    override fun setSplitAnnounceNew(enabled: Boolean) {
        runRemote("setSplitAnnounceNew") { it.setSplitAnnounceNew(enabled) }
    }

    override fun setChannelOrder(order: List<LightChannel>) {
        runRemote("setChannelOrder") { it.setChannelOrder(LightChannel.encode(order)) }
    }

    override fun testSplit(colors: LongArray, animation: SplitAnimation, look: SplitLook, speed: Float, durationMs: Long) {
        DebugLog.i(TAG, "testSplit: ${colors.size} arcs, animation=${animation.id}, $look, speed=$speed, durationMs=$durationMs")
        runRemote("testSplit") {
            it.testSplitAtSpeed(colors, animation.id, look.dimmest, look.brightest, look.steady, speed, durationMs)
        }
    }

    override fun cancelTestAlert() {
        runRemote("cancelTestAlert") { it.cancelTestAlert() }
    }

    override fun triggerAutomation(
        pattern: String,
        color: Long,
        brightness: Float,
        speedMs: Long,
        durationMs: Long,
        requiresFaceDown: Boolean,
        dndMode: DndMode,
        quietHoursMode: QuietHoursMode,
        respectConditions: Boolean
    ) {
        DebugLog.i(TAG, "triggerAutomation: pattern=$pattern, color=$color, durationMs=$durationMs, respectConditions=$respectConditions")
        runRemote("triggerAutomation") {
            it.triggerAutomation(
                pattern, color, brightness, speedMs, durationMs,
                requiresFaceDown, dndMode.id, quietHoursMode.id, respectConditions
            )
        }
    }

    override fun stopAutomation() {
        runRemote("stopAutomation") { it.stopAutomation() }
    }

    @Volatile
    private var lastBatteryConfig: CachedBatteryConfig? = null

    @Volatile
    private var lastBatteryState: CachedBatteryState? = null

    @Volatile
    private var lastEntitled: Boolean? = null

    @Volatile
    private var lastGeminiConfig: Pair<Boolean, String>? = null

    @Volatile
    private var lastDndIndicatorConfig: Pair<Boolean, String>? = null

    private data class CachedBatteryConfig(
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
        val requiresFaceDown: Boolean,
        val dndMode: DndMode,
        val quietHoursMode: QuietHoursMode,
        val quietStartMinutes: Int?,
        val quietEndMinutes: Int?
    )

    private data class CachedBatteryState(val levelPercent: Int, val charging: Boolean, val full: Boolean)

    override fun setBatteryConfig(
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
        quietStartMinutes: Int?,
        quietEndMinutes: Int?
    ) {
        val config = CachedBatteryConfig(
            enabled, chargingPattern, lowPattern, autoColor, color, showCharging,
            lowWarningEnabled, lowThresholdPercent, fullTimeoutMinutes,
            overridesNotifications, requiresFaceDown, dndMode, quietHoursMode,
            quietStartMinutes, quietEndMinutes
        )
        lastBatteryConfig = config
        sendBatteryConfig(config)
    }

    private fun sendBatteryConfig(config: CachedBatteryConfig) {
        runRemote("setBatteryConfig") {
            it.setBatteryConfig(
                config.enabled,
                config.chargingPattern.id,
                config.lowPattern.id,
                config.autoColor,
                config.color,
                config.showCharging,
                config.lowWarningEnabled,
                config.lowThresholdPercent,
                config.fullTimeoutMinutes ?: -1,
                config.overridesNotifications,
                config.requiresFaceDown,
                config.dndMode.id,
                // .id (not .name): QuietHoursMode.fromId on the daemon side matches against the
                // lowercase wire id, same as every other mode sent over this AIDL surface.
                config.quietHoursMode.id,
                config.quietStartMinutes ?: -1,
                config.quietEndMinutes ?: -1
            )
        }
    }

    override fun setBatteryState(levelPercent: Int, charging: Boolean, full: Boolean) {
        val state = CachedBatteryState(levelPercent, charging, full)
        lastBatteryState = state
        sendBatteryState(state)
    }

    private fun sendBatteryState(state: CachedBatteryState) {
        runRemote("setBatteryState") { it.setBatteryState(state.levelPercent, state.charging, state.full) }
    }

    override fun removeAlert(key: String) {
        DebugLog.i(TAG, "removeAlert [key=$key]")
        runRemote("removeAlert") { it.removeAlert(key) }
    }

    override fun clearAlert() {
        DebugLog.i(TAG, "clearAlert called")
        runRemote("clearAlert") { it.clearAlert() }
    }

    override fun getSecureString(key: String): String? =
        queryRemote("getSecureString", null) { it.getSecureString(key) }

    override fun getGlobalString(key: String): String? =
        queryRemote("getGlobalString", null) { it.getGlobalString(key) }

    override fun putGlobalString(key: String, value: String): Boolean =
        queryRemote("putGlobalString", false) { it.putGlobalString(key, value) }

    override fun setEntitled(entitled: Boolean) {
        lastEntitled = entitled
        sendEntitled(entitled)
    }

    private fun sendEntitled(entitled: Boolean) {
        runRemote("setEntitled") { it.setEntitled(entitled) }
    }

    override fun setGeminiConfig(settings: GeminiSettings, enabled: Boolean, globalOnlyWhenFaceDown: Boolean) {
        val states = JSONObject()
        GeminiState.entries.forEach { state ->
            val look = settings.look(state)
            if (!look.isEnabled) return@forEach
            states.put(state.id, JSONObject().apply {
                put("pattern", look.pattern.id)
                put("color", look.color)
                put("brightness", look.brightness.toDouble())
                put("speed", look.speed.toDouble())
                put("requiresFaceDown", look.faceDownMode.requiresFaceDown(globalOnlyWhenFaceDown))
                put("dndMode", look.dndMode.id)
                put("quietHoursMode", look.quietHoursMode.id)
                put("quietStart", look.quietHoursStartMinutes ?: -1)
                put("quietEnd", look.quietHoursEndMinutes ?: -1)
            })
        }
        val config = enabled to states.toString()
        lastGeminiConfig = config
        sendGeminiConfig(config)
    }

    private fun sendGeminiConfig(config: Pair<Boolean, String>) {
        runRemote("setGeminiConfig") { it.setGeminiConfig(config.first, config.second) }
    }

    override fun setDndIndicatorConfig(settings: DndIndicatorSettings, enabled: Boolean, globalOnlyWhenFaceDown: Boolean) {
        val json = JSONObject().apply {
            put("showIndicator", settings.indicatorEnabled)
            put("pattern", settings.pattern.id)
            put("color", settings.color)
            put("brightness", settings.brightness.toDouble())
            put("speed", settings.speed.toDouble())
            put("showForSeconds", settings.showFor.seconds ?: -1)
            put("flashOnChange", settings.flashOnChange)
            put("overridesBattery", settings.overridesBattery)
            put("requiresFaceDown", settings.faceDownMode.requiresFaceDown(globalOnlyWhenFaceDown))
            put("quietHoursMode", settings.quietHoursMode.id)
            put("quietStart", settings.quietHoursStartMinutes ?: -1)
            put("quietEnd", settings.quietHoursEndMinutes ?: -1)
        }
        val config = enabled to json.toString()
        lastDndIndicatorConfig = config
        sendDndIndicatorConfig(config)
    }

    private fun sendDndIndicatorConfig(config: Pair<Boolean, String>) {
        runRemote("setDndIndicatorConfig") { it.setDndIndicatorConfig(config.first, config.second) }
    }

    companion object {
        private const val TAG = "HiLightPlus"
    }
}

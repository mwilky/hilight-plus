package com.mwilky.hilight.plus.core

import android.content.Context
import android.os.Binder
import android.os.Parcel
import android.os.Process
import android.os.RemoteException
import com.mwilky.hilight.plus.BatteryPattern
import com.mwilky.hilight.plus.BuildConfig
import com.mwilky.hilight.plus.DebugLog
import com.mwilky.hilight.plus.DndMode
import com.mwilky.hilight.plus.GeminiState
import com.mwilky.hilight.plus.LowBatteryPattern
import com.mwilky.hilight.plus.PatternMode
import com.mwilky.hilight.plus.PauseFeature
import com.mwilky.hilight.plus.QuietHoursMode
import com.mwilky.hilight.plus.QuietWindow
import com.mwilky.hilight.plus.SplitAnimation
import com.mwilky.hilight.plus.SplitLook
import com.mwilky.hilight.plus.DEFAULT_SPEED
import com.mwilky.hilight.plus.clampSpeed
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Privileged daemon running under Shell UID (2000), started either by Shizuku (as a UserService)
 * or by the app itself over Wireless debugging ([DaemonMain]).
 * Implements [IHiLightService] to receive strongly-typed commands from the app.
 *
 * Only [appUid] (and this process's own UID, which is how Shizuku tears it down) may call in:
 * the binder is a shell-privileged surface, so nothing else on the phone should be able to use it.
 */
class HiLightDaemonService(private val appUid: Int) : IHiLightService.Stub() {

    /** Shizuku constructs UserServices with a Context for the app's package. */
    constructor(context: Context) : this(context.applicationInfo.uid)

    private val engine = LightEngine()
    private val geminiWatcher = GeminiWatcher { engine.setGeminiState(it) }

    private val stateLock = Any()
    private val logSinkLock = Any()

    // The last Gemini config the app sent, so a change of entitlement can apply it again.
    private var geminiEnabled = false
    private var geminiLooks: Map<GeminiState, LightEngine.GeminiLookSpec> = emptyMap()

    // Likewise the last DND indicator config.
    private var dndIndicator: LightEngine.DndIndicatorSpec? = null

    @Volatile
    private var entitled = true

    private var logSink: DebugLog.Sink? = null

    // The app process kept out of the freezer, 0 until the app connects.
    @Volatile
    private var appPid = 0
    private val freezerWatch = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "app-freezer").apply { isDaemon = true }
    }

    init {
        DebugLog.source = "daemon"
        killStaleDaemons()
        DebugLog.d(TAG, "System lights before start:\n${lightsDump()}")
        DebugLog.i(TAG, "Android's recent Wireless debugging decisions:\n${adbSystemLog()}")
        try {
            engine.start()
            DebugLog.i(TAG, "HiLightDaemonService started (PID ${Process.myPid()}, UID ${Process.myUid()}, ${engine.ledCount} LEDs)")
        } catch (t: Throwable) {
            DebugLog.e(TAG, "Failed to start HiLightDaemonService: ${t.message}", t)
        }
        freezerWatch.scheduleWithFixedDelay(
            ::checkAppUnfrozen, FREEZER_CHECK_MINUTES, FREEZER_CHECK_MINUTES, TimeUnit.MINUTES
        )
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code in FIRST_CALL_TRANSACTION..LAST_CALL_TRANSACTION) {
            val caller = Binder.getCallingUid()
            if (caller != appUid && caller != Process.myUid() && caller != Process.ROOT_UID) {
                DebugLog.w(TAG, "Rejected call $code from UID $caller")
                throw SecurityException("UID $caller may not use the HiLight Plus daemon")
            }
        }
        return super.onTransact(code, data, reply, flags)
    }

    override fun triggerAlert(
        pattern: String?,
        color: Long,
        brightness: Float,
        speedMs: Long,
        durationMs: Long,
        requiresFaceDown: Boolean,
        dndMode: String?,
        quietHoursMode: String?,
        quietStartMinutes: Int,
        quietEndMinutes: Int
    ) {
        if (!entitled) return
        engine.triggerAlert(
            pattern ?: "solid",
            color,
            brightness,
            speedMs,
            durationMs,
            requiresFaceDown,
            DndMode.fromId(dndMode),
            QuietHoursMode.fromId(quietHoursMode),
            quietStartMinutes.takeIf { it >= 0 },
            quietEndMinutes.takeIf { it >= 0 }
        )
    }

    override fun postAlert(
        key: String?,
        pattern: String?,
        color: Long,
        brightness: Float,
        speedMs: Long,
        durationMs: Long,
        requiresFaceDown: Boolean,
        dndMode: String?,
        quietHoursMode: String?,
        quietStartMinutes: Int,
        quietEndMinutes: Int
    ) {
        if (key != null && entitled) {
            engine.postAlert(
                key,
                pattern ?: "solid",
                color,
                brightness,
                speedMs,
                durationMs,
                requiresFaceDown,
                DndMode.fromId(dndMode),
                QuietHoursMode.fromId(quietHoursMode),
                quietStartMinutes.takeIf { it >= 0 },
                quietEndMinutes.takeIf { it >= 0 }
            )
        }
    }

    override fun startIncomingCall(
        pattern: String?,
        color: Long,
        brightness: Float,
        speedMs: Long,
        requiresFaceDown: Boolean,
        dndMode: String?,
        quietHoursMode: String?,
        quietStartMinutes: Int,
        quietEndMinutes: Int
    ) {
        if (!entitled) return
        engine.startIncomingCall(
            pattern ?: "solid",
            color,
            brightness,
            speedMs,
            requiresFaceDown,
            DndMode.fromId(dndMode),
            QuietHoursMode.fromId(quietHoursMode),
            quietStartMinutes.takeIf { it >= 0 },
            quietEndMinutes.takeIf { it >= 0 }
        )
    }

    override fun setDeviceFaceDown(faceDown: Boolean) {
        engine.setDeviceFaceDown(faceDown)
    }

    override fun setDndActive(dndActive: Boolean) {
        engine.setDndActive(dndActive)
    }

    override fun setDndSuppressEnabled(enabled: Boolean) {
        engine.setDndSuppressEnabled(enabled)
    }

    override fun setQuietHours(enabled: Boolean, startMinutes: Int, endMinutes: Int) {
        engine.setQuietHours(enabled, List(7) { QuietWindow(startMinutes, endMinutes) })
    }

    override fun setQuietHoursWeek(enabled: Boolean, startMinutes: IntArray?, endMinutes: IntArray?): Boolean {
        if (startMinutes?.size != 7 || endMinutes?.size != 7) {
            DebugLog.w(TAG, "setQuietHoursWeek ignored: needs 7 days, got ${startMinutes?.size}/${endMinutes?.size}")
            return true
        }
        engine.setQuietHours(enabled, List(7) { QuietWindow(startMinutes[it], endMinutes[it]) })
        return true
    }

    override fun setPause(untilEpochMs: Long, features: String?) {
        engine.setPause(untilEpochMs, PauseFeature.parse(features))
    }

    override fun setRearCameraActive(active: Boolean) {
        engine.setRearCameraActive(active)
    }

    override fun setCameraHoldEnabled(enabled: Boolean) {
        engine.setCameraHoldEnabled(enabled)
    }

    override fun triggerAutomation(
        pattern: String?,
        color: Long,
        brightness: Float,
        speedMs: Long,
        durationMs: Long,
        requiresFaceDown: Boolean,
        dndMode: String?,
        quietHoursMode: String?,
        respectConditions: Boolean
    ) {
        if (!entitled) return
        engine.triggerAutomation(
            pattern = pattern ?: PatternMode.BREATHE.id,
            color = color,
            brightness = brightness,
            speedMs = speedMs,
            durationMs = durationMs,
            requiresFaceDown = requiresFaceDown,
            dndMode = DndMode.fromId(dndMode),
            quietHoursMode = QuietHoursMode.fromId(quietHoursMode),
            respectConditions = respectConditions
        )
    }

    override fun stopAutomation() {
        engine.stopAutomation()
    }

    override fun startRecordingLight(pattern: String?, color: Long, brightness: Float, speedMs: Long) {
        if (!entitled) return
        engine.startRecordingLight(pattern ?: PatternMode.CAMERA_BLINK.id, color, brightness, speedMs)
    }

    override fun stopRecordingLight() {
        engine.stopRecordingLight()
    }

    override fun setInPocket(inPocket: Boolean) {
        engine.setInPocket(inPocket)
    }

    override fun setCountdown(
        key: String?,
        totalMs: Long,
        remainingMs: Long,
        requiresFaceDown: Boolean,
        dndMode: String?,
        quietHoursMode: String?
    ) {
        if (key == null || !entitled) return
        engine.setCountdown(key, totalMs, remainingMs, requiresFaceDown, DndMode.fromId(dndMode), QuietHoursMode.fromId(quietHoursMode))
    }

    override fun clearCountdown() {
        engine.clearCountdown()
    }

    override fun setProgress(
        key: String?,
        totalMs: Long,
        remainingMs: Long,
        fraction: Float,
        color: Long,
        brightness: Float,
        requiresFaceDown: Boolean,
        dndMode: String?,
        quietHoursMode: String?,
        quietStart: Int,
        quietEnd: Int
    ) {
        if (key == null || !entitled) return
        val dnd = DndMode.fromId(dndMode)
        val quiet = QuietHoursMode.fromId(quietHoursMode)
        val start = quietStart.takeIf { it >= 0 }
        val end = quietEnd.takeIf { it >= 0 }
        if (totalMs > 0L) {
            engine.setCountdown(key, totalMs, remainingMs, requiresFaceDown, dnd, quiet, start, end)
        } else {
            engine.setFill(key, fraction, color, brightness, requiresFaceDown, dnd, quiet, start, end)
        }
    }

    override fun setSplitRing(enabled: Boolean) {
        engine.setSplitRing(enabled)
    }

    override fun setSplitAnimation(animation: String?) {
        engine.setSplitAnimation(SplitAnimation.fromId(animation))
    }

    override fun setSplitLook(dimmest: Float, brightest: Float, steady: Float) {
        engine.setSplitLook(SplitLook(dimmest, brightest, steady).clamped())
    }

    override fun testAlert(pattern: String?, color: Long, brightness: Float, speedMs: Long, durationMs: Long) {
        engine.testAlert(pattern ?: "solid", color, brightness, speedMs, durationMs)
    }

    override fun testSplit(colors: LongArray?, animation: String?, dimmest: Float, brightest: Float, steady: Float, durationMs: Long) {
        testSplitAtSpeed(colors, animation, dimmest, brightest, steady, DEFAULT_SPEED, durationMs)
    }

    override fun setSplitSpeed(speed: Float) {
        engine.setSplitSpeed(clampSpeed(speed))
    }

    override fun setSplitAnnounceNew(enabled: Boolean) {
        engine.setSplitAnnounceNew(enabled)
    }

    override fun setChannelOrder(channels: String?) {
        engine.setChannelOrder(LightChannel.decode(channels))
    }

    override fun startInCall(
        pattern: String?,
        color: Long,
        brightness: Float,
        speedMs: Long,
        requiresFaceDown: Boolean,
        dndMode: String?,
        quietHoursMode: String?,
        quietStartMinutes: Int,
        quietEndMinutes: Int
    ) {
        if (!entitled) return
        engine.startInCall(
            pattern ?: "solid",
            color,
            brightness,
            speedMs,
            requiresFaceDown,
            DndMode.fromId(dndMode),
            QuietHoursMode.fromId(quietHoursMode),
            quietStartMinutes.takeIf { it >= 0 },
            quietEndMinutes.takeIf { it >= 0 }
        )
    }

    override fun stopInCall() {
        engine.stopInCall()
    }

    override fun testSplitAtSpeed(
        colors: LongArray?,
        animation: String?,
        dimmest: Float,
        brightest: Float,
        steady: Float,
        speed: Float,
        durationMs: Long
    ) {
        engine.testSplit(
            colors ?: LongArray(0),
            SplitAnimation.fromId(animation),
            SplitLook(dimmest, brightest, steady).clamped(),
            clampSpeed(speed),
            durationMs
        )
    }

    override fun cancelTestAlert() {
        engine.cancelTestAlert()
    }

    override fun setBatteryConfig(
        enabled: Boolean,
        chargingPattern: String?,
        lowPattern: String?,
        autoColor: Boolean,
        color: Long,
        showCharging: Boolean,
        lowWarningEnabled: Boolean,
        lowThresholdPercent: Int,
        fullTimeoutMinutes: Int,
        overridesNotifications: Boolean,
        requiresFaceDown: Boolean,
        dndMode: String?,
        quietHoursMode: String?,
        quietStartMinutes: Int,
        quietEndMinutes: Int
    ) {
        engine.setBatteryConfig(
            enabled && entitled,
            BatteryPattern.fromId(chargingPattern),
            LowBatteryPattern.fromId(lowPattern),
            autoColor,
            color,
            showCharging,
            lowWarningEnabled,
            lowThresholdPercent,
            fullTimeoutMinutes.takeIf { it >= 0 },
            overridesNotifications,
            requiresFaceDown,
            DndMode.fromId(dndMode),
            QuietHoursMode.fromId(quietHoursMode),
            quietStartMinutes.takeIf { it >= 0 },
            quietEndMinutes.takeIf { it >= 0 }
        )
    }

    override fun setBatteryState(levelPercent: Int, charging: Boolean, full: Boolean) {
        engine.setBatteryState(levelPercent, charging, full)
    }

    override fun stopIncomingCall() {
        engine.stopIncomingCall()
    }

    override fun removeAlert(key: String?) {
        if (key != null) {
            engine.removeAlert(key)
        }
    }

    override fun clearAlert() {
        engine.clearAlert()
    }

    override fun turnOff() {
        engine.turnOff()
    }

    override fun getLedCount(): Int {
        return engine.ledCount
    }

    /**
     * Returns the value, an empty string when the key has never been written (so the caller can
     * apply the stock default), or null when the read failed.
     */
    override fun getSecureString(key: String?): String? {
        if (key.isNullOrBlank()) return null
        return runSettings("get", "secure", key)?.let { if (it == "null") "" else it }
    }

    override fun getGlobalString(key: String?): String? {
        if (key.isNullOrBlank()) return null
        return runSettings("get", "global", key)?.takeIf { it.isNotBlank() && it != "null" }
    }

    /**
     * Writes to Settings.Global, which the shell UID may do and which survives the app's data
     * being cleared. Used for the trial start so a data clear doesn't restart the clock.
     */
    override fun putGlobalString(key: String?, value: String?): Boolean {
        if (key.isNullOrBlank() || value.isNullOrBlank()) return false
        runSettings("put", "global", key, value) ?: return false
        return true
    }

    override fun getVersionCode(): Int = BuildConfig.VERSION_CODE

    /**
     * Lets the app write Settings.Global itself, so it can turn Wireless debugging back on after a
     * reboot and restart this daemon without asking the user to do anything.
     */
    override fun grantWriteSecureSettings(): Boolean {
        val granted = execWithTimeout(
            arrayOf("pm", "grant", BuildConfig.APPLICATION_ID, "android.permission.WRITE_SECURE_SETTINGS"),
            timeoutSeconds = 5L
        )?.first == 0
        DebugLog.i(TAG, "grantWriteSecureSettings: $granted")
        return granted
    }

    /**
     * Runs the `settings` shell command. Returns the first line of stdout, an empty string when
     * the command succeeded silently (e.g. `put`), or null on failure / timeout. A `get` of a key
     * that has never been written returns the literal "null".
     */
    private fun runSettings(vararg args: String): String? {
        val (exitCode, output) = execWithTimeout(arrayOf("settings", *args), timeoutSeconds = 2L) ?: return null
        if (exitCode != 0) return null
        return output.lineSequence().firstOrNull()?.trim().orEmpty()
    }

    /**
     * Runs a shell command and returns all of its stdout, or null on failure / timeout. For
     * diagnostics only: nothing here should depend on the exact output format.
     */
    private fun runCommand(vararg args: String): String? {
        val (_, output) = execWithTimeout(arrayOf(*args), timeoutSeconds = 2L) ?: return null
        return output.trimEnd()
    }

    /**
     * Runs [command] with merged stderr and a bounded [timeoutSeconds] wait, draining output on a
     * daemon thread so a hanging child process still hits its timeout instead of blocking forever.
     */
    private fun execWithTimeout(command: Array<String>, timeoutSeconds: Long): Pair<Int, String>? {
        var process: java.lang.Process? = null
        return try {
            val started = ProcessBuilder(*command)
                .redirectErrorStream(true)
                .start()
            process = started
            var output = ""
            val reader = Thread({
                output = runCatching { started.inputStream.bufferedReader().use { it.readText() } }.getOrDefault("")
            }, "HiLightPlus-Exec").apply {
                isDaemon = true
                start()
            }
            if (!started.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                started.destroyForcibly()
                reader.join(500)
                DebugLog.w(TAG, "${command.joinToString(" ")} timed out after ${timeoutSeconds}s")
                return null
            }
            reader.join(500)
            started.exitValue() to output
        } catch (t: Throwable) {
            DebugLog.w(TAG, "${command.joinToString(" ")} failed: ${t.message}")
            null
        } finally {
            process?.destroy()
        }
    }

    /** The system lights service's own view, including every open session on the ring. */
    private fun lightsDump(): String = runCommand("dumpsys", "lights") ?: "unavailable"

    /**
     * What Android's debugging manager has logged lately, for working out who switched Wireless
     * debugging off and when: the shell user may read the system log, the app may not. A boot's
     * lines are often gone by the time a daemon runs, so this is best effort. Network names and
     * keys are left out: the log is meant to be shared.
     */
    private fun adbSystemLog(): String {
        val lines = runCommand(
            "logcat", "-d", "-b", "main", "-b", "system", "-v", "time",
            "AdbDebuggingManager:*", "AdbService:*", "AdbWifiNetworkMonitor:*", "*:S"
        ) ?: return "unavailable"
        val network = Regex("""(bssid|ssid)=[^,}]*""")
        return lines.lines()
            .filterNot { it.contains("packet") || it.contains("key message") }
            .takeLast(40)
            .joinToString("\n") { network.replace(it, "\$1=…") }
            .ifBlank { "none kept" }
    }

    /**
     * An older copy of this process (one Shizuku lost track of, one from before an app update, or
     * one started by the other launcher) would keep its light session, and its last frame, alive,
     * and can outrank ours. Only one should ever run, so end the others.
     */
    private fun killStaleDaemons() {
        val name = "${BuildConfig.APPLICATION_ID}:$PROCESS_SUFFIX"
        val pids = runCommand("pidof", name)?.split(' ')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()
        for (pid in pids) {
            if (pid == Process.myPid()) continue
            DebugLog.w(TAG, "Killing stale daemon process $pid")
            Process.killProcess(pid)
        }
    }

    /**
     * Trial expired and not purchased: stop showing alerts and refuse new ones. The test
     * channel stays open so the paywall can still demo the lights.
     */
    override fun setEntitled(entitled: Boolean) {
        synchronized(stateLock) {
            if (this.entitled == entitled) return
            this.entitled = entitled
            DebugLog.i(TAG, "setEntitled: $entitled")
            if (!entitled) {
                engine.stopIncomingCall()
                engine.stopInCall()
                engine.stopRecordingLight()
                engine.stopAutomation()
                engine.clearAlert()
                engine.clearCountdown()
            }
            applyGeminiLocked()
            applyDndIndicatorLocked()
        }
    }

    override fun setDndIndicatorConfig(enabled: Boolean, configJson: String?) {
        val config = runCatching { JSONObject(configJson ?: "{}") }.getOrElse {
            DebugLog.w(TAG, "Bad DND indicator config: ${it.message}")
            null
        }
        val pattern = config?.optString("pattern").orEmpty()
        val parsed = if (!enabled || config == null || pattern.isEmpty()) {
            null
        } else {
            LightEngine.DndIndicatorSpec(
                showIndicator = config.optBoolean("showIndicator", true),
                look = LightEngine.AlertLook(
                    pattern = pattern,
                    color = config.optLong("color"),
                    brightness = config.optDouble("brightness", 1.0).toFloat(),
                    speedMs = PatternMode.entries.find { it.id == pattern }
                        ?.speedMs(config.optDouble("speed", 1.0).toFloat()) ?: 1000L
                ),
                showForMs = config.optInt("showForSeconds", -1).takeIf { it > 0 }?.let { it * 1000L },
                flashOnChange = config.optBoolean("flashOnChange"),
                overridesBattery = config.optBoolean("overridesBattery"),
                conditions = LightEngine.AlertConditions(
                    requiresFaceDown = config.optBoolean("requiresFaceDown"),
                    quietHoursMode = QuietHoursMode.fromId(config.optString("quietHoursMode")),
                    quietStartOverride = config.optInt("quietStart", -1).takeIf { it >= 0 },
                    quietEndOverride = config.optInt("quietEnd", -1).takeIf { it >= 0 }
                )
            )
        }
        synchronized(stateLock) {
            dndIndicator = parsed
            applyDndIndicatorLocked()
        }
    }

    private fun applyDndIndicatorLocked() {
        engine.setDndIndicatorConfig(dndIndicator?.takeIf { entitled })
    }

    override fun setGeminiConfig(enabled: Boolean, statesJson: String?) {
        val states = runCatching { JSONObject(statesJson ?: "{}") }.getOrElse {
            DebugLog.w(TAG, "Bad Gemini config: ${it.message}")
            JSONObject()
        }
        val looks = buildMap {
            for (state in GeminiState.entries) {
                val look = states.optJSONObject(state.id) ?: continue
                val pattern = look.optString("pattern")
                if (pattern.isEmpty()) continue
                put(
                    state,
                    LightEngine.GeminiLookSpec(
                        look = LightEngine.AlertLook(
                            pattern = pattern,
                            color = look.optLong("color"),
                            brightness = look.optDouble("brightness", 1.0).toFloat(),
                            speedMs = PatternMode.entries.find { it.id == pattern }
                                ?.speedMs(look.optDouble("speed", 1.0).toFloat()) ?: 1000L
                        ),
                        conditions = LightEngine.AlertConditions(
                            requiresFaceDown = look.optBoolean("requiresFaceDown"),
                            dndMode = DndMode.fromId(look.optString("dndMode")),
                            quietHoursMode = QuietHoursMode.fromId(look.optString("quietHoursMode")),
                            quietStartOverride = look.optInt("quietStart", -1).takeIf { it >= 0 },
                            quietEndOverride = look.optInt("quietEnd", -1).takeIf { it >= 0 }
                        )
                    )
                )
            }
        }
        synchronized(stateLock) {
            geminiEnabled = enabled
            geminiLooks = looks
            applyGeminiLocked()
        }
    }

    /** Watches Gemini only while the feature is on and paid for, with at least one state lit. */
    private fun applyGeminiLocked() {
        val on = geminiEnabled && entitled && geminiLooks.isNotEmpty()
        engine.setGeminiConfig(on, geminiLooks)
        geminiWatcher.setEnabled(on)
    }

    /**
     * Sends this process's log lines to the app from now on, starting with any logged before the
     * app registered. A newer sink (the app reconnected) replaces the old one.
     */
    override fun setLogSink(sink: ILogSink?) {
        val pidToUnfreeze = if (sink != null && Binder.getCallingUid() == appUid) Binder.getCallingPid() else null
        synchronized(logSinkLock) {
            logSink?.let { DebugLog.detach(it) }
            logSink = null
            if (sink == null) return
            val forwarder = object : DebugLog.Sink {
                override fun write(line: String) {
                    try {
                        sink.onLog(line)
                    } catch (_: RemoteException) {
                        DebugLog.detach(this)
                    }
                }
            }
            logSink = forwarder
            DebugLog.attach(forwarder)
        }
        // Every connect sends a sink, so this follows the app across process restarts.
        if (pidToUnfreeze != null) {
            freezerWatch.execute { keepAppUnfrozen(pidToUnfreeze) }
        }
    }

    /**
     * From Android 17 QPR3 (`allow_freezing_idle_nls`) the system freezes an idle notification
     * listener's process. Frozen, the app gets no sensor events or timers, so a face-down flip or
     * a pocket goes unseen until something thaws it. A sticky unfreeze lasts for the process's
     * lifetime, so it's repeated whenever the app connects.
     */
    private fun keepAppUnfrozen(pid: Int) {
        appPid = pid
        val before = isAppFrozen(pid)
        val result = runCommand("cmd", "activity", "unfreeze", "--sticky", pid.toString())
        val after = isAppFrozen(pid)
        if (result == null || after != false) {
            DebugLog.w(TAG, "Couldn't keep app process $pid out of the freezer (frozen before=$before, after=$after): $result")
        } else {
            DebugLog.i(TAG, "Kept app process $pid out of the freezer (frozen before=$before)")
        }
    }

    /** Catches anything that freezes the app again despite the sticky unfreeze, and undoes it. */
    private fun checkAppUnfrozen() {
        val pid = appPid
        if (pid == 0 || isAppFrozen(pid) != true) return
        DebugLog.w(TAG, "App process $pid was frozen again; unfreezing it")
        keepAppUnfrozen(pid)
    }

    /** True or false from the system, or null when it can't tell (e.g. the process is gone). */
    private fun isAppFrozen(pid: Int): Boolean? =
        runCommand("cmd", "activity", "isfrozen", pid.toString())?.trim()?.toBooleanStrictOrNull()

    override fun dumpState(): String =
        "pid=${Process.myPid()} uid=${Process.myUid()} entitled=$entitled\n" +
            "appPid=$appPid appFrozen=${if (appPid == 0) null else isAppFrozen(appPid)}\n" +
            engine.describeState() +
            "\n\n-- dumpsys lights --\n" + lightsDump() +
            "\n\n-- app sensors --\n" + appSensorsDump()

    /**
     * Android's view of the app's sensors, for when face-down stops working: the app's process
     * state (sensors are cut off for apps Android treats as idle) and the sensor service's lines
     * about the app's registrations. The app can't read either for itself.
     */
    private fun appSensorsDump(): String {
        val uidState = runCommand("cmd", "activity", "get-uid-state", appUid.toString())?.trim()
        val sensors = runCommand("dumpsys", "sensorservice")?.lines().orEmpty()
        val mine = sensors.filter { line ->
            line.contains("hilight", ignoreCase = true) || line.contains("uid=$appUid") || line.contains(" $appUid ")
        }.takeLast(40)
        val idle = sensors.filter { it.contains("idle", ignoreCase = true) && it.contains(appUid.toString()) }
        return "uid=$appUid state=${uidState ?: "unavailable"}\n" +
            (idle.joinToString("\n").ifEmpty { "(no idle line for this uid)" }) + "\n" +
            (mine.joinToString("\n").ifEmpty { "(sensor service lists nothing for this app)" })
    }

    override fun isRingStuck(): Boolean {
        val mismatch = engine.ringMismatch() ?: return false
        DebugLog.w(TAG, "Ring doesn't match what this process sent: $mismatch\n${lightsDump()}")
        return true
    }

    /**
     * Logs what's holding the ring, then exits. The process ending is what makes the lights
     * service drop every session it opened, including any stuck one this process lost hold of.
     * The app reconnects and a fresh process starts.
     */
    override fun restart() {
        DebugLog.w(TAG, "Reset requested. Engine state:\n${engine.describeState()}")
        DebugLog.w(TAG, "System lights at reset:\n${lightsDump()}")
        geminiWatcher.setEnabled(false)
        engine.stop()
        exitProcess(0)
    }

    override fun destroy() {
        DebugLog.i(TAG, "HiLightDaemonService destroying...")
        geminiWatcher.setEnabled(false)
        engine.stop()
        exitProcess(0)
    }

    companion object {
        private const val TAG = "HiLightDaemonService"
        private const val FREEZER_CHECK_MINUTES = 5L

        /** The process is named `<applicationId>:<suffix>`, by Shizuku or by [DaemonMain]. */
        const val PROCESS_SUFFIX = "hilight_daemon"
    }
}

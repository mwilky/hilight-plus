package com.mwilky.hilight.plus.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mwilky.hilight.plus.AppNotificationRule
import com.mwilky.hilight.plus.AutomationIntents
import com.mwilky.hilight.plus.BatterySettings
import com.mwilky.hilight.plus.BuiltInStyle
import com.mwilky.hilight.plus.CameraLightSettings
import com.mwilky.hilight.plus.ContactRule
import com.mwilky.hilight.plus.DEFAULT_SETTINGS_SNAPSHOT
import com.mwilky.hilight.plus.DaemonBridge
import com.mwilky.hilight.plus.DndIndicatorSettings
import com.mwilky.hilight.plus.GeminiSettings
import com.mwilky.hilight.plus.Licensing
import com.mwilky.hilight.plus.LightController
import com.mwilky.hilight.plus.MessageContactRule
import com.mwilky.hilight.plus.MultiAlertMode
import com.mwilky.hilight.plus.NativeHiLightDetector
import com.mwilky.hilight.plus.PatternMode
import com.mwilky.hilight.plus.PauseState
import com.mwilky.hilight.plus.QuietHoursRepeat
import com.mwilky.hilight.plus.QuietWindow
import com.mwilky.hilight.plus.RuleSort
import com.mwilky.hilight.plus.RuleStyle
import com.mwilky.hilight.plus.SeenChannel
import com.mwilky.hilight.plus.SeenChannels
import com.mwilky.hilight.plus.SettingsSnapshot
import com.mwilky.hilight.plus.SplitAnimation
import com.mwilky.hilight.plus.SplitLook
import com.mwilky.hilight.plus.StockHiLightState
import com.mwilky.hilight.plus.TextNotificationRule
import com.mwilky.hilight.plus.core.DeviceOrientationDetector
import com.mwilky.hilight.plus.core.LightChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val controller = LightController.get(application)
    private val store = controller.store
    private val channels = SeenChannels.get(application)

    val uiState: StateFlow<SettingsSnapshot> = store.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_SETTINGS_SNAPSHOT)

    /** The pause in force, or null; turns null by itself when it runs out. */
    val pause: StateFlow<PauseState?> = store.activePause
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val connectionState: StateFlow<DaemonBridge.State> get() = controller.daemon.state
    val connectionMethod: StateFlow<DaemonBridge.Method> get() = controller.daemon.method
    val connectionError: StateFlow<String?> get() = controller.daemon.lastError
    val pairingLost: StateFlow<Boolean> get() = controller.daemon.pairingLost
    val licenseStatus: StateFlow<Licensing.Status> get() = controller.licensing.status
    val stockState: StateFlow<StockHiLightState> get() = NativeHiLightDetector.state
    val motionStalled: StateFlow<Boolean> get() = DeviceOrientationDetector.motionStalled

    fun purchase(activity: Activity) = controller.licensing.purchase(activity)
    fun disconnectDaemon() = controller.daemon.unbind()
    fun connectDaemon() = controller.daemon.connectManually()
    fun requestShizukuPermission() = controller.daemon.requestPermission()
    fun openShizukuApp(context: Context) = controller.daemon.openShizukuApp(context)
    fun restartApp(context: Context) = controller.daemon.restartApp(context)

    fun testPattern(pattern: PatternMode, color: Long, durationMs: Long, brightness: Float, speed: Float) =
        controller.testPattern(pattern, color, durationMs, brightness, speed)

    fun testSplit(colors: LongArray, animation: SplitAnimation, look: SplitLook, speed: Float, durationMs: Long) =
        controller.testSplit(colors, animation, look, speed, durationMs)

    fun cancelTestPattern() = controller.cancelTestPattern()

    fun endPause() = launch { store.endPause() }

    fun setCallLightsEnabled(enabled: Boolean) = launch { store.setCallLightsEnabled(enabled) }
    fun setOtherContactsEnabled(enabled: Boolean) = launch { store.setOtherContactsEnabled(enabled) }
    fun setFavouriteCallsEnabled(enabled: Boolean) = launch { store.setFavouriteCallsEnabled(enabled) }
    fun setUnknownNumbersEnabled(enabled: Boolean) = launch { store.setUnknownNumbersEnabled(enabled) }
    fun setMissedCallsEnabled(enabled: Boolean) = launch { store.setMissedCallsEnabled(enabled) }
    fun setInCallEnabled(enabled: Boolean) = launch { store.setInCallEnabled(enabled) }
    fun setNotificationsEnabled(enabled: Boolean) = launch { store.setNotificationsEnabled(enabled) }
    fun setNotificationDurationSeconds(seconds: Int) = launch { store.setNotificationDurationSeconds(seconds) }
    fun setMultiAlertMode(mode: MultiAlertMode) = launch { store.setMultiAlertMode(mode) }
    fun setSplitAnimation(animation: SplitAnimation) = launch { store.setSplitAnimation(animation) }
    fun setSplitLook(look: SplitLook) = launch { store.setSplitLook(look) }
    fun setSplitSpeed(speed: Float) = launch { store.setSplitSpeed(speed) }
    fun setSplitAnnounceNew(enabled: Boolean) = launch { store.setSplitAnnounceNew(enabled) }
    fun setDefaultNotifEnabled(enabled: Boolean) = launch { store.setDefaultNotifEnabled(enabled) }
    fun setFavouriteNotifEnabled(enabled: Boolean) = launch { store.setFavouriteNotifEnabled(enabled) }
    fun setBattery(settings: BatterySettings) = launch { store.setBattery(settings) }
    fun setGemini(settings: GeminiSettings) = launch { store.setGemini(settings) }
    fun setDndIndicator(settings: DndIndicatorSettings) = launch { store.setDndIndicator(settings) }
    fun setCameraLight(settings: CameraLightSettings) = launch { store.setCameraLight(settings) }

    fun setOnlyWhenFaceDown(enabled: Boolean) = launch { store.setOnlyWhenFaceDown(enabled) }
    fun setSuppressDuringDnd(enabled: Boolean) = launch { store.setSuppressDuringDnd(enabled) }
    fun setPocketMode(enabled: Boolean) = launch { store.setPocketMode(enabled) }
    fun setCameraHold(enabled: Boolean) = launch { store.setCameraHold(enabled) }
    fun setAutomationIntentsEnabled(enabled: Boolean) = launch { store.setAutomationIntentsEnabled(enabled) }

    fun sendTestAutomationIntent() {
        val app = getApplication<Application>()
        app.sendBroadcast(
            Intent(AutomationIntents.ACTION_TRIGGER_LIGHT).apply {
                setPackage(app.packageName)
                putExtra(AutomationIntents.EXTRA_PATTERN, PatternMode.COMET.id)
                putExtra(AutomationIntents.EXTRA_COLOR, "#FF6D00")
                putExtra(AutomationIntents.EXTRA_DURATION_SEC, 5)
                putExtra(AutomationIntents.EXTRA_RESPECT_CONDITIONS, false)
            }
        )
    }
    fun setChannelOrder(order: List<LightChannel>) = launch { store.setChannelOrder(order) }
    fun setQuietHoursEnabled(enabled: Boolean) = launch { store.setQuietHoursEnabled(enabled) }
    fun setQuietHoursWindow(startMinutes: Int, endMinutes: Int) = launch { store.setQuietHoursWindow(startMinutes, endMinutes) }
    fun setQuietHoursRepeat(repeat: QuietHoursRepeat) = launch { store.setQuietHoursRepeat(repeat) }
    fun setQuietHoursWeekend(startMinutes: Int, endMinutes: Int) = launch { store.setQuietHoursWeekend(startMinutes, endMinutes) }
    fun setQuietHoursDay(day: DayOfWeek, window: QuietWindow) = launch { store.setQuietHoursDay(day, window) }

    fun saveContactRule(rule: ContactRule) = launch { store.saveContactRule(rule) }
    fun deleteContactRule(ruleId: String) = launch { store.deleteContactRule(ruleId) }
    fun saveMessageContactRule(rule: MessageContactRule) = launch { store.saveMessageContactRule(rule) }
    fun deleteMessageContactRule(ruleId: String) = launch { store.deleteMessageContactRule(ruleId) }
    fun saveAppRule(rule: AppNotificationRule) = launch { store.saveAppRule(rule) }
    fun seenChannels(packageName: String): Flow<List<SeenChannel>> = channels.channels(packageName)
    fun deleteAppRule(packageName: String) = launch { store.deleteAppRule(packageName) }
    fun saveTextRule(rule: TextNotificationRule) = launch { store.saveTextRule(rule) }
    fun deleteTextRule(ruleId: String) = launch { store.deleteTextRule(ruleId) }
    fun setCallRuleSort(sort: RuleSort) = launch { store.setCallRuleSort(sort) }
    fun setMessageRuleSort(sort: RuleSort) = launch { store.setMessageRuleSort(sort) }
    fun setAppRuleSort(sort: RuleSort) = launch { store.setAppRuleSort(sort) }

    fun setBuiltInStyle(target: BuiltInStyle, style: RuleStyle) = launch {
        store.setBuiltInStyle(target, style)
    }

    fun setDefaultNotifStyle(style: RuleStyle, autoColor: Boolean) = launch {
        store.setDefaultNotifStyle(style, autoColor)
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

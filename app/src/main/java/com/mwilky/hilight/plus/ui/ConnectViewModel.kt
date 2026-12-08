package com.mwilky.hilight.plus.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mwilky.hilight.plus.DaemonBridge
import com.mwilky.hilight.plus.Licensing
import com.mwilky.hilight.plus.LightController
import com.mwilky.hilight.plus.NativeHiLightDetector
import com.mwilky.hilight.plus.ReviewPrompt
import com.mwilky.hilight.plus.StockHiLightState
import com.mwilky.hilight.plus.adb.ConnectSetup
import com.mwilky.hilight.plus.adb.SetupState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shared ViewModel for [ConnectScreen], [ConnectStep], and [OnboardingScreen], owning the
 * wireless-ADB setup session, daemon connection state, and onboarding/licensing status.
 */
class ConnectViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val controller = LightController.get(application)
    private val setup = ConnectSetup.get(application)

    val setupState: StateFlow<SetupState> get() = setup.state
    val connectionState: StateFlow<DaemonBridge.State> get() = controller.daemon.state
    val connectionMethod: StateFlow<DaemonBridge.Method> get() = controller.daemon.method
    val connectionError: StateFlow<String?> get() = controller.daemon.lastError
    val pairingLost: StateFlow<Boolean> get() = controller.daemon.pairingLost
    val paired: StateFlow<Boolean> get() = controller.daemon.wireless.paired
    val licenseStatus: StateFlow<Licensing.Status> get() = controller.licensing.status
    val stockState: StateFlow<StockHiLightState> get() = NativeHiLightDetector.state

    private val _adbTimeoutDisabled = MutableStateFlow(true)
    val adbTimeoutDisabled: StateFlow<Boolean> = _adbTimeoutDisabled.asStateFlow()

    fun refreshAdbTimeout() {
        viewModelScope.launch {
            _adbTimeoutDisabled.value = withContext(Dispatchers.IO) {
                readAdbTimeoutDisabled(app, controller.daemon)
            }
        }
    }

    fun isShizukuInstalled(): Boolean = controller.daemon.isShizukuInstalled()

    fun startSetup() = setup.start()
    fun stopSetup() = setup.stop()
    fun updateSetup() = setup.update()
    fun allowDiscovery(allowed: Boolean) = setup.allowDiscovery(allowed)
    fun submitCode(code: String) = setup.submitCode(code)
    fun retrySetup() = setup.retry()

    fun disconnectDaemon() = controller.daemon.unbind()
    fun connectDaemon() = controller.daemon.connectManually()
    fun requestShizukuPermission() = controller.daemon.requestPermission()
    fun openShizukuApp(context: Context) = controller.daemon.openShizukuApp(context)
    fun openShizukuAppInfo(context: Context) = controller.daemon.openShizukuAppInfo(context)
    fun restartApp(context: Context) = controller.daemon.restartApp(context)
    fun purchase(activity: Activity) = controller.licensing.purchase(activity)
}

/** Root navigation / onboarding ViewModel for [MainActivity] and [MainAppNavigation]. */
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val controller = LightController.get(application)

    val isOnboardingCompleted: Flow<Boolean> get() = controller.store.isOnboardingCompleted
    val isConnectPromptShown: Flow<Boolean> get() = controller.store.isConnectPromptShown
    val purchaseCompleted: SharedFlow<Unit> get() = controller.licensing.purchaseCompleted

    fun isPaired(): Boolean = controller.daemon.wireless.isPaired()

    fun completeOnboarding() {
        viewModelScope.launch {
            // Set up with this version, so the switch-over prompt isn't for them.
            controller.store.setConnectPromptShown()
            controller.store.setOnboardingCompleted(true)
        }
    }

    fun markConnectPromptShown() {
        viewModelScope.launch { controller.store.setConnectPromptShown() }
    }

    suspend fun maybeAskReview(activity: Activity, afterPurchase: Boolean = false) {
        ReviewPrompt.maybeAsk(activity, controller, afterPurchase = afterPurchase)
    }
}

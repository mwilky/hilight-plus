package com.mwilky.hilight.plus.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mwilky.hilight.plus.DaemonBridge
import com.mwilky.hilight.plus.DebugLog
import com.mwilky.hilight.plus.DebugLogStore
import com.mwilky.hilight.plus.DebugReport
import com.mwilky.hilight.plus.GeminiSettings
import com.mwilky.hilight.plus.Licensing
import com.mwilky.hilight.plus.LightController
import com.mwilky.hilight.plus.NativeHiLightDetector
import com.mwilky.hilight.plus.StockHiLightState
import com.mwilky.hilight.plus.adb.DevSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AboutViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val controller = LightController.get(application)

    val stockState: StateFlow<StockHiLightState> get() = NativeHiLightDetector.state
    val gemini: StateFlow<GeminiSettings> = controller.store.gemini
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GeminiSettings())
    val connectionState: StateFlow<DaemonBridge.State> get() = controller.daemon.state
    val connectionMethod: StateFlow<DaemonBridge.Method> get() = controller.daemon.method
    val connectionError: StateFlow<String?> get() = controller.daemon.lastError
    val licenseStatus: StateFlow<Licensing.Status> get() = controller.licensing.status
    val logLines: StateFlow<List<DebugLogStore.Line>> get() = controller.debugLog.lines

    private val _adbTimeoutDisabled = MutableStateFlow(true)
    val adbTimeoutDisabled: StateFlow<Boolean> = _adbTimeoutDisabled.asStateFlow()

    private val _isSharingLog = MutableStateFlow(false)
    val isSharingLog: StateFlow<Boolean> = _isSharingLog.asStateFlow()

    fun refreshAdbTimeout() {
        viewModelScope.launch {
            _adbTimeoutDisabled.value = withContext(Dispatchers.IO) {
                readAdbTimeoutDisabled(app, controller.daemon)
            }
        }
    }

    fun disconnectDaemon() = controller.daemon.unbind()
    fun connectDaemon() = controller.daemon.connectManually()
    fun requestShizukuPermission() = controller.daemon.requestPermission()
    fun openShizukuApp(context: Context) = controller.daemon.openShizukuApp(context)
    fun restartApp(context: Context) = controller.daemon.restartApp(context)
    fun requestReset() = controller.daemon.requestReset()
    fun clearLog() = controller.debugLog.clear()
    fun purchase(activity: Activity) = controller.licensing.purchase(activity)

    fun testSingleLed(index: Int, durationMs: Long) = controller.testSingleLed(index, durationMs)
    fun cancelTestPattern() = controller.cancelTestPattern()

    fun exportBackup(uri: Uri, onComplete: (Boolean) -> Unit) {
        viewModelScope.launch {
            val saved = try {
                withContext(NonCancellable) {
                    val backup = controller.store.exportBackup()
                    withContext(Dispatchers.IO) {
                        val stream = checkNotNull(app.contentResolver.openOutputStream(uri, "wt")) {
                            "Couldn't open output stream"
                        }
                        stream.bufferedWriter().use { it.write(backup) }
                    }
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                DebugLog.e(TAG, "Couldn't save the backup", t)
                false
            }
            onComplete(saved)
        }
    }

    fun restoreBackup(uri: Uri, onComplete: (Boolean) -> Unit) {
        viewModelScope.launch {
            val restored = try {
                withContext(NonCancellable) {
                    val backup = withContext(Dispatchers.IO) {
                        val stream = checkNotNull(app.contentResolver.openInputStream(uri)) {
                            "Couldn't open input stream"
                        }
                        stream.bufferedReader().use { it.readText() }
                    }
                    controller.store.restoreBackup(backup)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                DebugLog.e(TAG, "Couldn't read the backup", t)
                false
            }
            onComplete(restored)
        }
    }

    fun shareDebugLog(onIntent: (Intent) -> Unit, onFailure: () -> Unit) {
        if (_isSharingLog.value) return
        _isSharingLog.value = true
        viewModelScope.launch {
            try {
                onIntent(DebugReport.shareIntent(app, controller))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                DebugLog.e(TAG, "Couldn't share the debug log", t)
                onFailure()
            } finally {
                _isSharingLog.value = false
            }
        }
    }

    companion object {
        private const val TAG = "AboutViewModel"
    }
}

internal fun readAdbTimeoutDisabled(context: Context, daemon: DaemonBridge): Boolean {
    val raw = DevSettings.readAdbAllowedConnectionTime(context)
        .getOrElse { daemon.getGlobalString(DevSettings.ADB_ALLOWED_CONNECTION_TIME) }
    return DevSettings.isAdbAuthTimeoutDisabled(raw)
}

package com.mwilky.hilight.plus.telephony

import android.content.Context
import android.provider.ContactsContract
import com.mwilky.hilight.plus.AppStore
import com.mwilky.hilight.plus.DebugLog
import com.mwilky.hilight.plus.DndMode
import com.mwilky.hilight.plus.FaceDownMode
import com.mwilky.hilight.plus.LightController
import com.mwilky.hilight.plus.PatternMode
import com.mwilky.hilight.plus.QuietHoursMode
import com.mwilky.hilight.plus.SettingsSnapshot
import com.mwilky.hilight.plus.core.DeviceOrientationDetector
import com.mwilky.hilight.plus.core.PocketDetector
import com.mwilky.hilight.plus.isFavouriteContactName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lights the ring for a ringing call and resolves the caller through four tiers:
 * - Specific enabled Contact Rule (highest priority)
 * - Favourite Contacts (starred in the address book), when enabled
 * - All Other Contacts (saved in address book, including a disabled custom rule)
 * - Unknown & Private Numbers (unsaved callers)
 *
 * Every call, cellular or app (WhatsApp, Teams, ...), arrives from the notification listener as
 * its ringing call-style notification, so no phone-state or call-log permission is needed. The
 * caller is the notification's display name: the dialer shows the contact name for saved
 * callers and the bare number (or "Unknown") otherwise. Events are serialized so a late
 * "ringing" can never restart lights after the call has ended.
 */
internal object IncomingCallProcessor {
    private val events = Channel<CallEvent>(Channel.UNLIMITED)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val settingsWatchStarted = AtomicBoolean(false)

    // The one call currently ringing, by notification key.
    private var ringingKey: String? = null
    private var ringingCallerName: String = ""
    private var ringTimeout: Job? = null
    // A removal of the ringing key that may yet be undone by a re-post; bumped to drop stale expiries.
    private var removalGrace: Job? = null
    private var removalGeneration = 0

    init {
        scope.launch {
            for (event in events) {
                try {
                    lock.withLock { handle(event) }
                } catch (t: Throwable) {
                    DebugLog.e(TAG, "Call event failed", t)
                }
            }
        }
    }

    /** A ringing call notification was posted (or re-posted) under [key]. */
    fun submitVoipRinging(appContext: Context, key: String, callerName: String) {
        ensureSettingsWatch(appContext)
        events.trySend(CallEvent.Ringing(appContext, key, callerName))
    }

    /** The notification under [key] is no longer a ringing call. */
    fun submitVoipEnded(appContext: Context, key: String) {
        events.trySend(CallEvent.Ended(appContext, key))
    }

    /**
     * The notification under [key] was removed. The dialer swaps its ringing notification out
     * this way (remove, then re-post the same key ~0.3s later) when the screen is off, so a
     * ringing call only ends if no re-post follows within [REMOVAL_GRACE_MS].
     */
    fun submitVoipRemoved(appContext: Context, key: String) {
        events.trySend(CallEvent.Removed(appContext, key))
    }

    /** A (re)started daemon is dark, so a call still ringing needs lighting again. */
    fun submitDaemonConnected(appContext: Context) {
        events.trySend(CallEvent.DaemonConnected(appContext))
    }

    /** The notification listener is gone, so no removal will ever end a ringing call. */
    fun submitListenerGone(appContext: Context) {
        events.trySend(CallEvent.ListenerGone(appContext))
    }

    /** Listener reconnected: a tracked call whose notification is gone has ended. */
    fun submitVoipShadeSync(appContext: Context, shadeKeys: Set<String>) {
        events.trySend(CallEvent.ShadeSync(appContext, shadeKeys))
    }

    private fun ensureSettingsWatch(appContext: Context) {
        if (!settingsWatchStarted.compareAndSet(false, true)) return
        scope.launch {
            AppStore.get(appContext).settingsFlow.collect {
                lock.withLock {
                    if (ringingKey != null) {
                        startResolvedCall(appContext, AppStore.get(appContext), LightController.get(appContext), ringingCallerName)
                    }
                }
            }
        }
    }

    private suspend fun handle(event: CallEvent) {
        val controller = LightController.get(event.appContext)
        val store = AppStore.get(event.appContext)
        when (event) {
            is CallEvent.Ringing -> {
                cancelRemovalGrace()
                if (event.key != ringingKey) {
                    DebugLog.i(TAG, "Call ringing (${DebugLog.redactKey(event.key)})")
                    startRingTimeout(event.appContext, event.key)
                }
                ringingKey = event.key
                ringingCallerName = event.callerName
                startResolvedCall(event.appContext, store, controller, event.callerName)
            }
            is CallEvent.Ended -> if (event.key == ringingKey) endCall(controller, "ended or answered")
            is CallEvent.Removed -> if (event.key == ringingKey) startRemovalGrace(event.appContext, event.key)
            is CallEvent.RemovalExpired -> if (event.key == ringingKey && event.generation == removalGeneration) {
                endCall(controller, "removed with no re-post")
            }
            is CallEvent.ShadeSync -> {
                val key = ringingKey
                if (key != null && key !in event.shadeKeys) endCall(controller, "gone after listener reconnect")
            }
            is CallEvent.TimedOut -> if (event.key == ringingKey) {
                DebugLog.w(TAG, "Call still ringing after ${MAX_RING_MS / 1000}s with no end seen")
                endCall(controller, "ring timed out")
            }
            is CallEvent.ListenerGone -> if (ringingKey != null) endCall(controller, "lost with the notification listener")
            is CallEvent.DaemonConnected -> if (ringingKey != null) {
                DebugLog.i(TAG, "Lights service connected -> relighting the ringing call")
                startResolvedCall(event.appContext, store, controller, ringingCallerName)
            }
        }
    }

    /**
     * Nothing rings for minutes: the network or app gives up well before this. A call whose end
     * was never seen (a re-post that didn't read as answered, a missed removal) still goes dark.
     */
    private fun startRingTimeout(appContext: Context, key: String) {
        ringTimeout?.cancel()
        ringTimeout = scope.launch {
            delay(MAX_RING_MS)
            events.trySend(CallEvent.TimedOut(appContext, key))
        }
    }

    private fun startRemovalGrace(appContext: Context, key: String) {
        DebugLog.d(TAG, "Ringing call notification removed, waiting ${REMOVAL_GRACE_MS}ms for a re-post")
        removalGrace?.cancel()
        val generation = ++removalGeneration
        removalGrace = scope.launch {
            delay(REMOVAL_GRACE_MS)
            events.trySend(CallEvent.RemovalExpired(appContext, key, generation))
        }
    }

    private fun cancelRemovalGrace() {
        removalGrace?.cancel()
        removalGrace = null
        removalGeneration++
    }

    private fun endCall(controller: LightController, reason: String) {
        DebugLog.i(TAG, "Call $reason, stopping call lights")
        ringTimeout?.cancel()
        ringTimeout = null
        cancelRemovalGrace()
        ringingKey = null
        ringingCallerName = ""
        stopCallLights(controller)
    }

    /**
     * A custom rule matches on the caller's display name; otherwise the address book decides
     * between All Other Contacts and Unknown.
     */
    private suspend fun startResolvedCall(
        context: Context,
        store: AppStore,
        controller: LightController,
        callerName: String
    ) {
        val snapshot = store.snapshot()
        if (!snapshot.isCallLightsEnabled) {
            DebugLog.d(TAG, "Call lights are disabled; keeping session but stopping lights")
            stopCallLights(controller)
            return
        }

        val name = callerName.takeIf { it.isNotBlank() }
        val isSaved = name != null && isSavedContactName(context, name)
        startForCaller(context, snapshot, controller, name, isSavedContact = isSaved)
    }

    private suspend fun startForCaller(
        context: Context,
        snapshot: SettingsSnapshot,
        controller: LightController,
        contactName: String?,
        isSavedContact: Boolean
    ) {
        val matchedRule = if (contactName != null) snapshot.findRuleForContactName(contactName) else null

        if (matchedRule != null && matchedRule.isEnabled) {
            DebugLog.i(TAG, "Matched custom rule ${matchedRule.id}: ${matchedRule.pattern}")
            startCallAlert(
                context,
                snapshot,
                controller,
                matchedRule.faceDownMode,
                matchedRule.dndMode,
                matchedRule.quietHoursMode,
                matchedRule.quietHoursStartMinutes,
                matchedRule.quietHoursEndMinutes,
                matchedRule.pattern,
                matchedRule.color,
                matchedRule.brightness,
                matchedRule.speed
            )
            return
        }

        if (isSavedContact && contactName != null && snapshot.isFavouriteCallsEnabled &&
            isFavouriteContactName(context, contactName)
        ) {
            DebugLog.i(TAG, "Caller is a favourite contact -> Favourite Contacts")
            startCallAlert(
                context,
                snapshot,
                controller,
                snapshot.favouriteCallsFaceDownMode,
                snapshot.favouriteCallsDndMode,
                snapshot.favouriteCallsQuietHoursMode,
                snapshot.favouriteCallsQuietHoursStartMinutes,
                snapshot.favouriteCallsQuietHoursEndMinutes,
                snapshot.favouriteCallsPattern,
                snapshot.favouriteCallsColor,
                snapshot.favouriteCallsBrightness,
                snapshot.favouriteCallsSpeed
            )
            return
        }

        if (isSavedContact) {
            if (matchedRule != null) {
                DebugLog.i(TAG, "Custom rule ${matchedRule.id} is disabled -> All Other Contacts")
            } else {
                DebugLog.i(TAG, "Caller is a saved contact (no custom rule) -> All Other Contacts")
            }
            triggerOtherContactsAlert(context, snapshot, controller)
        } else {
            DebugLog.i(TAG, "Caller is unsaved / not in contacts -> Unknown & Private Numbers")
            triggerUnknownAlert(context, snapshot, controller)
        }
    }

    private fun stopCallLights(controller: LightController) {
        DeviceOrientationDetector.releaseMonitoring(DeviceOrientationDetector.TOKEN_CALL)
        PocketDetector.release(PocketDetector.TOKEN_CALL)
        controller.stopIncomingCallAlert()
    }

    private suspend fun startCallAlert(
        context: Context,
        snapshot: SettingsSnapshot,
        controller: LightController,
        faceDownMode: FaceDownMode,
        dndMode: DndMode,
        quietHoursMode: QuietHoursMode,
        quietStartMinutes: Int?,
        quietEndMinutes: Int?,
        pattern: PatternMode,
        color: Long,
        brightness: Float,
        speed: Float
    ) {
        if (pattern == PatternMode.OFF) {
            DebugLog.i(TAG, "Matched call rule has pattern OFF -> stopping call lights")
            stopCallLights(controller)
            return
        }
        val requiresFaceDown = faceDownMode.requiresFaceDown(snapshot.isOnlyWhenFaceDown)
        val quietStartOverride = if (quietHoursMode == QuietHoursMode.SKIP) quietStartMinutes else null
        val quietEndOverride = if (quietHoursMode == QuietHoursMode.SKIP) quietEndMinutes else null
        if (requiresFaceDown) {
            DeviceOrientationDetector.retainMonitoring(context, DeviceOrientationDetector.TOKEN_CALL)
            controller.setDeviceFaceDown(DeviceOrientationDetector.isDeviceFaceDown(context))
        } else {
            DeviceOrientationDetector.releaseMonitoring(DeviceOrientationDetector.TOKEN_CALL)
        }
        PocketDetector.retain(context, PocketDetector.TOKEN_CALL)
        controller.startIncomingCallAlert(
            pattern = pattern,
            color = color,
            brightness = brightness,
            speed = speed,
            requiresFaceDown = requiresFaceDown,
            dndMode = dndMode,
            quietHoursMode = quietHoursMode,
            quietStartMinutes = quietStartOverride,
            quietEndMinutes = quietEndOverride
        )
    }

    private suspend fun triggerOtherContactsAlert(
        context: Context,
        snapshot: SettingsSnapshot,
        controller: LightController
    ) {
        if (snapshot.isOtherContactsEnabled) {
            val pattern = snapshot.otherContactsPattern
            val color = snapshot.otherContactsColor
            DebugLog.i(TAG, "Triggering Other Contacts lighting: $pattern, color=$color")
            startCallAlert(
                context,
                snapshot,
                controller,
                snapshot.otherContactsFaceDownMode,
                snapshot.otherContactsDndMode,
                snapshot.otherContactsQuietHoursMode,
                snapshot.otherContactsQuietHoursStartMinutes,
                snapshot.otherContactsQuietHoursEndMinutes,
                pattern,
                color,
                snapshot.otherContactsBrightness,
                snapshot.otherContactsSpeed
            )
        } else {
            DebugLog.i(TAG, "Other Contacts lights are disabled")
            stopCallLights(controller)
        }
    }

    private suspend fun triggerUnknownAlert(
        context: Context,
        snapshot: SettingsSnapshot,
        controller: LightController
    ) {
        if (snapshot.isUnknownNumbersEnabled) {
            val pattern = snapshot.unknownNumbersPattern
            val color = snapshot.unknownNumbersColor
            DebugLog.i(TAG, "Triggering Unknown/Private lighting: $pattern, color=$color")
            startCallAlert(
                context,
                snapshot,
                controller,
                snapshot.unknownNumbersFaceDownMode,
                snapshot.unknownNumbersDndMode,
                snapshot.unknownNumbersQuietHoursMode,
                snapshot.unknownNumbersQuietHoursStartMinutes,
                snapshot.unknownNumbersQuietHoursEndMinutes,
                pattern,
                color,
                snapshot.unknownNumbersBrightness,
                snapshot.unknownNumbersSpeed
            )
        } else {
            DebugLog.i(TAG, "Unknown/Private lights are disabled")
            stopCallLights(controller)
        }
    }

    private fun isSavedContactName(context: Context, displayName: String): Boolean {
        return runCatching {
            context.contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts._ID),
                "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} = ? COLLATE NOCASE",
                arrayOf(displayName.trim()),
                null
            )?.use { it.moveToFirst() }
        }.getOrNull() == true
    }

    private sealed interface CallEvent {
        val appContext: Context

        data class Ringing(override val appContext: Context, val key: String, val callerName: String) : CallEvent
        data class Ended(override val appContext: Context, val key: String) : CallEvent
        data class Removed(override val appContext: Context, val key: String) : CallEvent
        data class RemovalExpired(override val appContext: Context, val key: String, val generation: Int) : CallEvent
        data class ShadeSync(override val appContext: Context, val shadeKeys: Set<String>) : CallEvent
        data class TimedOut(override val appContext: Context, val key: String) : CallEvent
        data class ListenerGone(override val appContext: Context) : CallEvent
        data class DaemonConnected(override val appContext: Context) : CallEvent
    }

    private const val TAG = "IncomingCallProcessor"
    private const val MAX_RING_MS = 3 * 60_000L
    private const val REMOVAL_GRACE_MS = 1_000L
}

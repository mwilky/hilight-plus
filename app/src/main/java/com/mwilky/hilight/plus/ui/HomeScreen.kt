@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.mwilky.hilight.plus.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.activity.compose.LocalActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mwilky.hilight.plus.AppLightFor
import com.mwilky.hilight.plus.AppNotificationRule
import com.mwilky.hilight.plus.BatterySettings
import com.mwilky.hilight.plus.BuiltInStyle
import com.mwilky.hilight.plus.CameraLightSettings
import com.mwilky.hilight.plus.GeminiSettings
import com.mwilky.hilight.plus.GeminiState
import com.mwilky.hilight.plus.ContactRule
import com.mwilky.hilight.plus.DEFAULT_SETTINGS_SNAPSHOT
import com.mwilky.hilight.plus.DndIndicatorSettings
import com.mwilky.hilight.plus.DndMode
import com.mwilky.hilight.plus.LightController
import com.mwilky.hilight.plus.Licensing
import com.mwilky.hilight.plus.MessageContactRule
import com.mwilky.hilight.plus.MultiAlertMode
import com.mwilky.hilight.plus.NativeHiLightDetector
import com.mwilky.hilight.plus.PauseActivity
import com.mwilky.hilight.plus.PauseFeature
import com.mwilky.hilight.plus.PauseState
import com.mwilky.hilight.plus.enabledPauseFeatures
import com.mwilky.hilight.plus.PatternMode
import com.mwilky.hilight.plus.R
import com.mwilky.hilight.plus.RuleSort
import com.mwilky.hilight.plus.RuleStyle
import com.mwilky.hilight.plus.SettingsSnapshot
import com.mwilky.hilight.plus.DaemonBridge
import com.mwilky.hilight.plus.SplitAnimation
import com.mwilky.hilight.plus.SplitLook
import com.mwilky.hilight.plus.StockHiLightState
import com.mwilky.hilight.plus.TextMatch
import com.mwilky.hilight.plus.TextMatchField
import com.mwilky.hilight.plus.TextMatchType
import com.mwilky.hilight.plus.TextNotificationRule
import com.mwilky.hilight.plus.core.DeviceOrientationDetector
import com.mwilky.hilight.plus.core.PatternRenderer
import com.mwilky.hilight.plus.ui.diagnostics.MotionStalledCard
import com.mwilky.hilight.plus.ui.diagnostics.PairingLostCard
import com.mwilky.hilight.plus.ui.diagnostics.PermissionState
import com.mwilky.hilight.plus.ui.diagnostics.rememberCallPermissionLauncher
import com.mwilky.hilight.plus.ui.diagnostics.rememberPermissionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

/**
 * Home screen: Calls and Notifications pages behind a connected toggle group + pager.
 * Each page has a hero toggle, diagnostics shown only when something needs attention,
 * and a flat segmented list of rules.
 */
@Composable
fun HomeScreen(
    controller: LightController,
    onSetUpConnection: () -> Unit,
    viewModel: HomeViewModel = viewModel()
) {
    val context = LocalContext.current
    val renderer = remember { PatternRenderer() }

    val stockState by NativeHiLightDetector.state.collectAsStateWithLifecycle()
    val connectionState by controller.daemon.state.collectAsStateWithLifecycle()
    val connectionMethod by controller.daemon.method.collectAsStateWithLifecycle()
    val connectionError by controller.daemon.lastError.collectAsStateWithLifecycle()
    val pairingLost by controller.daemon.pairingLost.collectAsStateWithLifecycle()
    val motionStalled by DeviceOrientationDetector.motionStalled.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pause by viewModel.pause.collectAsStateWithLifecycle()
    val licenseStatus by controller.licensing.status.collectAsStateWithLifecycle()
    val activity = LocalActivity.current

    val permissionState = rememberPermissionState()
    val requestCallPermissions = rememberCallPermissionLauncher(permissionState)

    var editingTarget by rememberSaveable(stateSaver = EditingTargetSaver) {
        mutableStateOf<EditingTarget?>(null)
    }
    var isPickingApp by rememberSaveable { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    // Pick Contact for Call
    val callContactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { contactUri: Uri? ->
        if (contactUri != null) {
            scope.launch {
                val contactName = withContext(Dispatchers.IO) { resolveContactName(context, contactUri) }
                if (contactName != null) {
                    val rule = state.contactRules.firstOrNull {
                        it.name.equals(contactName, ignoreCase = true)
                    } ?: ContactRule(
                        id = UUID.randomUUID().toString(),
                        name = contactName,
                        color = 0xFFEA4335,
                        pattern = PatternMode.PULSE
                    )
                    editingTarget = EditingTarget.CallContact(rule)
                }
            }
        }
    }

    // Pick Contact for Message
    val msgContactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { contactUri: Uri? ->
        if (contactUri != null) {
            scope.launch {
                val contactName = withContext(Dispatchers.IO) { resolveContactName(context, contactUri) }
                if (contactName != null) {
                    val rule = state.messageContactRules.firstOrNull {
                        it.name.equals(contactName, ignoreCase = true)
                    } ?: MessageContactRule(
                        id = UUID.randomUUID().toString(),
                        name = contactName,
                        color = 0xFF00E5FF,
                        pattern = PatternMode.PULSE
                    )
                    editingTarget = EditingTarget.MessageContact(rule)
                }
            }
        }
    }

    fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }

    fun openNotifSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }

    HomeContent(
        connectionState = connectionState,
        connectionMethod = connectionMethod,
        connectionError = connectionError,
        licenseStatus = licenseStatus,
        onBuy = { activity?.let { controller.licensing.purchase(it) } },
        onPauseConnection = { controller.daemon.unbind() },
        onResumeConnection = { controller.daemon.connectManually() },
        onRequestShizukuPermission = { controller.daemon.requestPermission() },
        onOpenShizukuApp = { controller.daemon.openShizukuApp(context) },
        onRestartApp = { controller.daemon.restartApp(context) },
        onSetUpConnection = onSetUpConnection,
        pairingLost = pairingLost,
        motionStalled = motionStalled,
        stockState = stockState,
        onOpenStockSettings = { NativeHiLightDetector.openHiLightSettings(context) },
        permissionState = permissionState,
        onRequestPhonePerms = requestCallPermissions,
        onOpenAppSettings = { openAppSettings() },
        onOpenNotifSettings = { openNotifSettings() },
        state = state,
        pause = pause,
        onResumePause = viewModel::endPause,
        onChangePause = { context.startActivity(PauseActivity.intent(context)) },
        onToggleCallLights = viewModel::setCallLightsEnabled,
        onToggleFavouriteCalls = viewModel::setFavouriteCallsEnabled,
        onEditFavouriteCalls = { editingTarget = EditingTarget.BuiltIn(BuiltInStyle.FAVOURITE_CALLS) },
        onToggleOtherContacts = viewModel::setOtherContactsEnabled,
        onEditOtherContacts = { editingTarget = EditingTarget.BuiltIn(BuiltInStyle.OTHER_CONTACTS) },
        onToggleUnknownNumbers = viewModel::setUnknownNumbersEnabled,
        onEditUnknownNumbers = { editingTarget = EditingTarget.BuiltIn(BuiltInStyle.UNKNOWN_NUMBERS) },
        onToggleMissedCalls = viewModel::setMissedCallsEnabled,
        onEditMissedCalls = { editingTarget = EditingTarget.BuiltIn(BuiltInStyle.MISSED_CALLS) },
        onToggleInCall = viewModel::setInCallEnabled,
        onEditInCall = { editingTarget = EditingTarget.BuiltIn(BuiltInStyle.IN_CALL) },
        onToggleCallContactRule = { rule, isEnabled ->
            viewModel.saveContactRule(rule.copy(isEnabled = isEnabled))
        },
        onEditCallContactRule = { rule -> editingTarget = EditingTarget.CallContact(rule) },
        onDeleteCallContactRule = viewModel::deleteContactRule,
        onChangeCallRuleSort = viewModel::setCallRuleSort,
        onAddCallContact = { callContactPickerLauncher.launch(null) },
        onToggleNotifs = viewModel::setNotificationsEnabled,
        onChangeDuration = viewModel::setNotificationDurationSeconds,
        onChangeMultiAlertMode = viewModel::setMultiAlertMode,
        onChangeSplitAnimation = viewModel::setSplitAnimation,
        onChangeSplitLook = viewModel::setSplitLook,
        onChangeSplitSpeed = viewModel::setSplitSpeed,
        onChangeSplitAnnounceNew = viewModel::setSplitAnnounceNew,
        onTestSplit = controller::testSplit,
        onCancelLedTest = controller::cancelTestPattern,
        onToggleFavouriteNotif = viewModel::setFavouriteNotifEnabled,
        onEditFavouriteNotif = { editingTarget = EditingTarget.BuiltIn(BuiltInStyle.FAVOURITE_NOTIF) },
        onToggleDefaultNotif = viewModel::setDefaultNotifEnabled,
        onEditDefaultNotif = { editingTarget = EditingTarget.BuiltIn(BuiltInStyle.DEFAULT_NOTIF) },
        onToggleMessageRule = { rule, isEnabled ->
            viewModel.saveMessageContactRule(rule.copy(isEnabled = isEnabled))
        },
        onEditMessageRule = { rule -> editingTarget = EditingTarget.MessageContact(rule) },
        onDeleteMessageRule = viewModel::deleteMessageContactRule,
        onChangeMessageRuleSort = viewModel::setMessageRuleSort,
        onAddMessageContact = { msgContactPickerLauncher.launch(null) },
        onToggleAppRule = { rule, isEnabled ->
            viewModel.saveAppRule(rule.copy(isEnabled = isEnabled))
        },
        onEditAppRule = { rule -> editingTarget = EditingTarget.AppRule(rule) },
        onDeleteAppRule = viewModel::deleteAppRule,
        onChangeAppRuleSort = viewModel::setAppRuleSort,
        onAddApp = { isPickingApp = true },
        onToggleTextRule = { rule, isEnabled ->
            viewModel.saveTextRule(rule.copy(isEnabled = isEnabled))
        },
        onEditTextRule = { rule -> editingTarget = EditingTarget.TextRule(rule) },
        onDeleteTextRule = viewModel::deleteTextRule,
        onAddTextRule = {
            editingTarget = EditingTarget.TextRule(
                TextNotificationRule(id = UUID.randomUUID().toString(), match = TextMatch())
            )
        },
        onBatteryChange = viewModel::setBattery,
        renderer = renderer,
        onGeminiChange = viewModel::setGemini,
        onEditGeminiState = { editingTarget = EditingTarget.Gemini(it) },
        onDndChange = viewModel::setDndIndicator,
        onEditDndIndicator = { editingTarget = EditingTarget.DndIndicator },
        onCameraChange = viewModel::setCameraLight,
        onEditCameraLight = { editingTarget = EditingTarget.CameraLight }
    )

    // App Picker Dialog (Android 11+ compliant launcher query + icons)
    if (isPickingApp) {
        AppPickerDialog(
            context = context,
            alreadyAdded = state.appRules.map { it.packageName }.toSet(),
            onDismiss = { isPickingApp = false },
            onAppSelected = { pkg, name ->
                isPickingApp = false
                scope.launch {
                    val autoColor = withContext(Dispatchers.IO) {
                        com.mwilky.hilight.plus.core.AppIconColorExtractor.extractColorForPackage(context, pkg)
                    }
                    editingTarget = EditingTarget.AppRule(
                        AppNotificationRule(
                            packageName = pkg,
                            appName = name,
                            color = autoColor,
                            pattern = PatternMode.PULSE,
                            isAutoColor = true
                        )
                    )
                }
            }
        )
    }

    editingTarget?.let { target ->
        HomeRuleEditorDialog(
            target = target,
            state = state,
            viewModel = viewModel,
            renderer = renderer,
            isConnected = connectionState == DaemonBridge.State.CONNECTED,
            onTestPattern = controller::testPattern,
            onCancelTestPattern = controller::cancelTestPattern,
            onDismiss = { editingTarget = null }
        )
    }
}

private sealed interface EditingTarget {
    data object CameraLight : EditingTarget
    data object DndIndicator : EditingTarget
    data class Gemini(val state: GeminiState) : EditingTarget
    data class CallContact(val rule: ContactRule) : EditingTarget
    data class BuiltIn(val style: BuiltInStyle) : EditingTarget
    data class MessageContact(val rule: MessageContactRule) : EditingTarget
    data class AppRule(val rule: AppNotificationRule) : EditingTarget
    data class TextRule(val rule: TextNotificationRule) : EditingTarget
}

private val EditingTargetSaver: Saver<EditingTarget?, Any> = listSaver(
    save = { target ->
        when (target) {
            null -> emptyList()
            EditingTarget.CameraLight -> listOf("camera")
            EditingTarget.DndIndicator -> listOf("dnd")
            is EditingTarget.Gemini -> listOf("gemini", target.state.name)
            is EditingTarget.CallContact -> listOf("call", target.rule.toJson().toString())
            is EditingTarget.BuiltIn -> listOf("builtin", target.style.name)
            is EditingTarget.MessageContact -> listOf("msg", target.rule.toJson().toString())
            is EditingTarget.AppRule -> listOf("app", target.rule.toJson().toString())
            is EditingTarget.TextRule -> listOf("text", target.rule.toJson().toString())
        }
    },
    restore = { list ->
        if (list.isEmpty()) null
        else runCatching {
            when (list[0]) {
                "camera" -> EditingTarget.CameraLight
                "dnd" -> EditingTarget.DndIndicator
                "gemini" -> EditingTarget.Gemini(GeminiState.valueOf(list[1]))
                "call" -> EditingTarget.CallContact(ContactRule.fromJson(JSONObject(list[1])))
                "builtin" -> EditingTarget.BuiltIn(BuiltInStyle.valueOf(list[1]))
                "msg" -> EditingTarget.MessageContact(MessageContactRule.fromJson(JSONObject(list[1])))
                "app" -> EditingTarget.AppRule(AppNotificationRule.fromJson(JSONObject(list[1])))
                "text" -> EditingTarget.TextRule(TextNotificationRule.fromJson(JSONObject(list[1])))
                else -> null
            }
        }.getOrNull()
    }
)

private fun SettingsSnapshot.styleFor(target: BuiltInStyle): RuleStyle = when (target) {
    BuiltInStyle.OTHER_CONTACTS -> RuleStyle(
        otherContactsPattern, otherContactsColor, otherContactsFaceDownMode, otherContactsDndMode,
        otherContactsQuietHoursMode, otherContactsQuietHoursStartMinutes, otherContactsQuietHoursEndMinutes,
        otherContactsBrightness, otherContactsSpeed
    )
    BuiltInStyle.FAVOURITE_CALLS -> RuleStyle(
        favouriteCallsPattern, favouriteCallsColor, favouriteCallsFaceDownMode, favouriteCallsDndMode,
        favouriteCallsQuietHoursMode, favouriteCallsQuietHoursStartMinutes, favouriteCallsQuietHoursEndMinutes,
        favouriteCallsBrightness, favouriteCallsSpeed
    )
    BuiltInStyle.UNKNOWN_NUMBERS -> RuleStyle(
        unknownNumbersPattern, unknownNumbersColor, unknownNumbersFaceDownMode, unknownNumbersDndMode,
        unknownNumbersQuietHoursMode, unknownNumbersQuietHoursStartMinutes, unknownNumbersQuietHoursEndMinutes,
        unknownNumbersBrightness, unknownNumbersSpeed
    )
    BuiltInStyle.MISSED_CALLS -> RuleStyle(
        missedCallsPattern, missedCallsColor, missedCallsFaceDownMode, missedCallsDndMode,
        missedCallsQuietHoursMode, missedCallsQuietHoursStartMinutes, missedCallsQuietHoursEndMinutes,
        missedCallsBrightness, missedCallsSpeed
    )
    BuiltInStyle.IN_CALL -> RuleStyle(
        inCallPattern, inCallColor, inCallFaceDownMode, inCallDndMode,
        inCallQuietHoursMode, inCallQuietHoursStartMinutes, inCallQuietHoursEndMinutes,
        inCallBrightness, inCallSpeed
    )
    BuiltInStyle.DEFAULT_NOTIF -> RuleStyle(
        defaultNotifPattern, defaultNotifColor, defaultNotifFaceDownMode, defaultNotifDndMode,
        defaultNotifQuietHoursMode, defaultNotifQuietHoursStartMinutes, defaultNotifQuietHoursEndMinutes,
        defaultNotifBrightness, defaultNotifSpeed
    )
    BuiltInStyle.FAVOURITE_NOTIF -> RuleStyle(
        favouriteNotifPattern, favouriteNotifColor, favouriteNotifFaceDownMode, favouriteNotifDndMode,
        favouriteNotifQuietHoursMode, favouriteNotifQuietHoursStartMinutes, favouriteNotifQuietHoursEndMinutes,
        favouriteNotifBrightness, favouriteNotifSpeed
    )
}

private val BuiltInStyle.titleRes: Int
    get() = when (this) {
        BuiltInStyle.FAVOURITE_CALLS -> R.string.favourite_contacts_title
        BuiltInStyle.OTHER_CONTACTS -> R.string.calls_other_contacts_title
        BuiltInStyle.UNKNOWN_NUMBERS -> R.string.calls_unknown_numbers_title
        BuiltInStyle.MISSED_CALLS -> R.string.calls_missed_calls_title
        BuiltInStyle.IN_CALL -> R.string.calls_in_call_title
        BuiltInStyle.FAVOURITE_NOTIF -> R.string.favourite_contacts_title
        BuiltInStyle.DEFAULT_NOTIF -> R.string.notifs_default_title
    }

@Composable
private fun HomeRuleEditorDialog(
    target: EditingTarget,
    state: SettingsSnapshot,
    viewModel: HomeViewModel,
    renderer: PatternRenderer,
    isConnected: Boolean,
    onTestPattern: (PatternMode, Long, Float, Float, Long) -> Unit,
    onCancelTestPattern: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val title: String
    val style: RuleStyle
    var showWhenSection = true
    var showDndChoice = true
    var patternGroups = PatternGroup.DEFAULT
    var showAutoColorToggle = false
    var initialAutoColor = false
    var autoExtractedColor: Long? = null
    var channels: List<com.mwilky.hilight.plus.SeenChannel> = emptyList()
    var initialExcludedChannels: Set<String> = emptySet()
    var initialLightFor = AppLightFor.NOTIFICATIONS
    var initialTextMatch: TextMatch? = null
    val onSave: (RuleEditorResult) -> Unit

    when (target) {
        EditingTarget.CameraLight -> {
            val camera = state.cameraLight
            title = stringResource(R.string.dialog_configure_title, stringResource(R.string.camera_editor_title))
            style = RuleStyle(camera.pattern, camera.color, brightness = camera.brightness, speed = camera.speed)
            showWhenSection = false
            patternGroups = PatternGroup.CAMERA_LIGHT
            onSave = { result ->
                viewModel.setCameraLight(
                    camera.copy(
                        pattern = result.pattern,
                        color = result.color,
                        brightness = result.brightness,
                        speed = result.speed
                    )
                )
            }
        }
        EditingTarget.DndIndicator -> {
            val dnd = state.dndIndicator
            title = stringResource(R.string.dialog_configure_title, stringResource(R.string.dnd_editor_title))
            style = RuleStyle(
                dnd.pattern, dnd.color, dnd.faceDownMode, DndMode.INHERIT,
                dnd.quietHoursMode, dnd.quietHoursStartMinutes, dnd.quietHoursEndMinutes,
                dnd.brightness, dnd.speed
            )
            showDndChoice = false
            patternGroups = PatternGroup.DND_INDICATOR
            onSave = { result ->
                viewModel.setDndIndicator(
                    dnd.copy(
                        pattern = result.pattern,
                        color = result.color,
                        faceDownMode = result.faceDown,
                        quietHoursMode = result.quietHoursMode,
                        quietHoursStartMinutes = result.quietHoursStartMinutes,
                        quietHoursEndMinutes = result.quietHoursEndMinutes,
                        brightness = result.brightness,
                        speed = result.speed
                    )
                )
            }
        }
        is EditingTarget.Gemini -> {
            val look = state.gemini.look(target.state)
            title = stringResource(R.string.dialog_configure_title, stringResource(target.state.titleRes))
            style = RuleStyle(
                look.pattern, look.color, look.faceDownMode, look.dndMode,
                look.quietHoursMode, look.quietHoursStartMinutes, look.quietHoursEndMinutes,
                look.brightness, look.speed
            )
            onSave = { result ->
                viewModel.setGemini(
                    state.gemini.withLook(
                        target.state,
                        look.copy(
                            pattern = result.pattern,
                            color = result.color,
                            faceDownMode = result.faceDown,
                            dndMode = result.dndMode,
                            quietHoursMode = result.quietHoursMode,
                            quietHoursStartMinutes = result.quietHoursStartMinutes,
                            quietHoursEndMinutes = result.quietHoursEndMinutes,
                            brightness = result.brightness,
                            speed = result.speed
                        )
                    )
                )
            }
        }
        is EditingTarget.CallContact -> {
            val rule = target.rule
            title = stringResource(R.string.dialog_configure_title, rule.name)
            style = RuleStyle(
                rule.pattern, rule.color, rule.faceDownMode, rule.dndMode,
                rule.quietHoursMode, rule.quietHoursStartMinutes, rule.quietHoursEndMinutes,
                rule.brightness, rule.speed
            )
            onSave = { result ->
                viewModel.saveContactRule(
                    rule.copy(
                        pattern = result.pattern,
                        color = result.color,
                        faceDownMode = result.faceDown,
                        dndMode = result.dndMode,
                        quietHoursMode = result.quietHoursMode,
                        quietHoursStartMinutes = result.quietHoursStartMinutes,
                        quietHoursEndMinutes = result.quietHoursEndMinutes,
                        brightness = result.brightness,
                        speed = result.speed
                    )
                )
            }
        }
        is EditingTarget.BuiltIn -> {
            title = stringResource(target.style.titleRes)
            style = state.styleFor(target.style)
            val isDefaultNotif = target.style == BuiltInStyle.DEFAULT_NOTIF
            showAutoColorToggle = isDefaultNotif
            initialAutoColor = isDefaultNotif && state.isDefaultNotifAutoColor
            onSave = { result ->
                if (isDefaultNotif) {
                    viewModel.setDefaultNotifStyle(result.toRuleStyle(), result.autoColor)
                } else {
                    viewModel.setBuiltInStyle(target.style, result.toRuleStyle())
                }
            }
        }
        is EditingTarget.MessageContact -> {
            val rule = target.rule
            title = stringResource(R.string.dialog_configure_title, rule.name)
            style = RuleStyle(
                rule.pattern, rule.color, rule.faceDownMode, rule.dndMode,
                rule.quietHoursMode, rule.quietHoursStartMinutes, rule.quietHoursEndMinutes,
                rule.brightness, rule.speed
            )
            onSave = { result ->
                viewModel.saveMessageContactRule(
                    rule.copy(
                        pattern = result.pattern,
                        color = result.color,
                        faceDownMode = result.faceDown,
                        dndMode = result.dndMode,
                        quietHoursMode = result.quietHoursMode,
                        quietHoursStartMinutes = result.quietHoursStartMinutes,
                        quietHoursEndMinutes = result.quietHoursEndMinutes,
                        brightness = result.brightness,
                        speed = result.speed
                    )
                )
            }
        }
        is EditingTarget.AppRule -> {
            val rule = target.rule
            val extracted by produceState<Long?>(initialValue = null, rule.packageName) {
                value = withContext(Dispatchers.IO) {
                    com.mwilky.hilight.plus.core.AppIconColorExtractor.extractColorForPackage(context, rule.packageName)
                }
            }
            val seen by remember(rule.packageName) { viewModel.seenChannels(rule.packageName) }
                .collectAsStateWithLifecycle(emptyList())
            title = stringResource(R.string.dialog_configure_title, rule.appName)
            style = RuleStyle(
                rule.pattern, rule.color, rule.faceDownMode, rule.dndMode,
                rule.quietHoursMode, rule.quietHoursStartMinutes, rule.quietHoursEndMinutes,
                rule.brightness, rule.speed
            )
            showAutoColorToggle = true
            initialAutoColor = rule.isAutoColor
            autoExtractedColor = extracted
            channels = seen
            initialExcludedChannels = rule.excludedChannelIds
            initialLightFor = rule.lightFor
            onSave = { result ->
                viewModel.saveAppRule(
                    rule.copy(
                        pattern = result.pattern,
                        color = result.color,
                        faceDownMode = result.faceDown,
                        isAutoColor = result.autoColor,
                        dndMode = result.dndMode,
                        quietHoursMode = result.quietHoursMode,
                        quietHoursStartMinutes = result.quietHoursStartMinutes,
                        quietHoursEndMinutes = result.quietHoursEndMinutes,
                        brightness = result.brightness,
                        speed = result.speed,
                        excludedChannelIds = result.excludedChannelIds,
                        lightFor = result.lightFor
                    )
                )
            }
        }
        is EditingTarget.TextRule -> {
            val rule = target.rule
            val isNew = state.textRules.none { it.id == rule.id }
            title = if (isNew) {
                stringResource(R.string.text_rule_new_title)
            } else {
                stringResource(R.string.dialog_configure_title, stringResource(R.string.text_rule_name))
            }
            style = RuleStyle(
                rule.pattern, rule.color, rule.faceDownMode, rule.dndMode,
                rule.quietHoursMode, rule.quietHoursStartMinutes, rule.quietHoursEndMinutes,
                rule.brightness, rule.speed
            )
            initialTextMatch = rule.match
            onSave = { result ->
                viewModel.saveTextRule(
                    rule.copy(
                        match = result.textMatch ?: rule.match,
                        pattern = result.pattern,
                        color = result.color,
                        faceDownMode = result.faceDown,
                        dndMode = result.dndMode,
                        quietHoursMode = result.quietHoursMode,
                        quietHoursStartMinutes = result.quietHoursStartMinutes,
                        quietHoursEndMinutes = result.quietHoursEndMinutes,
                        brightness = result.brightness,
                        speed = result.speed
                    )
                )
            }
        }
    }

    CustomRuleDialog(
        title = title,
        initialColor = style.color,
        initialPattern = style.pattern,
        initialFaceDown = style.faceDownMode,
        initialDnd = style.dndMode,
        initialQuietHours = style.quietHoursMode,
        initialQuietStart = style.quietHoursStartMinutes,
        initialQuietEnd = style.quietHoursEndMinutes,
        defaultQuietStart = state.quietHoursStartMinutes,
        defaultQuietEnd = state.quietHoursEndMinutes,
        initialBrightness = style.brightness,
        initialSpeed = style.speed,
        showWhenSection = showWhenSection,
        showDndChoice = showDndChoice,
        patternGroups = patternGroups,
        showAutoColorToggle = showAutoColorToggle,
        initialAutoColor = initialAutoColor,
        autoExtractedColor = autoExtractedColor,
        channels = channels,
        initialExcludedChannels = initialExcludedChannels,
        initialLightFor = initialLightFor,
        initialTextMatch = initialTextMatch,
        renderer = renderer,
        isConnected = isConnected,
        onTestPattern = onTestPattern,
        onCancelTestPattern = onCancelTestPattern,
        onDismiss = onDismiss,
        onSave = { result ->
            onSave(result)
            onDismiss()
        }
    )
}

/**
 * Pure stateless Composable rendering the unified Home UI.
 * Directly consumed by both the live runtime screen and the Compose Preview.
 */
@Composable
fun HomeContent(
    connectionState: DaemonBridge.State,
    connectionMethod: DaemonBridge.Method,
    connectionError: String?,
    onPauseConnection: () -> Unit,
    onResumeConnection: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onRestartApp: () -> Unit,
    onSetUpConnection: () -> Unit,
    pairingLost: Boolean = false,
    motionStalled: Boolean = false,
    stockState: StockHiLightState,
    onOpenStockSettings: () -> Unit,
    permissionState: PermissionState,
    onRequestPhonePerms: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenNotifSettings: () -> Unit,
    state: SettingsSnapshot,
    pause: PauseState? = null,
    onResumePause: () -> Unit = {},
    onChangePause: () -> Unit = {},
    // Calls
    onToggleCallLights: (Boolean) -> Unit,
    onToggleFavouriteCalls: (Boolean) -> Unit,
    onEditFavouriteCalls: () -> Unit,
    onToggleOtherContacts: (Boolean) -> Unit,
    onEditOtherContacts: () -> Unit,
    onToggleUnknownNumbers: (Boolean) -> Unit,
    onEditUnknownNumbers: () -> Unit,
    onToggleMissedCalls: (Boolean) -> Unit,
    onEditMissedCalls: () -> Unit,
    onToggleInCall: (Boolean) -> Unit,
    onEditInCall: () -> Unit,
    onToggleCallContactRule: (ContactRule, Boolean) -> Unit,
    onEditCallContactRule: (ContactRule) -> Unit,
    onDeleteCallContactRule: (String) -> Unit,
    onChangeCallRuleSort: (RuleSort) -> Unit,
    onAddCallContact: () -> Unit,
    // Notifications
    onToggleNotifs: (Boolean) -> Unit,
    onChangeDuration: (Int) -> Unit,
    onChangeMultiAlertMode: (MultiAlertMode) -> Unit = {},
    onChangeSplitAnimation: (SplitAnimation) -> Unit = {},
    onChangeSplitLook: (SplitLook) -> Unit = {},
    onChangeSplitSpeed: (Float) -> Unit = {},
    onChangeSplitAnnounceNew: (Boolean) -> Unit = {},
    onTestSplit: (colors: LongArray, animation: SplitAnimation, look: SplitLook, speed: Float, durationMs: Long) -> Unit = { _, _, _, _, _ -> },
    onCancelLedTest: () -> Unit = {},
    onToggleFavouriteNotif: (Boolean) -> Unit,
    onEditFavouriteNotif: () -> Unit,
    onToggleDefaultNotif: (Boolean) -> Unit,
    onEditDefaultNotif: () -> Unit,
    onToggleMessageRule: (MessageContactRule, Boolean) -> Unit,
    onEditMessageRule: (MessageContactRule) -> Unit,
    onDeleteMessageRule: (String) -> Unit,
    onChangeMessageRuleSort: (RuleSort) -> Unit,
    onAddMessageContact: () -> Unit,
    onToggleAppRule: (AppNotificationRule, Boolean) -> Unit,
    onEditAppRule: (AppNotificationRule) -> Unit,
    onDeleteAppRule: (String) -> Unit,
    onChangeAppRuleSort: (RuleSort) -> Unit,
    onAddApp: () -> Unit,
    onToggleTextRule: (TextNotificationRule, Boolean) -> Unit = { _, _ -> },
    onEditTextRule: (TextNotificationRule) -> Unit = {},
    onDeleteTextRule: (String) -> Unit = {},
    onAddTextRule: () -> Unit = {},
    // Battery
    onBatteryChange: (BatterySettings) -> Unit,
    renderer: PatternRenderer,
    // Gemini
    onGeminiChange: (GeminiSettings) -> Unit = {},
    onEditGeminiState: (GeminiState) -> Unit = {},
    // Do Not Disturb
    onDndChange: (DndIndicatorSettings) -> Unit = {},
    onEditDndIndicator: () -> Unit = {},
    // Camera
    onCameraChange: (CameraLightSettings) -> Unit = {},
    onEditCameraLight: () -> Unit = {},
    licenseStatus: Licensing.Status? = null,
    onBuy: () -> Unit = {},
    initialPage: Int = 0
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val pagerState = rememberPagerState(initialPage) { 6 }
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        containerColor = pageHeaderColor(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.main_title)) },
                colors = pageHeaderBarColors(),
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            HomePageToggle(
                selectedIndex = pagerState.currentPage,
                onSelect = { page -> scope.launch { pagerState.animateScrollToPage(page) } }
            )
            // The cards and pages sit on a sheet below the header with the tabs strip.
            PageSheet {
                Spacer(Modifier.height(16.dp))
                if (pairingLost) {
                    PairingLostCard(
                        onPairAgain = onSetUpConnection,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                if (motionStalled) {
                    MotionStalledCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
                if (pause != null) {
                    PauseCard(
                        pause = pause,
                        enabledFeatures = state.enabledPauseFeatures(),
                        onResume = onResumePause,
                        onChange = onChangePause,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                if (licenseStatus != null && !licenseStatus.purchased) {
                    LicenseCard(
                        status = licenseStatus,
                        onBuy = onBuy,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.Top
                ) { page ->
                    when (page) {
                        0 -> HomeCallsPage(
                            connectionState = connectionState,
                            connectionMethod = connectionMethod,
                            connectionError = connectionError,
                            onPauseConnection = onPauseConnection,
                            onResumeConnection = onResumeConnection,
                            onRequestShizukuPermission = onRequestShizukuPermission,
                            onOpenShizukuApp = onOpenShizukuApp,
                            onRestartApp = onRestartApp,
                            onSetUpConnection = onSetUpConnection,
                            stockState = stockState,
                            onOpenStockSettings = onOpenStockSettings,
                            permissionState = permissionState,
                            onRequestPhonePerms = onRequestPhonePerms,
                            onOpenAppSettings = onOpenAppSettings,
                            state = state,
                            onToggleCallLights = onToggleCallLights,
                            onToggleFavouriteCalls = onToggleFavouriteCalls,
                            onEditFavouriteCalls = onEditFavouriteCalls,
                            onToggleOtherContacts = onToggleOtherContacts,
                            onEditOtherContacts = onEditOtherContacts,
                            onToggleUnknownNumbers = onToggleUnknownNumbers,
                            onEditUnknownNumbers = onEditUnknownNumbers,
                            onToggleMissedCalls = onToggleMissedCalls,
                            onEditMissedCalls = onEditMissedCalls,
                            onToggleInCall = onToggleInCall,
                            onEditInCall = onEditInCall,
                            onToggleCallContactRule = onToggleCallContactRule,
                            onEditCallContactRule = onEditCallContactRule,
                            onDeleteCallContactRule = onDeleteCallContactRule,
                            onChangeCallRuleSort = onChangeCallRuleSort,
                            onAddCallContact = onAddCallContact,
                            renderer = renderer
                        )
                        1 -> HomeNotifsPage(
                            connectionState = connectionState,
                            connectionMethod = connectionMethod,
                            connectionError = connectionError,
                            onPauseConnection = onPauseConnection,
                            onResumeConnection = onResumeConnection,
                            onRequestShizukuPermission = onRequestShizukuPermission,
                            onOpenShizukuApp = onOpenShizukuApp,
                            onRestartApp = onRestartApp,
                            onSetUpConnection = onSetUpConnection,
                            stockState = stockState,
                            onOpenStockSettings = onOpenStockSettings,
                            permissionState = permissionState,
                            onOpenNotifSettings = onOpenNotifSettings,
                            state = state,
                            onToggleNotifs = onToggleNotifs,
                            onToggleFavouriteNotif = onToggleFavouriteNotif,
                            onEditFavouriteNotif = onEditFavouriteNotif,
                            onToggleDefaultNotif = onToggleDefaultNotif,
                            onEditDefaultNotif = onEditDefaultNotif,
                            onToggleMessageRule = onToggleMessageRule,
                            onEditMessageRule = onEditMessageRule,
                            onDeleteMessageRule = onDeleteMessageRule,
                            onChangeMessageRuleSort = onChangeMessageRuleSort,
                            onAddMessageContact = onAddMessageContact,
                            onToggleAppRule = onToggleAppRule,
                            onEditAppRule = onEditAppRule,
                            onDeleteAppRule = onDeleteAppRule,
                            onChangeAppRuleSort = onChangeAppRuleSort,
                            onAddApp = onAddApp,
                            onToggleTextRule = onToggleTextRule,
                            onEditTextRule = onEditTextRule,
                            onDeleteTextRule = onDeleteTextRule,
                            onAddTextRule = onAddTextRule,
                            onChangeDuration = onChangeDuration,
                            onChangeMultiAlertMode = onChangeMultiAlertMode,
                            onChangeSplitAnimation = onChangeSplitAnimation,
                            onChangeSplitLook = onChangeSplitLook,
                            onChangeSplitSpeed = onChangeSplitSpeed,
                            onChangeSplitAnnounceNew = onChangeSplitAnnounceNew,
                            onTestSplit = onTestSplit,
                            onCancelLedTest = onCancelLedTest,
                            renderer = renderer
                        )
                        2 -> HomeBatteryPage(
                            connectionState = connectionState,
                            connectionMethod = connectionMethod,
                            connectionError = connectionError,
                            onPauseConnection = onPauseConnection,
                            onResumeConnection = onResumeConnection,
                            onRequestShizukuPermission = onRequestShizukuPermission,
                            onOpenShizukuApp = onOpenShizukuApp,
                            onRestartApp = onRestartApp,
                            onSetUpConnection = onSetUpConnection,
                            battery = state.battery,
                            globalQuietStartMinutes = state.quietHoursStartMinutes,
                            globalQuietEndMinutes = state.quietHoursEndMinutes,
                            onBatteryChange = onBatteryChange,
                            renderer = renderer
                        )
                        3 -> HomeGeminiPage(
                            connectionState = connectionState,
                            connectionMethod = connectionMethod,
                            connectionError = connectionError,
                            onPauseConnection = onPauseConnection,
                            onResumeConnection = onResumeConnection,
                            onRequestShizukuPermission = onRequestShizukuPermission,
                            onOpenShizukuApp = onOpenShizukuApp,
                            onRestartApp = onRestartApp,
                            onSetUpConnection = onSetUpConnection,
                            gemini = state.gemini,
                            stockState = stockState,
                            onOpenStockSettings = onOpenStockSettings,
                            onGeminiChange = onGeminiChange,
                            onEditState = onEditGeminiState,
                            renderer = renderer
                        )
                        4 -> HomeDndPage(
                            connectionState = connectionState,
                            connectionMethod = connectionMethod,
                            connectionError = connectionError,
                            onPauseConnection = onPauseConnection,
                            onResumeConnection = onResumeConnection,
                            onRequestShizukuPermission = onRequestShizukuPermission,
                            onOpenShizukuApp = onOpenShizukuApp,
                            onRestartApp = onRestartApp,
                            onSetUpConnection = onSetUpConnection,
                            dnd = state.dndIndicator,
                            onDndChange = onDndChange,
                            onEditIndicator = onEditDndIndicator,
                            renderer = renderer
                        )
                        else -> HomeCameraPage(
                            connectionState = connectionState,
                            connectionMethod = connectionMethod,
                            connectionError = connectionError,
                            onPauseConnection = onPauseConnection,
                            onResumeConnection = onResumeConnection,
                            onRequestShizukuPermission = onRequestShizukuPermission,
                            onOpenShizukuApp = onOpenShizukuApp,
                            onRestartApp = onRestartApp,
                            onSetUpConnection = onSetUpConnection,
                            camera = state.cameraLight,
                            onCameraChange = onCameraChange,
                            onEditLight = onEditCameraLight,
                            renderer = renderer
                        )
                    }
                }
            }
        }
    }
}

/**
 * Connected toggle group, one button per page, that mirrors the pager position.
 */
@Composable
private fun HomePageToggle(
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    // Only the selected tab carries its label; the others shrink to their icon. That leaves the
    // selected tab room for a word as long as "Notifications", which never fitted when all three
    // showed icon and label at a third of the screen each.
    val tabs = listOf(
        Icons.Rounded.Call to R.string.home_tab_calls,
        Icons.Rounded.Notifications to R.string.home_tab_notifications,
        Icons.Rounded.BatteryChargingFull to R.string.home_tab_battery,
        Icons.Rounded.AutoAwesome to R.string.home_tab_gemini,
        Icons.Rounded.DoNotDisturbOn to R.string.home_tab_dnd,
        Icons.Rounded.Videocam to R.string.home_tab_camera
    )
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val scrollState = rememberScrollState()
    var viewportWidth by remember { mutableIntStateOf(0) }
    val tabBounds = remember { mutableStateMapOf<Int, Pair<Int, Int>>() }

    LaunchedEffect(selectedIndex, tabBounds[selectedIndex], viewportWidth) {
        val (left, width) = tabBounds[selectedIndex] ?: return@LaunchedEffect
        if (viewportWidth <= 0) return@LaunchedEffect
        val target = (left + width / 2 - viewportWidth / 2).coerceIn(0, scrollState.maxValue)
        scrollState.animateScrollTo(target)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { viewportWidth = it.width }
            .horizontalScroll(scrollState)
            // The gap below the strip lives here, not on the pages, so it stays put while they scroll.
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEachIndexed { index, (icon, labelRes) ->
            val selected = selectedIndex == index
            val label = stringResource(labelRes)
            ToggleButton(
                checked = selected,
                onCheckedChange = { onSelect(index) },
                // Circular while it's only an icon, rounded rectangle once it carries a label.
                shapes = ToggleButtonShapes(
                    shape = CircleShape,
                    pressedShape = RoundedCornerShape(14.dp),
                    checkedShape = RoundedCornerShape(18.dp)
                ),
                // Surface tones rather than primary: the selected tab is a step darker than the
                // unselected ones instead of a colour change.
                colors = ToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    checkedContentColor = MaterialTheme.colorScheme.onSurface
                ),
                // 24dp icon plus 12dp either side makes an exact circle at this height. No width
                // is set, so a selected tab is only as wide as its own label needs.
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                    .onPlaced { tabBounds[index] = it.positionInParent().x.toInt() to it.size.width }
                    .height(TabHeight)
                    .semantics { role = Role.RadioButton }
            ) {
                Icon(
                    icon,
                    contentDescription = if (selected) null else label,
                    modifier = Modifier.size(24.dp)
                )
                AnimatedVisibility(
                    visible = selected,
                    enter = fadeIn(effects) + expandHorizontally(spatial),
                    exit = fadeOut(effects) + shrinkHorizontally(spatial)
                ) {
                    Row {
                        Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private val TabHeight = 48.dp

data class InstalledAppItem(
    val packageName: String,
    val appName: String,
    val iconBitmap: ImageBitmap? = null
)

/**
 * Android 11+ compliant AppPickerDialog using Launcher Intent Querying & Async Icon loading.
 */
@Composable
fun AppPickerDialog(
    context: Context,
    alreadyAdded: Set<String>,
    onDismiss: () -> Unit,
    onAppSelected: (packageName: String, appName: String) -> Unit
) {
    val pm = context.packageManager
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val apps = withContext(Dispatchers.IO) {
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = pm.queryIntentActivities(mainIntent, 0)
            resolveInfos
                .map { ri ->
                    val pkg = ri.activityInfo.packageName
                    val label = ri.loadLabel(pm).toString()
                    val iconBitmap = runCatching {
                        ri.loadIcon(pm)?.toBitmap(width = 96, height = 96)?.asImageBitmap()
                    }.getOrNull()
                    InstalledAppItem(pkg, label, iconBitmap)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.appName.lowercase() }
        }
        installedApps = apps
        isLoading = false
    }

    val filteredApps = remember(installedApps, alreadyAdded, searchQuery) {
        installedApps.filter {
            !alreadyAdded.contains(it.packageName) &&
                (it.appName.contains(searchQuery, ignoreCase = true) || it.packageName.contains(searchQuery, ignoreCase = true))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_app_picker_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.dialog_app_picker_search)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    shape = HiLightTheme.DialogCardShape
                )

                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LoadingIndicator()
                    }
                } else if (filteredApps.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.dialog_app_picker_no_apps),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(filteredApps, key = { it.packageName }) { app ->
                            ListItem(
                                colors = ListItemDefaults.colors(
                                    containerColor = Color.Transparent
                                ),
                                leadingContent = {
                                    if (app.iconBitmap != null) {
                                        Image(
                                            bitmap = app.iconBitmap,
                                            contentDescription = app.appName,
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                    } else {
                                        Icon(
                                            Icons.Rounded.Android,
                                            contentDescription = null,
                                            modifier = Modifier.size(36.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onAppSelected(app.packageName, app.appName) }
                            ) {
                                Text(app.appName, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_btn_cancel))
            }
        }
    )
}

fun resolveContactName(context: Context, contactUri: Uri): String? {
    var name: String? = null
    val contentResolver = context.contentResolver
    contentResolver.query(contactUri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIndex = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
            if (nameIndex != -1) {
                name = cursor.getString(nameIndex)
            }
        }
    }
    return if (!name.isNullOrBlank()) name else null
}

@Preview(name = "Home Screen - With Rules", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun HomeScreenPreviewWithRules() {
    HomeScreenPreviewContent(hasCallRules = true, hasMsgRules = true, hasAppRules = true)
}

@Preview(name = "Home Screen - Fold Unfolded", showBackground = true, widthDp = 760, heightDp = 844)
@Composable
fun HomeScreenPreviewFoldUnfolded() {
    HomeScreenPreviewContent(hasCallRules = true, hasMsgRules = true, hasAppRules = true)
}

@Preview(name = "Home Screen - Battery", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun HomeScreenPreviewBattery() {
    HomeScreenPreviewContent(initialPage = 2)
}

@Preview(name = "Home Screen - Empty State", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun HomeScreenPreviewEmptyState() {
    HomeScreenPreviewContent(hasCallRules = false, hasMsgRules = false, hasAppRules = false)
}

@Preview(name = "Home Screen - Turned Off", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun HomeScreenPreviewOff() {
    HomeScreenPreviewContent(hasCallRules = true, callLightsEnabled = false)
}

@Preview(name = "Home Screen - Split Ring", showBackground = true, widthDp = 390, heightDp = 1400)
@Composable
fun HomeScreenPreviewSplitRing() {
    HomeScreenPreviewContent(
        initialPage = 1,
        multiAlertMode = MultiAlertMode.SPLIT,
        splitAnimation = SplitAnimation.SPOTLIGHT,
        splitLook = SplitLook(dimmest = 0.3f)
    )
}

@Preview(name = "Home Screen - Paused", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun HomeScreenPreviewPaused() {
    HomeScreenPreviewContent(
        hasCallRules = true,
        pause = PauseState(
            untilMillis = System.currentTimeMillis() + 2 * 60 * 60_000L,
            features = setOf(PauseFeature.NOTIFICATIONS)
        )
    )
}

@Preview(name = "Home Screen - Pairing Lost", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun HomeScreenPreviewPairingLost() {
    HomeScreenPreviewContent(hasCallRules = true, pairingLost = true)
}

@Preview(name = "Home Screen - Motion Stalled", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun HomeScreenPreviewMotionStalled() {
    HomeScreenPreviewContent(hasCallRules = true, motionStalled = true)
}

@Preview(name = "Home Screen - Gemini", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun HomeScreenPreviewGemini() {
    HomeScreenPreviewContent(initialPage = 3, gemini = GeminiSettings(enabled = true))
}

@Preview(name = "Home Screen - Do Not Disturb", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun HomeScreenPreviewDnd() {
    HomeScreenPreviewContent(initialPage = 4, dndIndicator = DndIndicatorSettings(enabled = true))
}

@Preview(name = "Home Screen - Camera", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun HomeScreenPreviewCamera() {
    HomeScreenPreviewContent(initialPage = 5, cameraLight = CameraLightSettings(enabled = true))
}

@Composable
fun HomeScreenPreviewContent(
    hasCallRules: Boolean = false,
    hasMsgRules: Boolean = true,
    hasAppRules: Boolean = true,
    callLightsEnabled: Boolean = true,
    initialPage: Int = 0,
    multiAlertMode: MultiAlertMode = DEFAULT_SETTINGS_SNAPSHOT.multiAlertMode,
    splitAnimation: SplitAnimation = DEFAULT_SETTINGS_SNAPSHOT.splitAnimation,
    splitLook: SplitLook = DEFAULT_SETTINGS_SNAPSHOT.splitLook,
    gemini: GeminiSettings = DEFAULT_SETTINGS_SNAPSHOT.gemini,
    dndIndicator: DndIndicatorSettings = DEFAULT_SETTINGS_SNAPSHOT.dndIndicator,
    cameraLight: CameraLightSettings = DEFAULT_SETTINGS_SNAPSHOT.cameraLight,
    pause: PauseState? = null,
    pairingLost: Boolean = false,
    motionStalled: Boolean = false
) {
    val mockCallContacts = if (hasCallRules) {
        listOf(
            ContactRule("1", "Sarah Connor", 0xFFEA4335, PatternMode.PULSE, true),
            ContactRule("2", "Mom", 0xFFFF007F, PatternMode.BREATHE, true)
        )
    } else emptyList()

    val mockMsgContacts = if (hasMsgRules) {
        listOf(
            MessageContactRule("1", "Sarah Connor", 0xFF00E5FF, PatternMode.PULSE, true)
        )
    } else emptyList()

    val mockApps = if (hasAppRules) {
        listOf(
            AppNotificationRule("com.whatsapp", "WhatsApp", 0xFF25D366, PatternMode.PULSE, true),
            AppNotificationRule("com.google.android.deskclock", "Clock", 0xFF4285F4, lightFor = AppLightFor.PROGRESS)
        )
    } else emptyList()

    val mockTextRules = if (hasAppRules) {
        listOf(
            TextNotificationRule(
                id = "1",
                match = TextMatch(TextMatchField.TITLE, TextMatchType.CONTAINS, "Delivery", "com.amazon.mShop.android.shopping", "Amazon"),
                pattern = PatternMode.BEACON
            )
        )
    } else emptyList()

    HiLightPlusTheme {
        HomeContent(
            connectionState = DaemonBridge.State.CONNECTED,
            connectionMethod = DaemonBridge.Method.BUILT_IN,
            connectionError = null,
            onPauseConnection = {},
            onResumeConnection = {},
            onRequestShizukuPermission = {},
            onOpenShizukuApp = {},
            onRestartApp = {},
            onSetUpConnection = {},
            pairingLost = pairingLost,
            motionStalled = motionStalled,
            stockState = StockHiLightState(favoriteCallsActive = false),
            onOpenStockSettings = {},
            permissionState = PermissionState(
                context = LocalContext.current,
                isContactsGranted = true,
                isNotifAccessGranted = true,
                isNotifListenerRunning = true
            ),
            onRequestPhonePerms = {},
            onOpenAppSettings = {},
            onOpenNotifSettings = {},
            state = DEFAULT_SETTINGS_SNAPSHOT.copy(
                isCallLightsEnabled = callLightsEnabled,
                contactRules = mockCallContacts,
                messageContactRules = mockMsgContacts,
                appRules = mockApps,
                textRules = mockTextRules,
                multiAlertMode = multiAlertMode,
                splitAnimation = splitAnimation,
                splitLook = splitLook,
                gemini = gemini,
                dndIndicator = dndIndicator,
                cameraLight = cameraLight
            ),
            pause = pause,
            onToggleCallLights = {},
            onToggleFavouriteCalls = {},
            onEditFavouriteCalls = {},
            onToggleOtherContacts = {},
            onEditOtherContacts = {},
            onToggleUnknownNumbers = {},
            onEditUnknownNumbers = {},
            onToggleMissedCalls = {},
            onEditMissedCalls = {},
            onToggleInCall = {},
            onEditInCall = {},
            onToggleCallContactRule = { _, _ -> },
            onEditCallContactRule = {},
            onDeleteCallContactRule = {},
            onChangeCallRuleSort = {},
            onAddCallContact = {},
            onToggleNotifs = {},
            onChangeDuration = {},
            onToggleFavouriteNotif = {},
            onEditFavouriteNotif = {},
            onToggleDefaultNotif = {},
            onEditDefaultNotif = {},
            onToggleMessageRule = { _, _ -> },
            onEditMessageRule = {},
            onDeleteMessageRule = {},
            onChangeMessageRuleSort = {},
            onAddMessageContact = {},
            onToggleAppRule = { _, _ -> },
            onEditAppRule = {},
            onDeleteAppRule = {},
            onChangeAppRuleSort = {},
            onAddApp = {},
            onBatteryChange = {},
            renderer = PatternRenderer(),
            initialPage = initialPage
        )
    }
}

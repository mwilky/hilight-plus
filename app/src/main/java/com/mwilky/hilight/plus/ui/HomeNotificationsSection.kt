@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.mwilky.hilight.plus.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.mwilky.hilight.plus.AppLightFor
import com.mwilky.hilight.plus.AppNotificationRule
import com.mwilky.hilight.plus.SPLIT_READABLE_FLOOR
import com.mwilky.hilight.plus.SPLIT_SEPARATE_CEILING
import com.mwilky.hilight.plus.MessageContactRule
import com.mwilky.hilight.plus.MultiAlertMode
import com.mwilky.hilight.plus.NOTIFICATION_DURATION_UNTIL_DISMISSED
import com.mwilky.hilight.plus.R
import com.mwilky.hilight.plus.RuleSort
import com.mwilky.hilight.plus.SettingsSnapshot
import com.mwilky.hilight.plus.DaemonBridge
import com.mwilky.hilight.plus.SplitAnimation
import com.mwilky.hilight.plus.SplitLook
import com.mwilky.hilight.plus.StockHiLightState
import com.mwilky.hilight.plus.TextMatch
import com.mwilky.hilight.plus.TextMatchField
import com.mwilky.hilight.plus.TextMatchType
import com.mwilky.hilight.plus.TextNotificationRule
import com.mwilky.hilight.plus.core.PatternRenderer
import com.mwilky.hilight.plus.ui.diagnostics.NotificationAccessCard
import com.mwilky.hilight.plus.ui.diagnostics.PermissionState
import com.mwilky.hilight.plus.ui.diagnostics.ConnectionStatusCard
import com.mwilky.hilight.plus.ui.diagnostics.FavouriteMessagesStockCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

@Composable
fun HomeNotifsPage(
    connectionState: DaemonBridge.State,
    connectionMethod: DaemonBridge.Method,
    connectionError: String?,
    onPauseConnection: () -> Unit,
    onResumeConnection: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onRestartApp: () -> Unit,
    onSetUpConnection: () -> Unit,
    stockState: StockHiLightState,
    onOpenStockSettings: () -> Unit,
    permissionState: PermissionState,
    onOpenNotifSettings: () -> Unit,
    state: SettingsSnapshot,
    onToggleNotifs: (Boolean) -> Unit,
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
    onToggleTextRule: (TextNotificationRule, Boolean) -> Unit,
    onEditTextRule: (TextNotificationRule) -> Unit,
    onDeleteTextRule: (String) -> Unit,
    onAddTextRule: () -> Unit,
    onChangeDuration: (Int) -> Unit,
    onChangeMultiAlertMode: (MultiAlertMode) -> Unit,
    onChangeSplitAnimation: (SplitAnimation) -> Unit,
    onChangeSplitLook: (SplitLook) -> Unit,
    onChangeSplitSpeed: (Float) -> Unit,
    onChangeSplitAnnounceNew: (Boolean) -> Unit,
    onTestSplit: (colors: LongArray, animation: SplitAnimation, look: SplitLook, speed: Float, durationMs: Long) -> Unit,
    onCancelLedTest: () -> Unit,
    renderer: PatternRenderer
) {
    val messageRules = remember(state.messageContactRules, state.messageRuleSort) {
        state.messageRuleSort.sorted(state.messageContactRules, MessageContactRule::name)
    }
    val appRules = remember(state.appRules, state.appRuleSort) {
        state.appRuleSort.sorted(state.appRules, AppNotificationRule::appName)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (connectionState != DaemonBridge.State.CONNECTED) {
            ConnectionStatusCard(
                connectionState = connectionState,
                connectionMethod = connectionMethod,
                connectionError = connectionError,
                onDisconnect = onPauseConnection,
                onConnect = onResumeConnection,
                onRequestPermission = onRequestShizukuPermission,
                onOpenShizukuApp = onOpenShizukuApp,
                onRestartApp = onRestartApp,
                onSetUp = onSetUpConnection
            )
        }
        if (stockState.favoriteMessagesKnown && stockState.favoriteMessagesActive) {
            FavouriteMessagesStockCard(stockState = stockState, onOpenSettings = onOpenStockSettings)
        }
        if (!permissionState.hasNotifAccess) {
            NotificationAccessCard(state = permissionState, onOpenNotifSettings = onOpenNotifSettings)
        }

        SectionHero(
            title = stringResource(R.string.hero_notifs_title),
            statusText = heroStatusText(
                enabled = state.isNotificationsEnabled,
                ruleCount = messageRules.size + appRules.size + state.textRules.size
            ),
            checked = state.isNotificationsEnabled,
            onCheckedChange = onToggleNotifs
        )

        SectionBody(enabled = state.isNotificationsEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    RuleListItem(
                        index = 0,
                        count = 2,
                        title = stringResource(R.string.favourite_contacts_title),
                        pattern = state.favouriteNotifPattern,
                        speed = state.favouriteNotifSpeed,
                        color = state.favouriteNotifColor,
                        faceDownMode = state.favouriteNotifFaceDownMode,
                        dndMode = state.favouriteNotifDndMode,
                        quietHoursMode = state.favouriteNotifQuietHoursMode,
                        renderer = renderer,
                        isEnabled = state.isFavouriteNotifEnabled,
                        onToggle = onToggleFavouriteNotif,
                        onEdit = onEditFavouriteNotif
                    )
                    RuleListItem(
                        index = 1,
                        count = 2,
                        title = stringResource(R.string.notifs_default_title),
                        pattern = state.defaultNotifPattern,
                        speed = state.defaultNotifSpeed,
                        color = state.defaultNotifColor,
                        faceDownMode = state.defaultNotifFaceDownMode,
                        dndMode = state.defaultNotifDndMode,
                        quietHoursMode = state.defaultNotifQuietHoursMode,
                        renderer = renderer,
                        isEnabled = state.isDefaultNotifEnabled,
                        onToggle = onToggleDefaultNotif,
                        onEdit = onEditDefaultNotif
                    )
                }

                RuleGroupHeader(
                    text = stringResource(R.string.notifs_contact_rules_header, messageRules.size),
                    action = if (messageRules.size > 1) {
                        { RuleSortButton(state.messageRuleSort, RuleSort.CONTACT_OPTIONS, forContacts = true, onSortChange = onChangeMessageRuleSort) }
                    } else null
                )
                AnimatedRuleList(
                    rules = messageRules,
                    keyOf = { it.id },
                    emptyHint = { EmptyRuleHint(stringResource(R.string.notifs_no_contact_rules), Icons.AutoMirrored.Rounded.Message) }
                ) { index, count, rule ->
                    RuleListItem(
                        index = index,
                        count = count,
                        title = rule.name,
                        pattern = rule.pattern,
                        speed = rule.speed,
                        color = rule.color,
                        faceDownMode = rule.faceDownMode,
                        dndMode = rule.dndMode,
                        quietHoursMode = rule.quietHoursMode,
                        renderer = renderer,
                        isEnabled = rule.isEnabled,
                        onToggle = { isEnabled -> onToggleMessageRule(rule, isEnabled) },
                        onEdit = { onEditMessageRule(rule) },
                        onDelete = { onDeleteMessageRule(rule.id) }
                    )
                }
                AddRuleButton(stringResource(R.string.calls_add_contact_btn), Icons.Rounded.PersonAdd, onAddMessageContact)

                RuleGroupHeader(
                    text = stringResource(R.string.notifs_app_rules_header, appRules.size),
                    action = if (appRules.size > 1) {
                        { RuleSortButton(state.appRuleSort, RuleSort.APP_OPTIONS, forContacts = false, onSortChange = onChangeAppRuleSort) }
                    } else null
                )
                AnimatedRuleList(
                    rules = appRules,
                    keyOf = { it.packageName },
                    emptyHint = { EmptyRuleHint(stringResource(R.string.notifs_no_app_rules), Icons.Rounded.Apps) }
                ) { index, count, rule ->
                    RuleListItem(
                        index = index,
                        count = count,
                        title = rule.appName,
                        pattern = rule.pattern,
                        speed = rule.speed,
                        color = rule.color,
                        faceDownMode = rule.faceDownMode,
                        dndMode = rule.dndMode,
                        quietHoursMode = rule.quietHoursMode,
                        renderer = renderer,
                        isEnabled = rule.isEnabled,
                        subtitle = when (rule.lightFor) {
                            AppLightFor.NOTIFICATIONS -> null
                            AppLightFor.PROGRESS -> stringResource(R.string.rule_progress_only)
                            AppLightFor.BOTH -> stringResource(R.string.rule_pattern_and_progress, stringResource(rule.pattern.titleRes))
                        },
                        badgeFrameAt = when (rule.lightFor) {
                            AppLightFor.NOTIFICATIONS -> null
                            AppLightFor.PROGRESS -> ::countdownPreviewFrame
                            AppLightFor.BOTH -> { t ->
                                if (previewShowsCountdown(t)) countdownTurnFrame(t)
                                else badgePatternFrame(renderer, rule.pattern, rule.color, rule.speed, t)
                            }
                        },
                        onToggle = { isEnabled -> onToggleAppRule(rule, isEnabled) },
                        onEdit = { onEditAppRule(rule) },
                        onDelete = { onDeleteAppRule(rule.packageName) }
                    )
                }
                AddRuleButton(stringResource(R.string.notifs_add_app_btn), Icons.Rounded.Add, onAddApp)

                // Saved order is match order (the first matching rule lights), so there's no sort.
                val textRules = state.textRules
                RuleGroupHeader(stringResource(R.string.notifs_text_rules_header, textRules.size))
                AnimatedRuleList(
                    rules = textRules,
                    keyOf = { it.id },
                    emptyHint = { EmptyRuleHint(stringResource(R.string.notifs_no_text_rules), Icons.Rounded.TextFields) }
                ) { index, count, rule ->
                    RuleListItem(
                        index = index,
                        count = count,
                        title = textRuleTitle(rule.match),
                        pattern = rule.pattern,
                        speed = rule.speed,
                        color = rule.color,
                        faceDownMode = rule.faceDownMode,
                        dndMode = rule.dndMode,
                        quietHoursMode = rule.quietHoursMode,
                        renderer = renderer,
                        isEnabled = rule.isEnabled,
                        onToggle = { isEnabled -> onToggleTextRule(rule, isEnabled) },
                        onEdit = { onEditTextRule(rule) },
                        onDelete = { onDeleteTextRule(rule.id) }
                    )
                }
                AddRuleButton(stringResource(R.string.notifs_add_text_rule_btn), Icons.Rounded.Add, onAddTextRule)

                RuleGroupHeader(stringResource(R.string.settings_additional_header))
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    val mode = state.multiAlertMode
                    val isCycle = mode.keepsQueue
                    // Duration only applies to Newest only; in the queue modes lights last until dismissal,
                    // so the whole row fades rather than just the slider's thumb.
                    val durationAlpha by animateFloatAsState(
                        targetValue = if (isCycle) DISABLED_ALPHA else 1f,
                        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                        label = "durationAlpha"
                    )
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        supportingContent = {
                            Column(modifier = Modifier.alpha(durationAlpha)) {
                                AnimatedText(
                                    if (isCycle) stringResource(R.string.settings_duration_cycling_desc)
                                    else stringResource(R.string.settings_duration_desc)
                                )
                                Slider(
                                    // One stop past 5m keeps the lights on until the notification is dismissed.
                                    state = rememberHeldSliderState(
                                        if (state.notificationDurationSeconds == NOTIFICATION_DURATION_UNTIL_DISMISSED) 330f
                                        else state.notificationDurationSeconds.toFloat(),
                                        30f..330f,
                                        steps = 9
                                    ),
                                    enabled = !isCycle,
                                    onValueChange = { value ->
                                        val rounded = (value / 30f).roundToInt() * 30
                                        onChangeDuration(
                                            if (rounded > 300) NOTIFICATION_DURATION_UNTIL_DISMISSED else rounded.coerceIn(30, 300)
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    ) {
                        // The value sits on the title's line rather than in the trailing slot, so a
                        // wider label like "Until dismissed" doesn't narrow the slider while dragging.
                        Box(modifier = Modifier.alpha(durationAlpha)) {
                            SliderHeader(
                                title = stringResource(R.string.settings_duration_title),
                                value = formatDurationLabel(state.notificationDurationSeconds),
                                titleStyle = LocalTextStyle.current
                            )
                        }
                    }
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                ConnectedChoice(
                                    options = listOf(
                                        MultiAlertMode.LATEST to stringResource(R.string.settings_multi_latest),
                                        MultiAlertMode.CYCLE to stringResource(R.string.settings_multi_cycle),
                                        MultiAlertMode.SPLIT to stringResource(R.string.settings_multi_split)
                                    ),
                                    selected = mode,
                                    onSelect = onChangeMultiAlertMode
                                )
                                AnimatedText(
                                    when (mode) {
                                        MultiAlertMode.LATEST -> stringResource(R.string.settings_multi_latest_desc)
                                        MultiAlertMode.CYCLE -> stringResource(R.string.settings_multi_cycle_desc)
                                        MultiAlertMode.SPLIT -> stringResource(R.string.settings_multi_split_desc)
                                    }
                                )
                                AnimatedVisibility(
                                    visible = mode == MultiAlertMode.SPLIT,
                                    enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                                        fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                                    exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                                        fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())
                                ) {
                                    // Each setting is a block under a heading in the editor's label
                                    // style, with room between blocks, so they don't run together
                                    // with the description above or with each other.
                                    val headerStyle = MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.onSurface)
                                    Column(
                                        modifier = Modifier.padding(top = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(24.dp)
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Text(stringResource(R.string.settings_split_animation_title), style = headerStyle)
                                            ConnectedChoice(
                                                options = listOf(
                                                    SplitAnimation.BREATHE to stringResource(R.string.settings_split_animation_breathe),
                                                    SplitAnimation.SOLID to stringResource(R.string.settings_split_animation_solid),
                                                    SplitAnimation.SPOTLIGHT to stringResource(R.string.settings_split_animation_spotlight),
                                                    SplitAnimation.ROTATE to stringResource(R.string.settings_split_animation_rotate)
                                                ),
                                                selected = state.splitAnimation,
                                                onSelect = onChangeSplitAnimation
                                            )
                                        }
                                        SplitBrightnessControls(
                                            animation = state.splitAnimation,
                                            look = state.splitLook,
                                            onLookChange = onChangeSplitLook,
                                            titleStyle = headerStyle
                                        )
                                        // Solid holds still, so it has no speed.
                                        SpeedSlider(
                                            speed = state.splitSpeed,
                                            onSpeedChange = onChangeSplitSpeed,
                                            enabled = state.splitAnimation != SplitAnimation.SOLID,
                                            titleStyle = headerStyle
                                        )
                                        // Laid out like the Battery page's switch rows, inside this one.
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .toggleable(
                                                    value = state.splitAnnounceNew,
                                                    role = Role.Switch,
                                                    onValueChange = onChangeSplitAnnounceNew
                                                ),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(stringResource(R.string.settings_split_announce_title), style = headerStyle)
                                                Text(
                                                    text = stringResource(R.string.settings_split_announce_desc),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Switch(checked = state.splitAnnounceNew, onCheckedChange = null)
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            SplitRingExample(renderer, state.splitAnimation, state.splitLook, state.splitSpeed)
                                            SplitTestButton(
                                                animation = state.splitAnimation,
                                                look = state.splitLook,
                                                speed = state.splitSpeed,
                                                enabled = connectionState == DaemonBridge.State.CONNECTED,
                                                onTest = onTestSplit,
                                                onCancel = onCancelLedTest
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    ) {
                        Text(stringResource(R.string.settings_multi_title))
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

/** A text rule's name in the list: what it looks for, and the app when it's limited to one. */
@Composable
private fun textRuleTitle(match: TextMatch): String {
    val condition = stringResource(
        when (match.field to match.type) {
            TextMatchField.TITLE to TextMatchType.CONTAINS -> R.string.text_rule_summary_title_contains
            TextMatchField.TITLE to TextMatchType.EQUALS -> R.string.text_rule_summary_title_equals
            TextMatchField.MESSAGE to TextMatchType.CONTAINS -> R.string.text_rule_summary_message_contains
            else -> R.string.text_rule_summary_message_equals
        },
        match.text
    )
    return match.appName?.let { stringResource(R.string.text_rule_summary_in_app, condition, it) } ?: condition
}

/** Three waiting notifications in the chosen animation, so it's visible before any arrive. */
@Composable
private fun SplitRingExample(renderer: PatternRenderer, animation: SplitAnimation, look: SplitLook, speed: Float) {
    var frame by remember { mutableStateOf(IntArray(8)) }
    // Restarts with each choice, as the ring does when its arcs change, so Spotlight starts on
    // the newest arc and Rotate with the newest at the top.
    LaunchedEffect(renderer, animation, look, speed) {
        val startMs = System.currentTimeMillis()
        while (isActive) {
            frame = renderer.renderSplitFrame(
                colors = SPLIT_EXAMPLE_COLORS,
                look = look,
                elapsedTimeMs = System.currentTimeMillis() - startMs,
                animation = animation,
                speed = speed
            )
            delay(33)
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DiffusedRingPreview(
            frames = frame,
            modifier = Modifier.size(56.dp).clip(CircleShape),
            size = 56.dp
        )
        AnimatedText(
            text = when (animation) {
                SplitAnimation.BREATHE -> stringResource(R.string.settings_split_example_breathe)
                SplitAnimation.SOLID -> stringResource(R.string.settings_split_example_solid)
                SplitAnimation.SPOTLIGHT -> stringResource(R.string.settings_split_example_spotlight)
                SplitAnimation.ROTATE -> stringResource(R.string.settings_split_example_rotate)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * A dimmest-to-brightest range for the animations that move, one steady level for those that
 * don't, and a note once either leaves the levels that keep every arc readable.
 */
@Composable
private fun SplitBrightnessControls(
    animation: SplitAnimation,
    look: SplitLook,
    onLookChange: (SplitLook) -> Unit,
    titleStyle: TextStyle
) {
    val usesRange = SplitLook.usesRange(animation)
    if (usesRange) {
        BrightnessRangeSlider(
            dimmest = look.dimmest,
            brightest = look.brightest,
            onRangeChange = { dimmest, brightest -> onLookChange(look.copy(dimmest = dimmest, brightest = brightest)) },
            titleStyle = titleStyle,
            stepPercent = SPLIT_BRIGHTNESS_STEP_PERCENT
        )
    } else {
        BrightnessSlider(
            brightness = look.steady,
            onBrightnessChange = { onLookChange(look.copy(steady = it)) },
            titleStyle = titleStyle,
            stepPercent = SPLIT_BRIGHTNESS_STEP_PERCENT
        )
    }
    val warning = when {
        usesRange && look.dimmest < SPLIT_READABLE_FLOOR -> R.string.settings_split_dim_warning
        !usesRange && look.steady > SPLIT_SEPARATE_CEILING -> R.string.settings_split_steady_warning
        else -> null
    }
    // Keeps the last note on screen while it animates away.
    var shownWarning by remember { mutableIntStateOf(warning ?: R.string.settings_split_dim_warning) }
    if (warning != null) shownWarning = warning
    AnimatedVisibility(
        visible = warning != null,
        enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
            fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
        exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
            fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                Icons.Rounded.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp)
            )
            AnimatedText(
                text = stringResource(shownWarning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// Finer than the rules' 10%, so the default 45% dimmest level sits on a stop.
private const val SPLIT_BRIGHTNESS_STEP_PERCENT = 5

/**
 * Plays the example's three arcs on the physical LEDs. While it plays, a new animation,
 * brightness or speed restarts it with that look, so it can be tuned by eye on the ring itself.
 */
@Composable
private fun SplitTestButton(
    animation: SplitAnimation,
    look: SplitLook,
    speed: Float,
    enabled: Boolean,
    onTest: (colors: LongArray, animation: SplitAnimation, look: SplitLook, speed: Float, durationMs: Long) -> Unit,
    onCancel: () -> Unit
) {
    var isTesting by remember { mutableStateOf(false) }
    val latestCancel by rememberUpdatedState(onCancel)
    LaunchedEffect(enabled) {
        if (!enabled && isTesting) {
            isTesting = false
            latestCancel()
        }
    }
    LaunchedEffect(isTesting, animation, look, speed) {
        if (!isTesting) return@LaunchedEffect
        // Slower than normal stretches it, so Rotate still makes a full turn.
        val durationMs = maxOf(SPLIT_TEST_DURATION_MS, (SPLIT_TEST_DURATION_MS / speed).toLong())
        onTest(SPLIT_EXAMPLE_COLORS, animation, look, speed, durationMs)
        delay(durationMs)
        isTesting = false
    }
    // Leaving the page or switching mode stops a test still playing, as closing the rule editor does.
    val testing by rememberUpdatedState(isTesting)
    DisposableEffect(Unit) {
        onDispose { if (testing) latestCancel() }
    }
    TestOnLedsButton(
        isTesting = isTesting,
        enabled = enabled,
        onClick = {
            if (isTesting) latestCancel()
            isTesting = !isTesting
        }
    )
}

private val SPLIT_EXAMPLE_COLORS = longArrayOf(0xFF00E5FF, 0xFF34A853, 0xFFFF6D00)

// Long enough for Rotate, the slowest animation, to go all the way round once.
private const val SPLIT_TEST_DURATION_MS = 8000L

private const val DISABLED_ALPHA = 0.38f

@Composable
private fun formatDurationLabel(seconds: Int): String {
    return if (seconds == NOTIFICATION_DURATION_UNTIL_DISMISSED) {
        stringResource(R.string.duration_until_dismissed)
    } else if (seconds < 60) {
        stringResource(R.string.duration_seconds, seconds)
    } else {
        val minutes = seconds / 60
        val remain = seconds % 60
        if (remain == 0) {
            stringResource(R.string.duration_minutes, minutes)
        } else {
            stringResource(R.string.duration_minutes_seconds, minutes, remain)
        }
    }
}

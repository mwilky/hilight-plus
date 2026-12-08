@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.mwilky.hilight.plus.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mwilky.hilight.plus.BatteryFullTimeout
import com.mwilky.hilight.plus.BatteryPattern
import com.mwilky.hilight.plus.BatterySettings
import com.mwilky.hilight.plus.DndMode
import com.mwilky.hilight.plus.FaceDownMode
import com.mwilky.hilight.plus.LowBatteryPattern
import com.mwilky.hilight.plus.QuietHoursMode
import com.mwilky.hilight.plus.R
import com.mwilky.hilight.plus.DaemonBridge
import com.mwilky.hilight.plus.core.PatternRenderer
import com.mwilky.hilight.plus.ui.diagnostics.ConnectionStatusCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

/**
 * Battery indicator page. A single global config rather than a list of per-target rules, so its
 * settings sit in segmented list groups (like the Notifications page's additional settings)
 * instead of rule rows opening the rule editor dialog.
 *
 * Grouped as: Charging (what shows while plugged in), Low battery, Look (colour), and When (the
 * same conditions a rule has, in the same order as the rule editor).
 */
@Composable
fun HomeBatteryPage(
    connectionState: DaemonBridge.State,
    connectionMethod: DaemonBridge.Method,
    connectionError: String?,
    onPauseConnection: () -> Unit,
    onResumeConnection: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onRestartApp: () -> Unit,
    onSetUpConnection: () -> Unit,
    battery: BatterySettings,
    globalQuietStartMinutes: Int,
    globalQuietEndMinutes: Int,
    onBatteryChange: (BatterySettings) -> Unit,
    renderer: PatternRenderer
) {
    var editingQuietStart by rememberSaveable { mutableStateOf(false) }
    var editingQuietEnd by rememberSaveable { mutableStateOf(false) }
    // Own window if set, otherwise the Conditions page window, same as a rule shows.
    val quietStart = battery.quietHoursStartMinutes ?: globalQuietStartMinutes
    val quietEnd = battery.quietHoursEndMinutes ?: globalQuietEndMinutes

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

        SectionHero(
            title = stringResource(R.string.hero_battery_title),
            statusText = if (battery.enabled) {
                stringResource(R.string.hero_status_battery_on)
            } else {
                stringResource(R.string.hero_status_off)
            },
            checked = battery.enabled,
            onCheckedChange = { onBatteryChange(battery.copy(enabled = it)) }
        )

        SectionBody(enabled = battery.enabled) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                BatteryPreviewCard(battery = battery, renderer = renderer)

                RuleGroupHeader(stringResource(R.string.battery_group_charging))
                ChargingGroup(battery = battery, onBatteryChange = onBatteryChange, renderer = renderer)

                RuleGroupHeader(stringResource(R.string.battery_group_low))
                LowBatteryGroup(battery = battery, onBatteryChange = onBatteryChange, renderer = renderer)

                RuleGroupHeader(stringResource(R.string.dialog_section_look))
                LookGroup(battery = battery, onBatteryChange = onBatteryChange)

                RuleGroupHeader(stringResource(R.string.dialog_section_when))
                WhenGroup(
                    battery = battery,
                    quietStart = quietStart,
                    quietEnd = quietEnd,
                    onEditQuietStart = { editingQuietStart = true },
                    onEditQuietEnd = { editingQuietEnd = true },
                    onBatteryChange = onBatteryChange
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }

    if (editingQuietStart) {
        QuietHoursTimePickerDialog(
            title = stringResource(R.string.conditions_quiet_hours_start),
            initialMinutes = quietStart,
            onDismiss = { editingQuietStart = false },
            onConfirm = { minutes ->
                onBatteryChange(battery.copy(quietHoursStartMinutes = minutes))
                editingQuietStart = false
            }
        )
    }
    if (editingQuietEnd) {
        QuietHoursTimePickerDialog(
            title = stringResource(R.string.conditions_quiet_hours_end),
            initialMinutes = quietEnd,
            onDismiss = { editingQuietEnd = false },
            onConfirm = { minutes ->
                onBatteryChange(battery.copy(quietHoursEndMinutes = minutes))
                editingQuietEnd = false
            }
        )
    }
}

/** Whether to light while plugged in (with the pattern to use), and how long "full" stays on. */
@Composable
private fun ChargingGroup(
    battery: BatterySettings,
    onBatteryChange: (BatterySettings) -> Unit,
    renderer: PatternRenderer
) {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SwitchRow(
            index = 0,
            count = 2,
            title = stringResource(R.string.battery_show_charging_title),
            description = stringResource(R.string.battery_show_charging_desc),
            checked = battery.showCharging,
            onCheckedChange = { onBatteryChange(battery.copy(showCharging = it)) }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(PATTERN_CARD_GAP)
            ) {
                BatteryPattern.entries.forEach { pattern ->
                    BatteryPatternCard(
                        pattern = pattern,
                        autoColor = battery.autoColor,
                        color = battery.color,
                        selected = battery.chargingPattern == pattern,
                        renderer = renderer,
                        onClick = { onBatteryChange(battery.copy(chargingPattern = pattern)) }
                    )
                }
            }
        }

        // The full-charge display is the tail of charging, so it has nothing to time out when
        // charging isn't shown: disabled rather than hidden, so the group keeps its shape.
        OptionsRow(
            index = 1,
            count = 2,
            title = stringResource(R.string.battery_section_full_timeout_title),
            description = stringResource(R.string.battery_section_full_timeout_desc),
            options = BatteryFullTimeout.entries.map { it to stringResource(it.titleRes) },
            selected = battery.fullTimeout,
            onSelect = { onBatteryChange(battery.copy(fullTimeout = it)) },
            enabled = battery.showCharging
        )
    }
}

@Composable
private fun LowBatteryGroup(
    battery: BatterySettings,
    onBatteryChange: (BatterySettings) -> Unit,
    renderer: PatternRenderer
) {
    SwitchRow(
        index = 0,
        count = 1,
        title = stringResource(R.string.battery_section_low_title),
        description = stringResource(R.string.battery_section_low_desc),
        checked = battery.lowWarningEnabled,
        onCheckedChange = { onBatteryChange(battery.copy(lowWarningEnabled = it)) }
    ) {
        // The threshold and its slider are one block, headed like every other slider, so the
        // pattern cards below start a block of their own.
        Column {
            SliderHeader(
                title = stringResource(R.string.battery_threshold_title),
                value = stringResource(R.string.battery_threshold_value, battery.lowThresholdPercent),
                titleStyle = MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.onSurface)
            )
            Slider(
                state = rememberHeldSliderState(battery.lowThresholdPercent.toFloat(), 5f..50f, steps = 8),
                onValueChange = { value ->
                    val rounded = (value / 5f).roundToInt() * 5
                    onBatteryChange(battery.copy(lowThresholdPercent = rounded.coerceIn(5, 50)))
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(PATTERN_CARD_GAP)
        ) {
            LowBatteryPattern.entries.forEach { pattern ->
                LowPatternCard(
                    pattern = pattern,
                    autoColor = battery.autoColor,
                    color = battery.color,
                    threshold = battery.lowThresholdPercent,
                    selected = battery.lowPattern == pattern,
                    renderer = renderer,
                    onClick = { onBatteryChange(battery.copy(lowPattern = pattern)) }
                )
            }
        }
    }
}

@Composable
private fun LookGroup(
    battery: BatterySettings,
    onBatteryChange: (BatterySettings) -> Unit
) {
    SwitchRow(
        index = 0,
        count = 1,
        title = stringResource(R.string.battery_section_auto_color),
        description = stringResource(R.string.battery_section_auto_color_desc),
        checked = battery.autoColor,
        onCheckedChange = { onBatteryChange(battery.copy(autoColor = it)) },
        expandedVisible = !battery.autoColor
    ) {
        ColorSwatchGrid(
            selectedColor = battery.color,
            enabled = true,
            onSelect = { onBatteryChange(battery.copy(color = it)) }
        )
    }
}

/** Phone position, Do Not Disturb, Quiet hours - the rule editor's order. */
@Composable
private fun WhenGroup(
    battery: BatterySettings,
    quietStart: Int,
    quietEnd: Int,
    onEditQuietStart: () -> Unit,
    onEditQuietEnd: () -> Unit,
    onBatteryChange: (BatterySettings) -> Unit
) {
    val rowCount = 3

    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        OptionsRow(
            index = 0,
            count = rowCount,
            title = stringResource(R.string.dialog_orientation_title),
            description = stringResource(battery.faceDownMode.optionDescRes()),
            options = FaceDownMode.entries.map { it to stringResource(it.optionTitleRes()) },
            selected = battery.faceDownMode,
            onSelect = { onBatteryChange(battery.copy(faceDownMode = it)) }
        )

        OptionsRow(
            index = 1,
            count = rowCount,
            title = stringResource(R.string.dialog_dnd_title),
            description = stringResource(battery.dndMode.optionDescRes()),
            options = DndMode.entries.map { it to stringResource(it.optionTitleRes()) },
            selected = battery.dndMode,
            onSelect = { onBatteryChange(battery.copy(dndMode = it)) }
        )

        OptionsRow(
            index = 2,
            count = rowCount,
            title = stringResource(R.string.dialog_quiet_hours_title),
            description = stringResource(battery.quietHoursMode.optionDescRes()),
            options = QuietHoursMode.entries.map { it to stringResource(it.optionTitleRes()) },
            selected = battery.quietHoursMode,
            onSelect = { onBatteryChange(battery.copy(quietHoursMode = it)) },
            expandedVisible = battery.quietHoursMode == QuietHoursMode.SKIP
        ) {
            // Same start/end buttons the rule editor shows for a rule's own quiet window.
            QuietWindowButtons(
                startMinutes = quietStart,
                endMinutes = quietEnd,
                onEditStart = onEditQuietStart,
                onEditEnd = onEditQuietEnd
            )
        }
    }
}

/** The two things the battery layer shows; "full" is just what charging looks like at 100%. */
private enum class PreviewState { CHARGING, LOW }

/**
 * Live ring preview: pick which state to preview, then fine-tune the level. Mirrors the
 * engine's gating, so a state the settings wouldn't light (charging display off, low warning
 * off, level above the threshold) previews dark rather than pretending.
 */
@Composable
private fun BatteryPreviewCard(battery: BatterySettings, renderer: PatternRenderer) {
    var previewLevel by rememberSaveable { mutableFloatStateOf(65f) }
    var previewState by rememberSaveable { mutableStateOf(PreviewState.CHARGING) }
    var frames by remember { mutableStateOf(IntArray(8)) }

    LaunchedEffect(battery, previewLevel, previewState) {
        val level = previewLevel.roundToInt()
        val startMs = System.currentTimeMillis()
        while (isActive) {
            val pluggedIn = previewState == PreviewState.CHARGING
            val low = !pluggedIn && battery.lowWarningEnabled && level <= battery.lowThresholdPercent
            // Unplugged, the ring only lights for an active low warning; without one the renderer
            // would fall through to the charging gauge, which the ring never shows in that state.
            frames = if ((pluggedIn && !battery.showCharging) || (!pluggedIn && !low)) {
                IntArray(8)
            } else {
                renderer.renderBatteryFrame(
                    pattern = battery.chargingPattern,
                    lowPattern = battery.lowPattern,
                    levelPercent = level,
                    // Slide to 100% while charging and the full look shows, as on the ring.
                    charging = pluggedIn && level < 100,
                    full = pluggedIn && level >= 100,
                    low = low,
                    autoColor = battery.autoColor,
                    fixedColor = battery.color,
                    brightness = 1.0f,
                    elapsedTimeMs = System.currentTimeMillis() - startMs,
                    ledCount = 8
                )
            }
            delay(33)
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = HiLightTheme.CardShape
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DiffusedRingPreview(
                frames = frames,
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape),
                size = 96.dp
            )
            ConnectedChoice(
                options = listOf(
                    PreviewState.CHARGING to stringResource(R.string.battery_preview_state_charging),
                    PreviewState.LOW to stringResource(R.string.battery_preview_state_low)
                ),
                selected = previewState,
                onSelect = { state ->
                    previewState = state
                    // Snap the level somewhere the chosen state actually shows.
                    previewLevel = when (state) {
                        PreviewState.CHARGING -> previewLevel
                        PreviewState.LOW -> minOf(previewLevel, battery.lowThresholdPercent.toFloat())
                    }
                }
            )
            Slider(
                state = rememberHeldSliderState(previewLevel, 0f..100f),
                onValueChange = { previewLevel = it },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = stringResource(R.string.battery_preview_level_format, previewLevel.roundToInt()),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BatteryPatternCard(
    pattern: BatteryPattern,
    autoColor: Boolean,
    color: Long,
    selected: Boolean,
    renderer: PatternRenderer,
    onClick: () -> Unit
) {
    PatternPreviewCard(
        title = stringResource(pattern.titleRes),
        selected = selected,
        onClick = onClick,
        renderKey = Triple(pattern, autoColor, color)
    ) { elapsedMs ->
        renderer.renderBatteryFrame(
            pattern = pattern,
            levelPercent = 65,
            charging = true,
            full = false,
            low = false,
            autoColor = autoColor,
            fixedColor = color,
            brightness = 1.0f,
            elapsedTimeMs = elapsedMs,
            ledCount = 8
        )
    }
}

@Composable
private fun LowPatternCard(
    pattern: LowBatteryPattern,
    autoColor: Boolean,
    color: Long,
    threshold: Int,
    selected: Boolean,
    renderer: PatternRenderer,
    onClick: () -> Unit
) {
    PatternPreviewCard(
        title = stringResource(pattern.titleRes),
        selected = selected,
        onClick = onClick,
        renderKey = listOf(pattern, autoColor, color, threshold)
    ) { elapsedMs ->
        // Previewed at the threshold itself, so the card shows what the warning first looks like.
        renderer.renderBatteryFrame(
            pattern = BatteryPattern.GAUGE,
            lowPattern = pattern,
            levelPercent = threshold,
            charging = false,
            full = false,
            low = true,
            autoColor = autoColor,
            fixedColor = color,
            brightness = 1.0f,
            elapsedTimeMs = elapsedMs,
            ledCount = 8
        )
    }
}

/** A selectable card with a live mini ring, shared by the charging and low-battery pattern pickers. */
@Composable
private fun PatternPreviewCard(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    renderKey: Any,
    render: (elapsedMs: Long) -> IntArray
) {
    var frames by remember { mutableStateOf(IntArray(8)) }

    LaunchedEffect(renderKey) {
        val startMs = System.currentTimeMillis()
        while (isActive) {
            frames = render(System.currentTimeMillis() - startMs)
            delay(33)
        }
    }

    // The rule editor's card, one step up from the surfaceContainer row it sits on.
    PatternChoiceCard(
        title = title,
        selected = selected,
        onClick = onClick,
        unselectedColor = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        DiffusedRingPreview(
            frames = frames,
            modifier = Modifier
                .size(PATTERN_CARD_RING)
                .clip(CircleShape),
            size = PATTERN_CARD_RING
        )
    }
}

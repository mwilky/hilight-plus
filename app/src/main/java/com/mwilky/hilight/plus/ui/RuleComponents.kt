@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.mwilky.hilight.plus.ui

import android.content.ClipData
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.RangeSliderState
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.github.skydoves.colorpicker.compose.HsvColorPicker
import com.github.skydoves.colorpicker.compose.rememberColorPickerController
import com.mwilky.hilight.plus.DEFAULT_SPEED
import com.mwilky.hilight.plus.DaemonBridge
import com.mwilky.hilight.plus.DndMode
import com.mwilky.hilight.plus.FaceDownMode
import com.mwilky.hilight.plus.MAX_SPEED
import com.mwilky.hilight.plus.MIN_BRIGHTNESS
import com.mwilky.hilight.plus.MIN_SPEED
import com.mwilky.hilight.plus.PatternMode
import com.mwilky.hilight.plus.QuietHoursMode
import com.mwilky.hilight.plus.R
import com.mwilky.hilight.plus.RuleSort
import com.mwilky.hilight.plus.core.CountdownRing
import com.mwilky.hilight.plus.core.PatternRenderer
import com.mwilky.hilight.plus.ui.diagnostics.ConnectionStatusCard
import java.text.DecimalFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Connection banner state and callbacks shared across every Home pager tab. */
data class ConnectionBannerState(
    val state: DaemonBridge.State,
    val method: DaemonBridge.Method = DaemonBridge.Method.BUILT_IN,
    val error: String? = null,
    val onDisconnect: () -> Unit = {},
    val onConnect: () -> Unit = {},
    val onRequestPermission: () -> Unit = {},
    val onOpenShizukuApp: () -> Unit = {},
    val onRestartApp: () -> Unit = {},
    val onSetUp: () -> Unit = {}
)

/**
 * Shared scrollable scaffold for Home pager tabs: optional [ConnectionStatusCard], optional
 * diagnostic cards above or below [SectionHero], animated [SectionBody], and bottom breathing room.
 */
@Composable
internal fun HomeSectionPage(
    connection: ConnectionBannerState,
    heroTitle: String,
    heroStatusText: String,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    beforeHero: (@Composable ColumnScope.() -> Unit)? = null,
    afterHero: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (connection.state != DaemonBridge.State.CONNECTED) {
            ConnectionStatusCard(
                connectionState = connection.state,
                connectionMethod = connection.method,
                connectionError = connection.error,
                onDisconnect = connection.onDisconnect,
                onConnect = connection.onConnect,
                onRequestPermission = connection.onRequestPermission,
                onOpenShizukuApp = connection.onOpenShizukuApp,
                onRestartApp = connection.onRestartApp,
                onSetUp = connection.onSetUp
            )
        }
        beforeHero?.invoke(this)
        SectionHero(
            title = heroTitle,
            statusText = heroStatusText,
            checked = enabled,
            onCheckedChange = onEnabledChange
        )
        afterHero?.invoke(this)
        SectionBody(enabled = enabled) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** 9-sided Material 3 Expressive cookie badge container used across headers, cards, and steps. */
@Composable
internal fun CookieIconBadge(
    containerColor: Color,
    size: Dp = 48.dp,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(MaterialShapes.Cookie9Sided.toShape())
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/** Convenience [CookieIconBadge] displaying a single tinted [ImageVector]. */
@Composable
internal fun CookieIconBadge(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    size: Dp = 48.dp,
    iconSize: Dp = 24.dp
) {
    CookieIconBadge(containerColor = containerColor, size = size) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(iconSize))
    }
}

/**
 * Large section header with the one prominent toggle for a whole feature (calls / notifications).
 */
@Composable
fun SectionHero(
    title: String,
    statusText: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val container by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = colorSpec,
        label = "heroContainer"
    )
    val content by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        animationSpec = colorSpec,
        label = "heroContent"
    )
    val badgeContainer by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        animationSpec = colorSpec,
        label = "heroBadgeContainer"
    )
    val badgeContent by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = colorSpec,
        label = "heroBadgeContent"
    )
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = HiLightTheme.CardShape,
        color = container,
        contentColor = content
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CookieIconBadge(
                icon = Icons.Rounded.Lightbulb,
                containerColor = badgeContainer,
                contentColor = badgeContent
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.headlineSmall)
                Text(text = statusText, style = MaterialTheme.typography.bodyMedium)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                thumbContent = if (checked) {
                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                } else null
            )
        }
    }
}

@Composable
fun SectionOffHint(text: String) {
    ListItem(
        leadingContent = { Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shapes = ListItemDefaults.shapes(shape = MaterialTheme.shapes.large)
    ) {
        Text(text)
    }
}

/**
 * One rule in a segmented group. Tap edits, the trailing switch toggles, long-press offers delete.
 * With no [onToggle] there's no switch, for a look the page's own switch already turns on and off.
 */
@Composable
fun RuleListItem(
    index: Int,
    count: Int,
    title: String,
    pattern: PatternMode,
    color: Long,
    faceDownMode: FaceDownMode,
    renderer: PatternRenderer,
    isEnabled: Boolean,
    onToggle: ((Boolean) -> Unit)?,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)? = null,
    dndMode: DndMode = DndMode.INHERIT,
    quietHoursMode: QuietHoursMode = QuietHoursMode.INHERIT,
    speed: Float = DEFAULT_SPEED,
    // In place of the pattern's name, for a rule that lights for more (or other) than a pattern.
    subtitle: String? = null,
    // An animation of its own in place of the pattern badge's, given the time in milliseconds.
    badgeFrameAt: ((Long) -> IntArray)? = null
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        SegmentedListItem(
            onClick = onEdit,
            onLongClick = if (onDelete != null) ({ menuOpen = true }) else null,
            onLongClickLabel = if (onDelete != null) stringResource(R.string.rule_delete_cd) else null,
            shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
            colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            verticalAlignment = Alignment.CenterVertically,
            leadingContent = {
                if (badgeFrameAt != null) {
                    AnimatedFramesBadge(size = 36.dp, frameAt = badgeFrameAt)
                } else {
                    AnimatedRingBadge(pattern = pattern, color = color, renderer = renderer, size = 36.dp, speed = speed)
                }
            },
            supportingContent = {
                // Pattern on its own line; only conditions overridden from the Conditions page get a chip.
                val chips = buildList {
                    when (faceDownMode) {
                        FaceDownMode.INHERIT -> Unit
                        FaceDownMode.ALWAYS -> add(ConditionChip(Icons.Rounded.ScreenRotation, R.string.rule_trigger_always, lights = true))
                        FaceDownMode.ONLY_FACE_DOWN -> add(ConditionChip(Icons.Rounded.ScreenRotation, R.string.rule_trigger_face_down, lights = false))
                    }
                    when (dndMode) {
                        DndMode.INHERIT -> Unit
                        DndMode.ALWAYS -> add(ConditionChip(Icons.Rounded.DoNotDisturbOn, R.string.rule_dnd_always, lights = true))
                        DndMode.SKIP -> add(ConditionChip(Icons.Rounded.DoNotDisturbOn, R.string.rule_dnd_skip, lights = false))
                    }
                    when (quietHoursMode) {
                        QuietHoursMode.INHERIT -> Unit
                        QuietHoursMode.ALWAYS -> add(ConditionChip(Icons.Rounded.Bedtime, R.string.rule_quiet_hours_always, lights = true))
                        QuietHoursMode.SKIP -> add(ConditionChip(Icons.Rounded.Bedtime, R.string.rule_quiet_hours_skip, lights = false))
                    }
                }
                Column(
                    modifier = Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AnimatedText(text = subtitle ?: stringResource(pattern.titleRes))
                    if (chips.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            chips.forEach { ConditionChipView(it) }
                        }
                    }
                }
            },
            trailingContent = onToggle?.let { toggle ->
                { Switch(checked = isEnabled, onCheckedChange = toggle) }
            }
        ) {
            Text(title)
        }
        if (onDelete != null) {
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.rule_delete_cd)) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    }
                )
            }
        }
    }
}

private data class ConditionChip(val icon: ImageVector, @StringRes val labelRes: Int, val lights: Boolean)

/**
 * Small read-only badge for one overridden condition. Tertiary when the rule lights anyway,
 * muted when it stays dark; the label spells the direction out too so colour isn't the only cue.
 */
@Composable
private fun ConditionChipView(chip: ConditionChip) {
    Surface(
        shape = CircleShape,
        color = if (chip.lights) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (chip.lights) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(chip.icon, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(text = stringResource(chip.labelRes), style = MaterialTheme.typography.labelMedium)
        }
    }
}

/**
 * Text that cross-fades and resizes with the expressive motion scheme when its content changes.
 * [clip] keeps text that gains lines inside its growing bounds, so it doesn't spill over whatever
 * sits below until that has moved out of the way.
 */
@Composable
fun AnimatedText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    clip: Boolean = false
) {
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    AnimatedContent(
        targetState = text,
        modifier = modifier,
        transitionSpec = {
            fadeIn(effects).togetherWith(fadeOut(effects))
                .using(SizeTransform(clip = clip) { _, _ -> spatial })
        },
        label = "animatedText"
    ) { value ->
        Text(text = value, style = style, color = color)
    }
}

/**
 * Group title, with an optional trailing control such as [RuleSortButton]. A [description] saying
 * what the group is goes under it as plain text: cards ([EmptyRuleHint]) are for empty groups and
 * warnings, not for describing a section.
 */
@Composable
fun RuleGroupHeader(text: String, description: String? = null, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            action?.invoke()
        }
        description?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Shows a custom-rule list's current order; tapping opens the choices, current one ticked.
 * [forContacts] labels name sorts as first name, beside the last-name options.
 */
@Composable
fun RuleSortButton(
    sort: RuleSort,
    options: List<RuleSort>,
    forContacts: Boolean,
    onSortChange: (RuleSort) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    fun RuleSort.label() = if (forContacts) contactTitleRes else titleRes
    Box {
        TextButton(onClick = { menuOpen = true }, shapes = ButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(sort.label()), maxLines = 1)
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.label())) },
                    trailingIcon = if (option == sort) {
                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                    } else null,
                    onClick = {
                        menuOpen = false
                        onSortChange(option)
                    }
                )
            }
        }
    }
}

@Composable
fun EmptyRuleHint(text: String, icon: ImageVector) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        ),
        shapes = ListItemDefaults.shapes(shape = MaterialTheme.shapes.large),
        // Keeps the icon level with hints that wrap onto more than one line.
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun AddRuleButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(text)
    }
}

/**
 * A group's rules in segmented rows, or its hint when there are none. A rule added on its own
 * grows in, and a deleted one shrinks away from where it was; a whole list arriving at once (the
 * settings loading) just appears.
 */
@Composable
internal fun <T> AnimatedRuleList(
    rules: List<T>,
    keyOf: (T) -> Any,
    emptyHint: @Composable () -> Unit,
    item: @Composable (index: Int, count: Int, rule: T) -> Unit
) {
    val memory = remember { RuleListMemory<T>() }
    var exitsFinished by remember { mutableIntStateOf(0) }
    exitsFinished // Read, so a finished exit recomposes the list without it.
    val shown = memory.merge(rules, keyOf)
    val enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
        fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec())
    val exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
        fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())

    Column {
        AnimatedVisibility(visible = rules.isEmpty(), enter = enter, exit = exit) { emptyHint() }
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            shown.forEachIndexed { index, (isLeaving, rule) ->
                val ruleKey = keyOf(rule)
                key(ruleKey) {
                    val visibility = remember { MutableTransitionState(ruleKey != memory.arriving) }
                    visibility.targetState = !isLeaving
                    AnimatedVisibility(visibleState = visibility, enter = enter, exit = exit) {
                        item(index, shown.size, rule)
                    }
                    if (isLeaving && visibility.isIdle && !visibility.currentState) {
                        LaunchedEffect(Unit) {
                            memory.leaving.removeAll { keyOf(it.second) == ruleKey }
                            exitsFinished++
                        }
                    }
                }
            }
        }
    }
}

/** What [AnimatedRuleList] needs from the last list it was given. */
private class RuleListMemory<T> {
    private var previous: List<T>? = null
    /** Deleted rules still shrinking away, with the position each had. */
    val leaving = mutableListOf<Pair<Int, T>>()
    /** The key of a rule that was added on its own, so it grows in. */
    var arriving: Any? = null
        private set

    /** The rules to lay out, each paired with whether it's leaving. */
    fun merge(rules: List<T>, keyOf: (T) -> Any): List<Pair<Boolean, T>> {
        val old = previous
        if (old != null && rules !== old) {
            val now = rules.mapTo(HashSet(), keyOf)
            val before = old.mapTo(HashSet(), keyOf)
            leaving.removeAll { keyOf(it.second) in now }
            old.forEachIndexed { index, rule -> if (keyOf(rule) !in now) leaving += index to rule }
            arriving = rules.filter { keyOf(it) !in before }.singleOrNull()?.let(keyOf)
        }
        previous = rules
        val merged = rules.mapTo(ArrayList()) { false to it }
        leaving.sortedBy { it.first }.forEach { (index, rule) ->
            merged.add(index.coerceAtMost(merged.size), true to rule)
        }
        return merged
    }
}

/** A ring badge playing [frameAt], on the clock the pattern badges share. */
@Composable
internal fun AnimatedFramesBadge(size: Dp, frameAt: (Long) -> IntArray) {
    val currentFrameAt by rememberUpdatedState(frameAt)
    var frames by remember { mutableStateOf(IntArray(8)) }
    LaunchedEffect(Unit) {
        while (isActive) {
            frames = currentFrameAt(SystemClock.uptimeMillis())
            delay(33)
        }
    }
    DiffusedRingPreview(
        frames = frames,
        modifier = Modifier
            .size(size)
            .clip(CircleShape),
        size = size
    )
}

/**
 * A timer of [COUNTDOWN_PREVIEW_TOTAL_MS] counting down, sped up to run in a few seconds, then a
 * moment dark before it starts again: how a progress-only rule looks while a timer runs.
 */
internal fun countdownPreviewFrame(elapsedMs: Long): IntArray {
    val t = elapsedMs.mod(COUNTDOWN_PREVIEW_RUN_MS + COUNTDOWN_PREVIEW_PAUSE_MS)
    val remaining = COUNTDOWN_PREVIEW_TOTAL_MS - t * (COUNTDOWN_PREVIEW_TOTAL_MS / COUNTDOWN_PREVIEW_RUN_MS)
    return CountdownRing.frame(COUNTDOWN_PREVIEW_TOTAL_MS, remaining, 8)
}

// Long enough for the red final lap, played 16 times faster.
private const val COUNTDOWN_PREVIEW_TOTAL_MS = 160_000L
private const val COUNTDOWN_PREVIEW_RUN_MS = 10_000L
private const val COUNTDOWN_PREVIEW_PAUSE_MS = 1_000L

/**
 * For a rule that lights for notifications and progress: whether, [elapsedMs] in, its preview is
 * on the countdown rather than the pattern. It plays the pattern for a few seconds, then one
 * countdown, in turn.
 */
internal fun previewShowsCountdown(elapsedMs: Long): Boolean =
    elapsedMs.mod(PATTERN_THEN_COUNTDOWN_MS) >= PATTERN_TURN_MS

/** The countdown's frame [elapsedMs] in, during [previewShowsCountdown]'s countdown turn. */
internal fun countdownTurnFrame(elapsedMs: Long): IntArray =
    countdownPreviewFrame(elapsedMs.mod(PATTERN_THEN_COUNTDOWN_MS) - PATTERN_TURN_MS)

/** One frame of [pattern] [elapsedMs] in, as the list badges draw it. */
internal fun badgePatternFrame(renderer: PatternRenderer, pattern: PatternMode, color: Long, speed: Float, elapsedMs: Long): IntArray =
    renderer.renderFrame(
        pattern = pattern.id,
        colorLong = color,
        brightness = 1.0f,
        speedMs = pattern.speedMs(speed),
        elapsedTimeMs = elapsedMs,
        ledCount = 8
    )

private const val PATTERN_TURN_MS = 5_000L
private const val PATTERN_THEN_COUNTDOWN_MS = PATTERN_TURN_MS + COUNTDOWN_PREVIEW_RUN_MS + COUNTDOWN_PREVIEW_PAUSE_MS

@Composable
fun AnimatedRingBadge(
    pattern: PatternMode,
    color: Long,
    renderer: PatternRenderer,
    size: Dp,
    animate: Boolean = true,
    speed: Float = DEFAULT_SPEED
) {
    var miniFrames by remember { mutableStateOf(IntArray(8)) }
    val shouldAnimate = animate && pattern != PatternMode.OFF && pattern != PatternMode.SOLID

    LaunchedEffect(pattern, color, shouldAnimate, speed) {
        val loopMs = pattern.speedMs(speed)
        fun frame(elapsed: Long) = renderer.renderFrame(
            pattern = pattern.id,
            colorLong = color,
            brightness = 1.0f,
            speedMs = loopMs,
            elapsedTimeMs = elapsed,
            ledCount = 8
        )
        if (!shouldAnimate) {
            miniFrames = frame(0L)
            return@LaunchedEffect
        }
        // One clock shared by every badge, so a rule added later runs in step with the rest
        // instead of starting its cycle from zero.
        while (isActive) {
            miniFrames = frame(SystemClock.uptimeMillis())
            delay(33)
        }
    }

    DiffusedRingPreview(
        frames = miniFrames,
        modifier = Modifier
            .size(size)
            .clip(CircleShape),
        size = size
    )
}

/**
 * Brightness in [stepPercent] steps from [MIN_BRIGHTNESS] to full, with the current value on the
 * right. [titleStyle] lets the title match the labels around it.
 */
@Composable
internal fun BrightnessSlider(
    brightness: Float,
    onBrightnessChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = LocalTextStyle.current,
    stepPercent: Int = 10
) {
    Column(modifier = modifier) {
        SliderHeader(
            title = stringResource(R.string.brightness_title),
            value = stringResource(R.string.brightness_value, (brightness * 100).roundToInt()),
            titleStyle = titleStyle
        )
        Slider(
            state = rememberHeldSliderState(brightness, MIN_BRIGHTNESS..1f, brightnessSteps(stepPercent)),
            onValueChange = { onBrightnessChange(snapBrightness(it, stepPercent)) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** [BrightnessSlider] for a look that moves between a dimmest and a brightest level. */
@Composable
internal fun BrightnessRangeSlider(
    dimmest: Float,
    brightest: Float,
    onRangeChange: (dimmest: Float, brightest: Float) -> Unit,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = LocalTextStyle.current,
    stepPercent: Int = 10
) {
    Column(modifier = modifier) {
        SliderHeader(
            title = stringResource(R.string.brightness_title),
            value = stringResource(
                R.string.brightness_range_value,
                (dimmest * 100).roundToInt(),
                (brightest * 100).roundToInt()
            ),
            titleStyle = titleStyle
        )
        val steps = brightnessSteps(stepPercent)
        // Held like [rememberHeldSliderState]: drags go up through onRangeChange and come back down.
        val rangeState = remember(steps) { RangeSliderState(dimmest, brightest, steps, MIN_BRIGHTNESS..1f) }
        if (dimmest > rangeState.endValue) {
            rangeState.endValue = brightest
            rangeState.startValue = dimmest
        } else {
            rangeState.startValue = dimmest
            rangeState.endValue = brightest
        }
        RangeSlider(
            state = rangeState,
            onValueChange = { range ->
                onRangeChange(snapBrightness(range.start, stepPercent), snapBrightness(range.endInclusive, stepPercent))
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * How fast a pattern plays, from [MIN_SPEED] to [MAX_SPEED] times its own pace in quarter steps.
 * Faded and locked when not [enabled], for looks that don't move.
 */
@Composable
internal fun SpeedSlider(
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = LocalTextStyle.current
) {
    val alpha by animateFloatAsState(
        targetValue = if (enabled) 1f else DISABLED_ALPHA,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "speedAlpha"
    )
    Column(modifier = modifier.alpha(alpha)) {
        SliderHeader(
            title = stringResource(R.string.speed_title),
            value = stringResource(R.string.speed_value, SPEED_FORMAT.format(speed.toDouble())),
            titleStyle = titleStyle
        )
        Slider(
            state = rememberHeldSliderState(
                value = speed,
                valueRange = MIN_SPEED..MAX_SPEED,
                steps = ((MAX_SPEED - MIN_SPEED) * SPEED_STOPS_PER_UNIT).roundToInt() - 1
            ),
            onValueChange = { onSpeedChange((it * SPEED_STOPS_PER_UNIT).roundToInt() / SPEED_STOPS_PER_UNIT) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * A [SliderState] that shows [value] and nothing else. Drags go to the slider's onValueChange and
 * only move the thumb once they come back as a new [value], so the setting stays the one source.
 */
@Composable
internal fun rememberHeldSliderState(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0
): SliderState {
    val state = remember(steps, valueRange) { SliderState(value, steps, valueRange) }
    state.value = value
    return state
}

// Quarter steps: 0.5x, 0.75x, 1x ... 2x.
private const val SPEED_STOPS_PER_UNIT = 4f
internal const val DISABLED_ALPHA = 0.38f

// "1x", "1.25x", "0.5x": no trailing zeros, in the user's own decimal separator.
private val SPEED_FORMAT = DecimalFormat("0.##")

@Composable
internal fun SliderHeader(title: String, value: String, titleStyle: TextStyle) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = title, style = titleStyle)
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * A segmented row with a switch, and optionally a control that expands inside the same row
 * while the setting is on (the threshold slider, the pattern cards, the fixed colour swatches).
 *
 * The text and switch are laid out directly rather than through the list item's headline and
 * trailing slots: a description long enough to wrap makes Material treat the row as a
 * three-line list item, which top-aligns the trailing slot instead of centring it.
 */
@Composable
internal fun SwitchRow(
    index: Int,
    count: Int,
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    expandedVisible: Boolean = checked,
    expandedContent: (@Composable ColumnScope.() -> Unit)? = null
) {
    SegmentedListItem(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
        },
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(title)
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = checked, onCheckedChange = null)
            }
            ExpandingContent(visible = expandedVisible, content = expandedContent)
        }
    }
}

/**
 * A segmented row whose choice is a connected button group, for settings with more than two
 * states, optionally with content that expands beneath the buttons for a given choice (the
 * quiet-hours window when "stay dark" is chosen).
 */
@Composable
internal fun <T> OptionsRow(
    index: Int,
    count: Int,
    title: String,
    description: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
    expandedVisible: Boolean = false,
    expandedContent: (@Composable ColumnScope.() -> Unit)? = null
) {
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.alpha(if (enabled) 1f else DISABLED_ALPHA),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(title)
            AnimatedText(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ConnectedChoice(
                options = options,
                selected = selected,
                onSelect = onSelect,
                enabled = enabled,
                modifier = Modifier.padding(top = 10.dp)
            )
            ExpandingContent(visible = expandedVisible, content = expandedContent)
        }
    }
}

/** Connected toggle-button strip shared by segmented option rows, preview cards, and the rule editor. */
@Composable
internal fun <T> ConnectedChoice(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ToggleButtonColors = ToggleButtonDefaults.colors(
        // The surrounding container is surfaceContainer, which the default unchecked
        // button colour matches, leaving unselected options invisible.
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ),
    contentPadding: PaddingValues = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        options.forEachIndexed { optionIndex, (option, label) ->
            ToggleButton(
                checked = selected == option,
                onCheckedChange = { onSelect(option) },
                enabled = enabled,
                modifier = Modifier
                    .weight(1f)
                    .semantics { role = Role.RadioButton },
                colors = colors,
                shapes = when (optionIndex) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = contentPadding
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Fade-and-expand reveal used inside rows and editors, with the same motion the section bodies use. */
@Composable
internal fun ExpandingContent(
    visible: Boolean,
    content: (@Composable ColumnScope.() -> Unit)?
) {
    if (content == null) return
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(effects) + expandVertically(spatial),
        exit = fadeOut(effects) + shrinkVertically(spatial)
    ) {
        // Blocks inside a row get the same room between them as the split ring's settings.
        Column(
            modifier = Modifier.padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content
        )
    }
}

@StringRes
internal fun FaceDownMode.optionTitleRes(): Int = when (this) {
    FaceDownMode.INHERIT -> R.string.dialog_orientation_default
    FaceDownMode.ALWAYS -> R.string.dialog_orientation_always
    FaceDownMode.ONLY_FACE_DOWN -> R.string.dialog_orientation_face_down
}

@StringRes
internal fun FaceDownMode.optionDescRes(): Int = when (this) {
    FaceDownMode.INHERIT -> R.string.dialog_orientation_desc_default
    FaceDownMode.ALWAYS -> R.string.dialog_orientation_desc_always
    FaceDownMode.ONLY_FACE_DOWN -> R.string.dialog_orientation_desc_face_down
}

@StringRes
internal fun DndMode.optionTitleRes(): Int = when (this) {
    DndMode.INHERIT -> R.string.dialog_mode_default
    DndMode.ALWAYS -> R.string.dialog_mode_always
    DndMode.SKIP -> R.string.dialog_mode_skip
}

@StringRes
internal fun DndMode.optionDescRes(): Int = when (this) {
    DndMode.INHERIT -> R.string.dialog_dnd_desc_default
    DndMode.ALWAYS -> R.string.dialog_dnd_desc_always
    DndMode.SKIP -> R.string.dialog_dnd_desc_skip
}

@StringRes
internal fun QuietHoursMode.optionTitleRes(): Int = when (this) {
    QuietHoursMode.INHERIT -> R.string.dialog_mode_default
    QuietHoursMode.ALWAYS -> R.string.dialog_mode_always
    QuietHoursMode.SKIP -> R.string.dialog_mode_skip
}

@StringRes
internal fun QuietHoursMode.optionDescRes(): Int = when (this) {
    QuietHoursMode.INHERIT -> R.string.dialog_quiet_hours_desc_default
    QuietHoursMode.ALWAYS -> R.string.dialog_quiet_hours_desc_always
    QuietHoursMode.SKIP -> R.string.dialog_quiet_hours_desc_skip
}

/** Start and end time buttons for a per-rule or per-feature quiet-hours override. */
@Composable
internal fun QuietWindowButtons(
    startMinutes: Int,
    endMinutes: Int,
    onEditStart: () -> Unit,
    onEditEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = onEditStart,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(
                stringResource(
                    R.string.conditions_quiet_hours_button,
                    stringResource(R.string.conditions_quiet_hours_start),
                    formatClockMinutes(context, startMinutes)
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        OutlinedButton(
            onClick = onEditEnd,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(
                stringResource(
                    R.string.conditions_quiet_hours_button,
                    stringResource(R.string.conditions_quiet_hours_end),
                    formatClockMinutes(context, endMinutes)
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Stops between the slider's ends, one per [stepPercent]. */
private fun brightnessSteps(stepPercent: Int): Int =
    ((1f - MIN_BRIGHTNESS) * 100).roundToInt() / stepPercent - 1

private fun snapBrightness(value: Float, stepPercent: Int): Float =
    (value * 100 / stepPercent).roundToInt() * stepPercent / 100f

private const val SWATCHES_PER_ROW = 5

/**
 * The preset [PALETTE] plus a custom swatch that opens [ColorPickerDialog]. The custom swatch
 * takes on the chosen colour whenever it isn't one of the presets. Selection is only shown
 * while [enabled], so an auto colour never looks like a manual pick.
 */
@Composable
internal fun ColorSwatchGrid(
    selectedColor: Long,
    enabled: Boolean,
    onSelect: (Long) -> Unit
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val isCustom = selectedColor !in PALETTE
    val slots = PALETTE.size + 1
    Column(
        modifier = Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        for (rowStart in 0 until slots step SWATCHES_PER_ROW) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                for (i in rowStart until rowStart + SWATCHES_PER_ROW) {
                    when {
                        i < PALETTE.size -> {
                            val c = PALETTE[i]
                            ColorSwatch(
                                color = c,
                                selected = enabled && selectedColor == c,
                                enabled = enabled,
                                onClick = { onSelect(c) }
                            )
                        }
                        i == PALETTE.size -> CustomColorSwatch(
                            customColor = if (enabled && isCustom) selectedColor else null,
                            enabled = enabled,
                            onClick = { showPicker = true }
                        )
                        // Keeps the last row's swatches in the same columns as the rows above.
                        else -> Spacer(Modifier.size(48.dp))
                    }
                }
            }
        }
    }
    if (showPicker) {
        ColorPickerDialog(
            initialColor = selectedColor,
            onDismiss = { showPicker = false },
            onConfirm = {
                showPicker = false
                onSelect(it)
            }
        )
    }
}

/** A full hue sweep, so the custom swatch reads as "any colour" rather than one more preset. */
private val HUE_SWEEP = Brush.sweepGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) })

/**
 * Sits after the presets with a hue ring and palette icon, so it always reads as "pick your own".
 * Filled with [customColor] once one is chosen (and selected, like a preset), grey until then.
 */
@Composable
private fun CustomColorSwatch(
    customColor: Long?,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val selected = customColor != null
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.12f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "customSwatchScale"
    )
    val fill = customColor?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceContainerHighest
    Box(
        modifier = Modifier
            .size(48.dp)
            .scale(scale)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .border(3.dp, HUE_SWEEP, CircleShape)
            .padding(5.dp)
            .clip(CircleShape)
            .background(fill),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.Palette,
            contentDescription = stringResource(R.string.dialog_custom_color),
            modifier = Modifier.size(20.dp),
            tint = when {
                customColor == null -> MaterialTheme.colorScheme.onSurfaceVariant
                fill.luminance() > 0.5f -> Color.Black
                else -> Color.White
            }
        )
    }
}

private fun toHex(color: Long): String = "%06X".format(color and 0xFFFFFFL)

/**
 * Keeps only hex digits from typed or pasted text, so "#ff8800", "FF8800" and an ARGB
 * "#FFFF8800" all end up as "FF8800".
 */
internal fun parseHexInput(raw: String): String {
    val digits = raw.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }
    return if (digits.length == 8) digits.drop(2) else digits.take(6)
}

@Composable
private fun ColorPickerDialog(
    initialColor: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    val controller = rememberColorPickerController()
    var picked by rememberSaveable { mutableLongStateOf(initialColor) }
    // What's in the hex field, which may be half-typed; [picked] only follows complete codes.
    var hexText by rememberSaveable { mutableStateOf(toHex(initialColor)) }
    // Read once so the wheel reopens where it was after a rotation or fold.
    val startColor = remember { Color(picked) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copyLabel = stringResource(R.string.dialog_custom_color)
    // A square wheel as wide as the dialog allows, but short enough for landscape and the cover screen.
    val containerSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val windowHeight = with(density) { containerSize.height.toDp() }
    val windowWidth = with(density) { containerSize.width.toDp() }
    val maxWheelWidth = (windowWidth - 96.dp).coerceAtLeast(160.dp)
    val wheelSize = minOf(windowHeight * 0.45f, maxWheelWidth, 280.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_custom_color)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                HsvColorPicker(
                    modifier = Modifier.size(wheelSize),
                    controller = controller,
                    initialColor = startColor,
                    onColorChanged = { envelope ->
                        // The wheel reports the initial colour too; only a touch changes the pick,
                        // so confirming untouched keeps a preset exactly.
                        if (envelope.fromUser) {
                            picked = (envelope.color.toArgb().toLong() and 0xFFFFFFL) or 0xFF000000L
                            hexText = toHex(picked)
                        }
                    }
                )
                OutlinedTextField(
                    value = hexText,
                    onValueChange = { raw ->
                        hexText = parseHexInput(raw)
                        if (hexText.length == 6) {
                            picked = hexText.toLong(16) or 0xFF000000L
                            // Not from the user, so the wheel's echo doesn't overwrite the exact code.
                            controller.selectByColor(Color(picked), fromUser = false)
                        }
                    },
                    label = { Text(stringResource(R.string.dialog_custom_color_hex)) },
                    prefix = { Text("#") },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(picked))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        )
                    },
                    trailingIcon = {
                        IconButton(onClick = {
                            scope.launch {
                                clipboard.setClipEntry(
                                    ClipEntry(ClipData.newPlainText(copyLabel, "#${toHex(picked)}"))
                                )
                            }
                        }) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.dialog_custom_color_copy)
                            )
                        }
                    },
                    isError = hexText.length != 6,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = HiLightTheme.DialogCardShape
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(picked) },
                enabled = hexText.length == 6,
                shapes = ButtonDefaults.shapes()
            ) {
                Text(stringResource(R.string.dialog_btn_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.dialog_btn_cancel))
            }
        }
    )
}

@Preview(name = "Rule components", showBackground = true, widthDp = 390)
@Composable
private fun RuleComponentsPreview() {
    val renderer = PatternRenderer()
    HiLightPlusTheme {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SectionHero(title = "Call lights", statusText = "On · 3 rules", checked = true, onCheckedChange = {})
            SectionHero(title = "Notification lights", statusText = "Off", checked = false, onCheckedChange = {})
            SectionOffHint(stringResource(R.string.section_off_hint))
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                RuleListItem(0, 3, "Sarah Connor", PatternMode.PULSE, 0xFFEA4335, FaceDownMode.INHERIT, renderer, true, {}, {}, {})
                RuleListItem(1, 3, "Mom", PatternMode.BREATHE, 0xFFFF007F, FaceDownMode.ONLY_FACE_DOWN, renderer, false, {}, {}, {})
                RuleListItem(
                    2, 3, "Unknown numbers", PatternMode.WAVE, 0xFFFBBC05, FaceDownMode.ALWAYS, renderer, true, {}, {},
                    dndMode = DndMode.SKIP,
                    quietHoursMode = QuietHoursMode.ALWAYS
                )
            }
            EmptyRuleHint("No caller rules.",Icons.Rounded.Lightbulb)
            AddRuleButton("Add contact", Icons.Rounded.Lightbulb, onClick = {})
        }
    }
}

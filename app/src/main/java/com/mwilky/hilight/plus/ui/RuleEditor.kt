@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalLayoutApi::class
)

package com.mwilky.hilight.plus.ui

import android.os.SystemClock

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.mwilky.hilight.plus.AppLightFor
import com.mwilky.hilight.plus.DEFAULT_BRIGHTNESS
import com.mwilky.hilight.plus.DEFAULT_SPEED
import com.mwilky.hilight.plus.DndMode
import com.mwilky.hilight.plus.FaceDownMode
import com.mwilky.hilight.plus.PatternMode
import com.mwilky.hilight.plus.QuietHoursMode
import com.mwilky.hilight.plus.R
import com.mwilky.hilight.plus.RuleStyle
import com.mwilky.hilight.plus.SeenChannel
import com.mwilky.hilight.plus.TextMatch
import com.mwilky.hilight.plus.TextMatchField
import com.mwilky.hilight.plus.TextMatchType
import com.mwilky.hilight.plus.core.PatternRenderer
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TEST_DURATION_MS = 4000L

private val StringSetSaver: Saver<Set<String>, Any> = listSaver(
    save = { it.toList() },
    restore = { it.toSet() }
)

private val NullableTextMatchSaver: Saver<TextMatch?, Any> = listSaver(
    save = { match ->
        if (match == null) emptyList()
        else listOf(match.field.name, match.type.name, match.text, match.packageName, match.appName)
    },
    restore = { list ->
        if (list.isEmpty()) null
        else TextMatch(
            field = runCatching { TextMatchField.valueOf(list[0] as String) }.getOrDefault(TextMatchField.MESSAGE),
            type = runCatching { TextMatchType.valueOf(list[1] as String) }.getOrDefault(TextMatchType.CONTAINS),
            text = list[2] as String,
            packageName = list[3] as String?,
            appName = list[4] as String?
        )
    }
)

data class RuleEditorResult(
    val pattern: PatternMode,
    val color: Long,
    val faceDown: FaceDownMode,
    val autoColor: Boolean,
    val dndMode: DndMode,
    val quietHoursMode: QuietHoursMode,
    val quietHoursStartMinutes: Int?,
    val quietHoursEndMinutes: Int?,
    val brightness: Float,
    val speed: Float,
    val textMatch: TextMatch? = null,
    val excludedChannelIds: Set<String> = emptySet(),
    val lightFor: AppLightFor = AppLightFor.NOTIFICATIONS
) {
    fun toRuleStyle() = RuleStyle(
        pattern = pattern,
        color = color,
        faceDown = faceDown,
        dndMode = dndMode,
        quietHoursMode = quietHoursMode,
        quietHoursStartMinutes = quietHoursStartMinutes,
        quietHoursEndMinutes = quietHoursEndMinutes,
        brightness = brightness,
        speed = speed
    )
}

/**
 * The editor's pattern picker, a short row per group, so it never becomes one long row. The DND
 * looks are only offered to the DND indicator and the camera looks to the recording light, each
 * shown first there.
 */
enum class PatternGroup(val titleRes: Int, val patterns: List<PatternMode>) {
    DND(
        R.string.pattern_group_dnd,
        listOf(PatternMode.DND_MINUS, PatternMode.DND_CRESCENT, PatternMode.DND_SLEEP, PatternMode.DND_SNOOZE, PatternMode.DND_GLANCE, PatternMode.DND_DRIFT)
    ),
    SIMPLE(R.string.pattern_group_simple, listOf(PatternMode.SOLID, PatternMode.BREATHE, PatternMode.PULSE, PatternMode.BEACON)),
    MOTION(
        R.string.pattern_group_motion,
        listOf(PatternMode.WAVE, PatternMode.COMET, PatternMode.ORBIT, PatternMode.RIPPLE, PatternMode.SPARKLE, PatternMode.RAINBOW)
    ),
    GEMINI(R.string.pattern_group_gemini, listOf(PatternMode.GEMINI_LISTENING, PatternMode.GEMINI_THINKING, PatternMode.GEMINI_REPLYING)),
    CAMERA(
        R.string.pattern_group_camera,
        listOf(PatternMode.CAMERA_DOT, PatternMode.CAMERA_BLINK, PatternMode.CAMERA_GLOW, PatternMode.CAMERA_HEARTBEAT)
    );

    companion object {
        val RULES = listOf(SIMPLE, MOTION, GEMINI)
        val DND_INDICATOR = listOf(DND, SIMPLE, MOTION, GEMINI)
        val CAMERA_LIGHT = listOf(CAMERA, SIMPLE, MOTION, GEMINI)
    }
}

internal val PALETTE = listOf(
    0xFF4285F4, // Google Blue
    0xFFEA4335, // Google Red
    0xFFFBBC05, // Google Yellow
    0xFF34A853, // Google Green
    0xFFFF007F, // Neon Pink
    0xFF8A2BE2, // Purple
    0xFF00E5FF, // Cyan
    0xFFFFFFFF  // Pure White
)

/**
 * Full-screen Look / When editor for a call or notification rule.
 */
@Composable
fun CustomRuleDialog(
    title: String,
    initialColor: Long,
    initialPattern: PatternMode,
    renderer: PatternRenderer,
    isConnected: Boolean,
    onTestPattern: (PatternMode, Long, Long, Float, Float) -> Unit,
    onCancelTestPattern: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (RuleEditorResult) -> Unit,
    initialFaceDown: FaceDownMode = FaceDownMode.INHERIT,
    initialDnd: DndMode = DndMode.INHERIT,
    initialQuietHours: QuietHoursMode = QuietHoursMode.INHERIT,
    initialQuietStart: Int? = null,
    initialQuietEnd: Int? = null,
    defaultQuietStart: Int = 22 * 60,
    defaultQuietEnd: Int = 7 * 60,
    showAutoColorToggle: Boolean = false,
    initialAutoColor: Boolean = true,
    autoExtractedColor: Long? = null,
    initialBrightness: Float = DEFAULT_BRIGHTNESS,
    initialSpeed: Float = DEFAULT_SPEED,
    showDndChoice: Boolean = true,
    showWhenSection: Boolean = true,
    patternGroups: List<PatternGroup> = PatternGroup.RULES,
    initialTextMatch: TextMatch? = null,
    channels: List<SeenChannel>? = null,
    initialExcludedChannels: Set<String> = emptySet(),
    initialLightFor: AppLightFor = AppLightFor.NOTIFICATIONS
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        // The dialog has its own window, so the Activity's edge-to-edge bar appearance does not apply.
        val view = LocalView.current
        val isDark = isSystemInDarkTheme()
        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
        RuleEditorContent(
            title = title,
            initialColor = initialColor,
            initialPattern = initialPattern,
            renderer = renderer,
            isConnected = isConnected,
            onTestPattern = onTestPattern,
            onCancelTestPattern = onCancelTestPattern,
            onDismiss = onDismiss,
            onSave = onSave,
            initialFaceDown = initialFaceDown,
            initialDnd = initialDnd,
            initialQuietHours = initialQuietHours,
            initialQuietStart = initialQuietStart,
            initialQuietEnd = initialQuietEnd,
            defaultQuietStart = defaultQuietStart,
            defaultQuietEnd = defaultQuietEnd,
            showAutoColorToggle = showAutoColorToggle,
            initialAutoColor = initialAutoColor,
            autoExtractedColor = autoExtractedColor,
            initialBrightness = initialBrightness,
            initialSpeed = initialSpeed,
            showDndChoice = showDndChoice,
            showWhenSection = showWhenSection,
            patternGroups = patternGroups,
            initialTextMatch = initialTextMatch,
            channels = channels,
            initialExcludedChannels = initialExcludedChannels,
            initialLightFor = initialLightFor
        )
    }
}

@Composable
private fun RuleEditorContent(
    title: String,
    initialColor: Long,
    initialPattern: PatternMode,
    renderer: PatternRenderer,
    isConnected: Boolean,
    onTestPattern: (PatternMode, Long, Long, Float, Float) -> Unit,
    onCancelTestPattern: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (RuleEditorResult) -> Unit,
    initialFaceDown: FaceDownMode,
    initialDnd: DndMode,
    initialQuietHours: QuietHoursMode,
    initialQuietStart: Int?,
    initialQuietEnd: Int?,
    defaultQuietStart: Int,
    defaultQuietEnd: Int,
    showAutoColorToggle: Boolean,
    initialAutoColor: Boolean,
    autoExtractedColor: Long?,
    initialBrightness: Float,
    initialSpeed: Float,
    // Off for the DND indicator, which only ever shows during Do Not Disturb.
    showDndChoice: Boolean = true,
    // Off for the recording light, which shows whenever recording does.
    showWhenSection: Boolean = true,
    patternGroups: List<PatternGroup> = PatternGroup.RULES,
    // Only text rules have one; it adds a Match section above the look.
    initialTextMatch: TextMatch? = null,
    // Only app rules have them; they add a Match section with the app's channels.
    channels: List<SeenChannel>? = null,
    initialExcludedChannels: Set<String> = emptySet(),
    initialLightFor: AppLightFor = AppLightFor.NOTIFICATIONS
) {
    var textMatch by rememberSaveable(initialTextMatch, stateSaver = NullableTextMatchSaver) {
        mutableStateOf(initialTextMatch)
    }
    var excludedChannels by rememberSaveable(initialExcludedChannels, stateSaver = StringSetSaver) {
        mutableStateOf(initialExcludedChannels)
    }
    var lightFor by rememberSaveable(initialLightFor) { mutableStateOf(initialLightFor) }
    // Timers and progress bars have looks of their own, so the pattern and speed don't apply.
    val progressOnly = channels != null && lightFor == AppLightFor.PROGRESS
    var isAutoColor by rememberSaveable(initialAutoColor) { mutableStateOf(initialAutoColor) }
    var selectedColor by rememberSaveable(initialColor) {
        mutableLongStateOf(
            if (showAutoColorToggle && initialAutoColor && autoExtractedColor != null) autoExtractedColor else initialColor
        )
    }
    var selectedPattern by rememberSaveable(initialPattern) { mutableStateOf(initialPattern) }
    var selectedBrightness by rememberSaveable(initialBrightness) { mutableFloatStateOf(initialBrightness) }
    var selectedSpeed by rememberSaveable(initialSpeed) { mutableFloatStateOf(initialSpeed) }
    var selectedFaceDown by rememberSaveable(initialFaceDown) { mutableStateOf(initialFaceDown) }
    var selectedDnd by rememberSaveable(initialDnd) { mutableStateOf(initialDnd) }
    var selectedQuietHours by rememberSaveable(initialQuietHours) { mutableStateOf(initialQuietHours) }
    var quietStartMinutes by rememberSaveable(initialQuietStart) { mutableStateOf(initialQuietStart) }
    var quietEndMinutes by rememberSaveable(initialQuietEnd) { mutableStateOf(initialQuietEnd) }
    val shownQuietStart = quietStartMinutes ?: defaultQuietStart
    val shownQuietEnd = quietEndMinutes ?: defaultQuietEnd
    var editingQuietStart by rememberSaveable { mutableStateOf(false) }
    var editingQuietEnd by rememberSaveable { mutableStateOf(false) }

    // Pick up an asynchronously extracted icon color when auto-color is on.
    LaunchedEffect(showAutoColorToggle, isAutoColor, autoExtractedColor) {
        if (showAutoColorToggle && isAutoColor && autoExtractedColor != null) {
            selectedColor = autoExtractedColor
        }
    }

    // One shared monotonic clock drives every ring preview in the editor.
    var clockMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = SystemClock.uptimeMillis()
        while (isActive) {
            clockMs = SystemClock.uptimeMillis() - start
            delay(33)
        }
    }

    // Test-on-LEDs: previews the current pattern/color on the physical lights.
    var isTesting by remember { mutableStateOf(false) }
    val latestCancelTest by rememberUpdatedState(onCancelTestPattern)
    // Switching to progress-only or losing the daemon connection stops an active test cleanly.
    LaunchedEffect(progressOnly, isConnected) {
        if (isTesting && (progressOnly || !isConnected)) {
            isTesting = false
            latestCancelTest()
        }
    }
    // A new pattern, colour, brightness or speed while a test plays restarts it with that look,
    // so it can be judged on the ring itself.
    LaunchedEffect(isTesting, selectedPattern, selectedColor, selectedBrightness, selectedSpeed) {
        if (!isTesting) return@LaunchedEffect
        onTestPattern(selectedPattern, selectedColor, TEST_DURATION_MS, selectedBrightness, selectedSpeed)
        delay(TEST_DURATION_MS)
        isTesting = false
    }
    DisposableEffect(Unit) {
        onDispose { latestCancelTest() }
    }
    fun toggleTest() {
        if (isTesting) latestCancelTest()
        isTesting = !isTesting
    }

    val isColorEnabled = !selectedPattern.hasFixedColors
    val canPickManualColor = isColorEnabled && (!showAutoColorToggle || !isAutoColor)
    val manualColorAlpha by animateFloatAsState(
        targetValue = if (canPickManualColor) 1.0f else 0.35f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "manualColorAlpha"
    )

    fun save() {
        onSave(
            RuleEditorResult(
                pattern = selectedPattern,
                color = selectedColor,
                faceDown = selectedFaceDown,
                autoColor = isAutoColor,
                dndMode = selectedDnd,
                quietHoursMode = selectedQuietHours,
                quietHoursStartMinutes = quietStartMinutes,
                quietHoursEndMinutes = quietEndMinutes,
                brightness = selectedBrightness,
                speed = selectedSpeed,
                textMatch = textMatch?.let { it.copy(text = it.text.trim()) },
                excludedChannelIds = excludedChannels,
                lightFor = lightFor
            )
        )
    }
    val canSave = textMatch.let { it == null || it.text.isNotBlank() }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.dialog_btn_close))
                        }
                    },
                    actions = {
                        Button(
                            onClick = { save() },
                            enabled = canSave,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Text(stringResource(R.string.dialog_btn_save))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                )
                PreviewHeader(
                    pattern = selectedPattern,
                    color = selectedColor,
                    brightness = selectedBrightness,
                    speed = selectedSpeed,
                    elapsedMs = clockMs,
                    renderer = renderer,
                    isTesting = isTesting,
                    testEnabled = isConnected,
                    onToggleTest = ::toggleTest,
                    progressOnly = progressOnly,
                    alsoProgress = channels != null && lightFor == AppLightFor.BOTH
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            textMatch?.let { match ->
                EditorSection(title = stringResource(R.string.text_rule_section_match)) {
                    TextMatchControls(match = match, onMatchChange = { textMatch = it })
                }
            }
            channels?.let { seen ->
                EditorSection(title = stringResource(R.string.text_rule_section_match)) {
                    ChoiceGroup(
                        title = stringResource(R.string.dialog_light_for_title),
                        description = stringResource(
                            when (lightFor) {
                                AppLightFor.NOTIFICATIONS -> R.string.dialog_light_for_desc_notifications
                                AppLightFor.PROGRESS -> R.string.dialog_light_for_desc_progress
                                AppLightFor.BOTH -> R.string.dialog_light_for_desc_both
                            }
                        ),
                        options = AppLightFor.entries.map { mode ->
                            mode to stringResource(
                                when (mode) {
                                    AppLightFor.NOTIFICATIONS -> R.string.dialog_light_for_notifications
                                    AppLightFor.PROGRESS -> R.string.dialog_light_for_progress
                                    AppLightFor.BOTH -> R.string.dialog_light_for_both
                                }
                            )
                        },
                        selected = lightFor,
                        onSelect = { lightFor = it }
                    )
                    ChannelControls(channels = seen, excluded = excludedChannels, onExcludedChange = { excludedChannels = it })
                }
            }

            EditorSection(title = stringResource(R.string.dialog_section_look)) {
                // The pattern and colour go together for a progress-only rule, in step with the
                // description above changing, so the section shrinks in one movement.
                Column {
                    AnimatedVisibility(
                        visible = !progressOnly,
                        enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                            fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                        exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                            fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())
                    ) {
                        Column(
                            modifier = Modifier.padding(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.dialog_pattern_label),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            // One short row per group under its own heading, rather than one long row.
                            patternGroups.forEach { group ->
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = stringResource(group.titleRes),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                    // Rows all start at the same edge; one only opens scrolled when the
                                    // rule's pattern would otherwise be out of view.
                                    val listState = rememberLazyListState(
                                        initialFirstVisibleItemIndex = (group.patterns.indexOf(initialPattern) - (PATTERN_CARDS_IN_VIEW - 1)).coerceAtLeast(0)
                                    )
                                    // Inset rather than padded inside, so cards scrolling past are cut off at
                                    // the section's margin, in line with everything else in it.
                                    LazyRow(
                                        state = listState,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(PATTERN_CARD_GAP)
                                    ) {
                                        items(group.patterns, key = { it.id }) { p ->
                                            PatternCard(
                                                pattern = p,
                                                title = stringResource(p.cardTitleRes),
                                                color = selectedColor,
                                                selected = selectedPattern == p,
                                                elapsedMs = clockMs,
                                                renderer = renderer,
                                                onClick = { selectedPattern = p }
                                            )
                                        }
                                    }
                                }
                            }
                            if (showAutoColorToggle) {
                                val setAutoColor: (Boolean) -> Unit = { auto ->
                                    isAutoColor = auto
                                    if (auto && autoExtractedColor != null) {
                                        selectedColor = autoExtractedColor
                                    }
                                }
                                ListItem(
                                    onClick = { setAutoColor(!isAutoColor) },
                                    enabled = isColorEnabled,
                                    modifier = Modifier
                                        .padding(horizontal = 16.dp)
                                        .semantics { role = Role.Switch },
                                    shapes = ListItemDefaults.shapes(),
                                    colors = ListItemDefaults.colors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ),
                                    supportingContent = { Text(stringResource(R.string.dialog_auto_color_desc)) },
                                    trailingContent = {
                                        Switch(
                                            checked = isAutoColor,
                                            onCheckedChange = null,
                                            enabled = isColorEnabled
                                        )
                                    }
                                ) {
                                    Text(stringResource(R.string.dialog_auto_color_title))
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .alpha(manualColorAlpha),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = if (showAutoColorToggle && isAutoColor) {
                                        stringResource(R.string.dialog_color_auto_label)
                                    } else {
                                        stringResource(R.string.dialog_color_label)
                                    },
                                    style = MaterialTheme.typography.labelLarge
                                )
                                ColorSwatchGrid(
                                    selectedColor = selectedColor,
                                    enabled = canPickManualColor,
                                    onSelect = { selectedColor = it }
                                )
                            }
                        }
                    }
                    BrightnessSlider(
                        brightness = selectedBrightness,
                        onBrightnessChange = { selectedBrightness = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        titleStyle = MaterialTheme.typography.labelLarge
                    )
                    AnimatedVisibility(
                        visible = !progressOnly,
                        enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                            fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                        exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                            fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())
                    ) {
                        SpeedSlider(
                            speed = selectedSpeed,
                            onSpeedChange = { selectedSpeed = it },
                            enabled = selectedPattern.moves,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 16.dp),
                            titleStyle = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            if (showWhenSection) EditorSection(title = stringResource(R.string.dialog_section_when)) {
                ChoiceGroup(
                    title = stringResource(R.string.dialog_orientation_title),
                    description = stringResource(
                        when (selectedFaceDown) {
                            FaceDownMode.INHERIT -> R.string.dialog_orientation_desc_default
                            FaceDownMode.ALWAYS -> R.string.dialog_orientation_desc_always
                            FaceDownMode.ONLY_FACE_DOWN -> R.string.dialog_orientation_desc_face_down
                        }
                    ),
                    options = FaceDownMode.entries.map { mode ->
                        mode to stringResource(
                            when (mode) {
                                FaceDownMode.INHERIT -> R.string.dialog_orientation_default
                                FaceDownMode.ALWAYS -> R.string.dialog_orientation_always
                                FaceDownMode.ONLY_FACE_DOWN -> R.string.dialog_orientation_face_down
                            }
                        )
                    },
                    selected = selectedFaceDown,
                    onSelect = { selectedFaceDown = it }
                )
                if (showDndChoice) {
                    ChoiceGroup(
                        title = stringResource(R.string.dialog_dnd_title),
                        description = when (selectedDnd) {
                            DndMode.INHERIT -> stringResource(R.string.dialog_dnd_desc_default)
                            DndMode.ALWAYS -> stringResource(R.string.dialog_dnd_desc_always)
                            DndMode.SKIP -> stringResource(R.string.dialog_dnd_desc_skip)
                        },
                        options = DndMode.entries.map { mode ->
                            mode to when (mode) {
                                DndMode.INHERIT -> stringResource(R.string.dialog_mode_default)
                                DndMode.ALWAYS -> stringResource(R.string.dialog_mode_always)
                                DndMode.SKIP -> stringResource(R.string.dialog_mode_skip)
                            }
                        },
                        selected = selectedDnd,
                        onSelect = { selectedDnd = it }
                    )
                }
                ChoiceGroup(
                    title = stringResource(R.string.dialog_quiet_hours_title),
                    description = when (selectedQuietHours) {
                        QuietHoursMode.INHERIT -> stringResource(R.string.dialog_quiet_hours_desc_default)
                        QuietHoursMode.ALWAYS -> stringResource(R.string.dialog_quiet_hours_desc_always)
                        QuietHoursMode.SKIP -> stringResource(R.string.dialog_quiet_hours_desc_skip)
                    },
                    options = QuietHoursMode.entries.map { mode ->
                        mode to when (mode) {
                            QuietHoursMode.INHERIT -> stringResource(R.string.dialog_mode_default)
                            QuietHoursMode.ALWAYS -> stringResource(R.string.dialog_mode_always)
                            QuietHoursMode.SKIP -> stringResource(R.string.dialog_mode_skip)
                        }
                    },
                    selected = selectedQuietHours,
                    onSelect = { selectedQuietHours = it }
                )
                AnimatedVisibility(
                    visible = selectedQuietHours == QuietHoursMode.SKIP,
                    enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                        fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                        fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())
                ) {
                    val context = LocalContext.current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { editingQuietStart = true },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                            Text(
                                "${stringResource(R.string.conditions_quiet_hours_start)} ${formatClockMinutes(context, shownQuietStart)}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { editingQuietEnd = true },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                            Text(
                                "${stringResource(R.string.conditions_quiet_hours_end)} ${formatClockMinutes(context, shownQuietEnd)}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        }
    }

    if (editingQuietStart) {
        QuietHoursTimePickerDialog(
            title = stringResource(R.string.conditions_quiet_hours_start),
            initialMinutes = shownQuietStart,
            onDismiss = { editingQuietStart = false },
            onConfirm = { minutes ->
                quietStartMinutes = minutes
                if (quietEndMinutes == null) quietEndMinutes = defaultQuietEnd
                editingQuietStart = false
            }
        )
    }
    if (editingQuietEnd) {
        QuietHoursTimePickerDialog(
            title = stringResource(R.string.conditions_quiet_hours_end),
            initialMinutes = shownQuietEnd,
            onDismiss = { editingQuietEnd = false },
            onConfirm = { minutes ->
                quietEndMinutes = minutes
                if (quietStartMinutes == null) quietStartMinutes = defaultQuietStart
                editingQuietEnd = false
            }
        )
    }
}

/** Where to look, how to compare, the text itself and which app: the Match section of a text rule. */
@Composable
private fun TextMatchControls(match: TextMatch, onMatchChange: (TextMatch) -> Unit) {
    var pickingApp by rememberSaveable { mutableStateOf(false) }
    ChoiceGroup(
        title = stringResource(R.string.text_rule_field_title),
        description = stringResource(
            when (match.field) {
                TextMatchField.TITLE -> R.string.text_rule_field_title_desc
                TextMatchField.MESSAGE -> R.string.text_rule_field_message_desc
            }
        ),
        options = listOf(
            TextMatchField.TITLE to stringResource(R.string.text_rule_field_title_option),
            TextMatchField.MESSAGE to stringResource(R.string.text_rule_field_message_option)
        ),
        selected = match.field,
        onSelect = { onMatchChange(match.copy(field = it)) }
    )
    ChoiceGroup(
        title = stringResource(R.string.text_rule_type_title),
        description = stringResource(
            when (match.type) {
                TextMatchType.CONTAINS -> R.string.text_rule_type_contains_desc
                TextMatchType.EQUALS -> R.string.text_rule_type_equals_desc
            }
        ),
        options = listOf(
            TextMatchType.CONTAINS to stringResource(R.string.text_rule_type_contains),
            TextMatchType.EQUALS to stringResource(R.string.text_rule_type_equals)
        ),
        selected = match.type,
        onSelect = { onMatchChange(match.copy(type = it)) }
    )
    OutlinedTextField(
        value = match.text,
        onValueChange = { onMatchChange(match.copy(text = it)) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        label = { Text(stringResource(R.string.text_rule_text_label)) },
        leadingIcon = { Icon(Icons.Rounded.TextFields, contentDescription = null) },
        supportingText = { Text(stringResource(R.string.text_rule_text_supporting)) },
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done
        )
    )
    // Laid out like the auto colour row, so the editor's tappable rows all look alike.
    ListItem(
        onClick = { pickingApp = true },
        modifier = Modifier.padding(horizontal = 16.dp),
        shapes = ListItemDefaults.shapes(),
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        leadingContent = { Icon(Icons.Rounded.Apps, contentDescription = null) },
        supportingContent = {
            AnimatedText(match.appName ?: stringResource(R.string.text_rule_any_app))
        },
        trailingContent = {
            if (match.packageName != null) {
                IconButton(onClick = { onMatchChange(match.copy(packageName = null, appName = null)) }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.text_rule_any_app_cd))
                }
            }
        }
    ) {
        Text(stringResource(R.string.text_rule_app_title))
    }

    if (pickingApp) {
        AppPickerDialog(
            context = LocalContext.current,
            alreadyAdded = emptySet(),
            onDismiss = { pickingApp = false },
            onAppSelected = { pkg, name ->
                pickingApp = false
                onMatchChange(match.copy(packageName = pkg, appName = name))
            }
        )
    }
}

/** The Match section of an app rule: which of the app's channels light. */
@Composable
private fun ChannelControls(
    channels: List<SeenChannel>,
    excluded: Set<String>,
    onExcludedChange: (Set<String>) -> Unit
) {
    var pickingChannels by rememberSaveable { mutableStateOf(false) }
    val litCount = channels.count { it.id !in excluded }
    // Laid out like the text rule's App row, so the editor's tappable rows all look alike.
    ListItem(
        onClick = { pickingChannels = true },
        modifier = Modifier.padding(horizontal = 16.dp),
        shapes = ListItemDefaults.shapes(),
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        leadingContent = { Icon(Icons.Rounded.FilterList, contentDescription = null) },
        supportingContent = {
            AnimatedText(
                if (litCount == channels.size) {
                    stringResource(R.string.channels_all)
                } else {
                    pluralStringResource(R.plurals.channels_lit_count, channels.size, litCount, channels.size)
                }
            )
        }
    ) {
        Text(stringResource(R.string.channels_title))
    }

    if (pickingChannels) {
        ChannelSheet(
            channels = channels,
            excluded = excluded,
            onExcludedChange = onExcludedChange,
            onDismiss = { pickingChannels = false }
        )
    }
}

/** A switch per channel the app has posted on, laid out like the pause sheet's list. */
@Composable
private fun ChannelSheet(
    channels: List<SeenChannel>,
    excluded: Set<String>,
    onExcludedChange: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.channels_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(R.string.channels_sheet_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (channels.isEmpty()) {
                EmptyRuleHint(stringResource(R.string.channels_empty), Icons.Rounded.FilterList)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    channels.forEachIndexed { index, channel ->
                        val lights = channel.id !in excluded
                        SegmentedListItem(
                            onClick = { onExcludedChange(if (lights) excluded + channel.id else excluded - channel.id) },
                            modifier = Modifier.semantics { role = Role.Switch },
                            shapes = ListItemDefaults.segmentedShapes(index = index, count = channels.size),
                            colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            trailingContent = { Switch(checked = lights, onCheckedChange = null) }
                        ) {
                            Text(channel.name)
                        }
                    }
                }
            }

            Button(
                onClick = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                Text(stringResource(R.string.channels_done))
            }
        }
    }
}

@Composable
private fun PatternRing(
    pattern: PatternMode,
    color: Long,
    elapsedMs: Long,
    renderer: PatternRenderer,
    size: Dp,
    brightness: Float = DEFAULT_BRIGHTNESS,
    speed: Float = DEFAULT_SPEED
) {
    val frames = renderer.renderFrame(
        pattern = pattern.id,
        colorLong = color,
        brightness = brightness,
        speedMs = pattern.speedMs(speed),
        elapsedTimeMs = elapsedMs,
        ledCount = 8
    )
    DiffusedRingPreview(
        frames = frames,
        modifier = Modifier
            .size(size)
            .clip(CircleShape),
        size = size
    )
}

@Composable
private fun PreviewHeader(
    pattern: PatternMode,
    color: Long,
    brightness: Float,
    speed: Float,
    elapsedMs: Long,
    renderer: PatternRenderer,
    isTesting: Boolean,
    testEnabled: Boolean,
    onToggleTest: () -> Unit,
    progressOnly: Boolean = false,
    // Lights for notifications too: the pattern and a countdown take turns.
    alsoProgress: Boolean = false
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val showCountdown = progressOnly || (alsoProgress && previewShowsCountdown(elapsedMs))
            if (showCountdown) {
                DiffusedRingPreview(
                    frames = if (progressOnly) countdownPreviewFrame(elapsedMs) else countdownTurnFrame(elapsedMs),
                    modifier = Modifier
                        .size(96.dp)
                        .clip(CircleShape),
                    size = 96.dp
                )
            } else {
                PatternRing(pattern = pattern, color = color, elapsedMs = elapsedMs, renderer = renderer, size = 96.dp, brightness = brightness, speed = speed)
            }
            AnimatedText(
                text = if (showCountdown) stringResource(R.string.dialog_light_for_progress) else stringResource(pattern.titleRes),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // The test plays a pattern, which a progress-only rule doesn't have.
            TestOnLedsButton(isTesting = isTesting, enabled = testEnabled && !progressOnly, onClick = onToggleTest)
        }
    }
}

/** Starts or stops a preview on the physical LEDs; turns to Stop while one is playing. */
@Composable
internal fun TestOnLedsButton(
    isTesting: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val testContainerColor by animateColorAsState(
        targetValue = if (isTesting) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "testButtonContainer"
    )
    val testContentColor by animateColorAsState(
        targetValue = if (isTesting) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "testButtonContent"
    )
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = testContainerColor,
            contentColor = testContentColor
        )
    ) {
        Icon(
            if (isTesting) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize)
        )
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(
            stringResource(
                if (isTesting) R.string.rule_editor_test_leds_stop else R.string.rule_editor_test_leds
            )
        )
    }
}

@Composable
private fun EditorSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            content()
        }
    }
}

/** How many pattern cards a row shows before it has to scroll, on the narrowest screen. */
private const val PATTERN_CARDS_IN_VIEW = 4

/** A card's name: under the Gemini heading, "Gemini" in each name would only repeat it. */
private val PatternMode.cardTitleRes: Int
    get() = when (this) {
        PatternMode.GEMINI_LISTENING -> R.string.gemini_state_listening
        PatternMode.GEMINI_THINKING -> R.string.gemini_state_thinking
        PatternMode.GEMINI_REPLYING -> R.string.gemini_state_replying
        else -> titleRes
    }

@Composable
private fun PatternCard(
    pattern: PatternMode,
    title: String,
    color: Long,
    selected: Boolean,
    elapsedMs: Long,
    renderer: PatternRenderer,
    onClick: () -> Unit
) {
    PatternChoiceCard(
        title = title,
        selected = selected,
        onClick = onClick,
        unselectedColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        PatternRing(pattern = pattern, color = color, elapsedMs = elapsedMs, renderer = renderer, size = PATTERN_CARD_RING)
    }
}

/** Ring size inside a [PatternChoiceCard]. */
internal val PATTERN_CARD_RING = 40.dp

/** Gap between [PatternChoiceCard]s in a row. */
internal val PATTERN_CARD_GAP = 8.dp

/**
 * A selectable pattern card: a live ring over a one-line name. Shared by the rule editor and the
 * Battery page so every pattern picker is the same size and spacing. [unselectedColor] is a step
 * up from whatever the cards sit on.
 */
@Composable
internal fun PatternChoiceCard(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    unselectedColor: Color,
    ring: @Composable () -> Unit
) {
    val corner by animateDpAsState(
        targetValue = if (selected) 28.dp else 16.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "patternCorner"
    )
    val container by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else unselectedColor,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "patternContainer"
    )
    Surface(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(corner),
        color = container,
        modifier = Modifier.width(76.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ring()
            // One line, so the cards stay compact and all the same height.
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun ColorSwatch(
    color: Long,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.12f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "swatchScale"
    )
    val swatch = Color(color)
    Box(
        modifier = Modifier
            .size(48.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(swatch)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = if (swatch.luminance() > 0.5f) Color.Black else Color.White
            )
        }
    }
}

@Composable
private fun <T> ChoiceGroup(
    title: String,
    description: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge
        )
        AnimatedText(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            clip = true
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            options.forEachIndexed { index, (mode, label) ->
                ToggleButton(
                    checked = selected == mode,
                    onCheckedChange = { onSelect(mode) },
                    modifier = Modifier
                        .weight(1f)
                        .semantics { role = Role.RadioButton },
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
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
}

@Preview(name = "Rule editor", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun RuleEditorPreview() {
    HiLightPlusTheme {
        RuleEditorContent(
            title = "Configure WhatsApp",
            initialColor = 0xFF4285F4,
            initialPattern = PatternMode.PULSE,
            renderer = PatternRenderer(),
            isConnected = true,
            onTestPattern = { _, _, _, _, _ -> },
            onCancelTestPattern = {},
            onDismiss = {},
            onSave = {},
            initialFaceDown = FaceDownMode.INHERIT,
            initialDnd = DndMode.INHERIT,
            initialQuietHours = QuietHoursMode.SKIP,
            initialQuietStart = 22 * 60,
            initialQuietEnd = 7 * 60,
            defaultQuietStart = 22 * 60,
            defaultQuietEnd = 7 * 60,
            showAutoColorToggle = true,
            initialAutoColor = false,
            autoExtractedColor = 0xFF25D366,
            initialBrightness = 0.6f,
            initialSpeed = 1.5f,
            channels = listOf(
                SeenChannel("group_chat_defaults", "Group notifications"),
                SeenChannel("individual_chat_defaults", "Message notifications"),
                SeenChannel("other", "Other notifications")
            ),
            initialExcludedChannels = setOf("group_chat_defaults"),
            initialLightFor = AppLightFor.BOTH
        )
    }
}

@Preview(name = "Text rule editor", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun TextRuleEditorPreview() {
    HiLightPlusTheme {
        RuleEditorContent(
            title = "New text rule",
            initialColor = 0xFFFF007F,
            initialPattern = PatternMode.BEACON,
            renderer = PatternRenderer(),
            isConnected = true,
            onTestPattern = { _, _, _, _, _ -> },
            onCancelTestPattern = {},
            onDismiss = {},
            onSave = {},
            initialFaceDown = FaceDownMode.INHERIT,
            initialDnd = DndMode.INHERIT,
            initialQuietHours = QuietHoursMode.INHERIT,
            initialQuietStart = null,
            initialQuietEnd = null,
            defaultQuietStart = 22 * 60,
            defaultQuietEnd = 7 * 60,
            showAutoColorToggle = false,
            initialAutoColor = false,
            autoExtractedColor = null,
            initialBrightness = DEFAULT_BRIGHTNESS,
            initialSpeed = DEFAULT_SPEED,
            initialTextMatch = TextMatch(
                field = TextMatchField.MESSAGE,
                type = TextMatchType.CONTAINS,
                text = "verification code",
                packageName = "com.google.android.apps.messaging",
                appName = "Messages"
            )
        )
    }
}

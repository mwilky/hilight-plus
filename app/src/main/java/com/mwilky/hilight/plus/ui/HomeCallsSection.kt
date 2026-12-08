@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.mwilky.hilight.plus.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.automirrored.rounded.PhoneCallback
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import com.mwilky.hilight.plus.ContactRule
import com.mwilky.hilight.plus.R
import com.mwilky.hilight.plus.RuleSort
import com.mwilky.hilight.plus.SettingsSnapshot
import com.mwilky.hilight.plus.StockHiLightState
import com.mwilky.hilight.plus.core.PatternRenderer
import com.mwilky.hilight.plus.ui.diagnostics.CallPermissionsCard
import com.mwilky.hilight.plus.ui.diagnostics.PermissionState
import com.mwilky.hilight.plus.ui.diagnostics.StockConflictCard

/** User callbacks for the Calls page. */
data class CallsPageActions(
    val onToggleCallLights: (Boolean) -> Unit = {},
    val onToggleFavouriteCalls: (Boolean) -> Unit = {},
    val onEditFavouriteCalls: () -> Unit = {},
    val onToggleOtherContacts: (Boolean) -> Unit = {},
    val onEditOtherContacts: () -> Unit = {},
    val onToggleUnknownNumbers: (Boolean) -> Unit = {},
    val onEditUnknownNumbers: () -> Unit = {},
    val onToggleMissedCalls: (Boolean) -> Unit = {},
    val onEditMissedCalls: () -> Unit = {},
    val onToggleInCall: (Boolean) -> Unit = {},
    val onEditInCall: () -> Unit = {},
    val onToggleContactRule: (ContactRule, Boolean) -> Unit = { _, _ -> },
    val onEditContactRule: (ContactRule) -> Unit = {},
    val onDeleteContactRule: (String) -> Unit = {},
    val onChangeRuleSort: (RuleSort) -> Unit = {},
    val onAddContact: () -> Unit = {}
)

@Composable
fun HomeCallsPage(
    connection: ConnectionBannerState,
    stockState: StockHiLightState,
    onOpenStockSettings: () -> Unit,
    permissionState: PermissionState,
    onRequestPhonePerms: () -> Unit,
    onOpenAppSettings: () -> Unit,
    state: SettingsSnapshot,
    actions: CallsPageActions,
    renderer: PatternRenderer
) {
    val rules = remember(state.contactRules, state.callRuleSort) {
        state.callRuleSort.sorted(state.contactRules, ContactRule::name)
    }
    HomeSectionPage(
        connection = connection,
        heroTitle = stringResource(R.string.hero_calls_title),
        heroStatusText = heroStatusText(enabled = state.isCallLightsEnabled, ruleCount = rules.size),
        enabled = state.isCallLightsEnabled,
        onEnabledChange = actions.onToggleCallLights,
        beforeHero = {
            if (stockState.known && stockState.favoriteCallsActive) {
                StockConflictCard(stockState = stockState, onOpenSettings = onOpenStockSettings)
            }
            if (!permissionState.hasContactsPermission) {
                CallPermissionsCard(
                    state = permissionState,
                    onRequestPermissions = onRequestPhonePerms,
                    onOpenAppSettings = onOpenAppSettings
                )
            }
        }
    ) {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    RuleListItem(
                        index = 0,
                        count = 4,
                        title = stringResource(R.string.favourite_contacts_title),
                        pattern = state.favouriteCallsPattern,
                        speed = state.favouriteCallsSpeed,
                        color = state.favouriteCallsColor,
                        faceDownMode = state.favouriteCallsFaceDownMode,
                        dndMode = state.favouriteCallsDndMode,
                        quietHoursMode = state.favouriteCallsQuietHoursMode,
                        renderer = renderer,
                        isEnabled = state.isFavouriteCallsEnabled,
                        onToggle = actions.onToggleFavouriteCalls,
                        onEdit = actions.onEditFavouriteCalls
                    )
                    RuleListItem(
                        index = 1,
                        count = 4,
                        title = stringResource(R.string.calls_other_contacts_title),
                        pattern = state.otherContactsPattern,
                        speed = state.otherContactsSpeed,
                        color = state.otherContactsColor,
                        faceDownMode = state.otherContactsFaceDownMode,
                        dndMode = state.otherContactsDndMode,
                        quietHoursMode = state.otherContactsQuietHoursMode,
                        renderer = renderer,
                        isEnabled = state.isOtherContactsEnabled,
                        onToggle = actions.onToggleOtherContacts,
                        onEdit = actions.onEditOtherContacts
                    )
                    RuleListItem(
                        index = 2,
                        count = 4,
                        title = stringResource(R.string.calls_unknown_numbers_title),
                        pattern = state.unknownNumbersPattern,
                        speed = state.unknownNumbersSpeed,
                        color = state.unknownNumbersColor,
                        faceDownMode = state.unknownNumbersFaceDownMode,
                        dndMode = state.unknownNumbersDndMode,
                        quietHoursMode = state.unknownNumbersQuietHoursMode,
                        renderer = renderer,
                        isEnabled = state.isUnknownNumbersEnabled,
                        onToggle = actions.onToggleUnknownNumbers,
                        onEdit = actions.onEditUnknownNumbers
                    )
                    RuleListItem(
                        index = 3,
                        count = 4,
                        title = stringResource(R.string.calls_missed_calls_title),
                        pattern = state.missedCallsPattern,
                        speed = state.missedCallsSpeed,
                        color = state.missedCallsColor,
                        faceDownMode = state.missedCallsFaceDownMode,
                        dndMode = state.missedCallsDndMode,
                        quietHoursMode = state.missedCallsQuietHoursMode,
                        renderer = renderer,
                        isEnabled = state.isMissedCallsEnabled,
                        onToggle = actions.onToggleMissedCalls,
                        onEdit = actions.onEditMissedCalls
                    )
                }

                RuleGroupHeader(stringResource(R.string.calls_in_call_header))
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    RuleListItem(
                        index = 0,
                        count = 1,
                        title = stringResource(R.string.calls_in_call_title),
                        pattern = state.inCallPattern,
                        speed = state.inCallSpeed,
                        color = state.inCallColor,
                        faceDownMode = state.inCallFaceDownMode,
                        dndMode = state.inCallDndMode,
                        quietHoursMode = state.inCallQuietHoursMode,
                        renderer = renderer,
                        isEnabled = state.isInCallEnabled,
                        onToggle = actions.onToggleInCall,
                        onEdit = actions.onEditInCall
                    )
                }

                RuleGroupHeader(
                    text = stringResource(R.string.calls_custom_rules_header, rules.size),
                    action = if (rules.size > 1) {
                        { RuleSortButton(state.callRuleSort, RuleSort.CONTACT_OPTIONS, forContacts = true, onSortChange = actions.onChangeRuleSort) }
                    } else null
                )
                AnimatedRuleList(
                    rules = rules,
                    keyOf = { it.id },
                    emptyHint = { EmptyRuleHint(stringResource(R.string.calls_no_rules), Icons.AutoMirrored.Rounded.PhoneCallback) }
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
                        onToggle = { isEnabled -> actions.onToggleContactRule(rule, isEnabled) },
                        onEdit = { actions.onEditContactRule(rule) },
                        onDelete = { actions.onDeleteContactRule(rule.id) }
                    )
                }
                AddRuleButton(stringResource(R.string.calls_add_contact_btn), Icons.Rounded.PersonAdd, actions.onAddContact)
    }
}

@Composable
internal fun heroStatusText(enabled: Boolean, ruleCount: Int): String {
    return if (enabled) {
        stringResource(R.string.hero_status_on, pluralStringResource(R.plurals.hero_rule_count, ruleCount, ruleCount))
    } else {
        stringResource(R.string.hero_status_off)
    }
}

/**
 * Collapses a section's rules into a short "turned off" hint when the feature is disabled.
 */
@Composable
internal fun SectionBody(enabled: Boolean, content: @Composable () -> Unit) {
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    AnimatedContent(
        targetState = enabled,
        transitionSpec = {
            (fadeIn(effects) + expandVertically(spatial))
                .togetherWith(fadeOut(effects) + shrinkVertically(spatial))
                .using(SizeTransform(clip = false) { _, _ -> spatial })
        },
        label = "sectionBody"
    ) { on ->
        if (on) content() else SectionOffHint(stringResource(R.string.section_off_hint))
    }
}

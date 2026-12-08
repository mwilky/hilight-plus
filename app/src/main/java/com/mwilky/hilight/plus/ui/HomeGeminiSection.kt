package com.mwilky.hilight.plus.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.mwilky.hilight.plus.GeminiSettings
import com.mwilky.hilight.plus.GeminiState
import com.mwilky.hilight.plus.R
import com.mwilky.hilight.plus.StockHiLightState
import com.mwilky.hilight.plus.core.PatternRenderer
import com.mwilky.hilight.plus.ui.diagnostics.GeminiStockCard

/**
 * Takes over the ring from Pixel's own Gemini feedback: a look for each of Gemini's listening,
 * thinking and replying states, and the stock setting to turn off so the two don't clash.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeGeminiPage(
    connection: ConnectionBannerState,
    gemini: GeminiSettings,
    stockState: StockHiLightState,
    onOpenStockSettings: () -> Unit,
    onGeminiChange: (GeminiSettings) -> Unit,
    onEditState: (GeminiState) -> Unit,
    renderer: PatternRenderer
) {
    HomeSectionPage(
        connection = connection,
        heroTitle = stringResource(R.string.hero_gemini_title),
        heroStatusText = if (gemini.enabled) {
            val lit = GeminiState.entries.count { gemini.look(it).isEnabled }
            stringResource(R.string.hero_status_on, pluralStringResource(R.plurals.hero_gemini_state_count, lit, lit))
        } else {
            stringResource(R.string.hero_status_off)
        },
        enabled = gemini.enabled,
        onEnabledChange = { onGeminiChange(gemini.copy(enabled = it)) }
    ) {
        if (stockState.geminiKnown && stockState.geminiFeedbackActive) {
            GeminiStockCard(stockState = stockState, takeoverEnabled = true, onOpenSettings = onOpenStockSettings)
        }

        RuleGroupHeader(stringResource(R.string.gemini_states_header))
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            GeminiState.entries.forEachIndexed { index, state ->
                val look = gemini.look(state)
                RuleListItem(
                    index = index,
                    count = GeminiState.entries.size,
                    title = stringResource(state.titleRes),
                    pattern = look.pattern,
                    speed = look.speed,
                    color = look.color,
                    faceDownMode = look.faceDownMode,
                    renderer = renderer,
                    isEnabled = look.isEnabled,
                    onToggle = { onGeminiChange(gemini.withLook(state, look.copy(isEnabled = it))) },
                    onEdit = { onEditState(state) },
                    dndMode = look.dndMode,
                    quietHoursMode = look.quietHoursMode
                )
            }
        }
    }
}

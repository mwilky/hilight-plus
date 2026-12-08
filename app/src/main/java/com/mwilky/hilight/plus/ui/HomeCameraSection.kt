package com.mwilky.hilight.plus.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.mwilky.hilight.plus.CameraLightSettings
import com.mwilky.hilight.plus.FaceDownMode
import com.mwilky.hilight.plus.R
import com.mwilky.hilight.plus.core.PatternRenderer

/**
 * Lights the ring while a rear camera records video, so the people being filmed can see it. One
 * look, edited in the usual rule editor, laid out like the Do Not Disturb page. The lights sit
 * round the lenses and can show in the footage, which the page says before it's switched on.
 */
@Composable
fun HomeCameraPage(
    connection: ConnectionBannerState,
    camera: CameraLightSettings,
    onCameraChange: (CameraLightSettings) -> Unit,
    onEditLight: () -> Unit,
    renderer: PatternRenderer
) {
    HomeSectionPage(
        connection = connection,
        heroTitle = stringResource(R.string.hero_camera_title),
        heroStatusText = if (camera.enabled) {
            stringResource(R.string.hero_status_on, stringResource(camera.pattern.titleRes))
        } else {
            stringResource(R.string.hero_status_off)
        },
        enabled = camera.enabled,
        onEnabledChange = { onCameraChange(camera.copy(enabled = it)) },
        afterHero = {
            // Shown whether it's on or off, so it's read before the lights are switched on.
            EmptyRuleHint(text = stringResource(R.string.camera_footage_warning), icon = Icons.Rounded.Info)
        }
    ) {
        RuleGroupHeader(
            text = stringResource(R.string.camera_group_recording),
            description = stringResource(R.string.camera_sound_hint)
        )
        RuleListItem(
            index = 0,
            count = 1,
            title = stringResource(R.string.camera_light_title),
            pattern = camera.pattern,
            speed = camera.speed,
            color = camera.color,
            faceDownMode = FaceDownMode.INHERIT,
            renderer = renderer,
            isEnabled = camera.enabled,
            onToggle = null,
            onEdit = onEditLight
        )
    }
}

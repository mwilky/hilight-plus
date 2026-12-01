package com.mwilky.hilight.plus.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MicNone
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mwilky.hilight.plus.CameraLightSettings
import com.mwilky.hilight.plus.DaemonBridge
import com.mwilky.hilight.plus.FaceDownMode
import com.mwilky.hilight.plus.R
import com.mwilky.hilight.plus.core.PatternRenderer
import com.mwilky.hilight.plus.ui.diagnostics.ConnectionStatusCard

/**
 * Lights the ring while a rear camera records video, so the people being filmed can see it. One
 * look, edited in the usual rule editor, laid out like the Do Not Disturb page. The lights sit
 * round the lenses and can show in the footage, which the page says before it's switched on.
 */
@Composable
fun HomeCameraPage(
    connectionState: DaemonBridge.State,
    connectionMethod: DaemonBridge.Method,
    connectionError: String?,
    onPauseConnection: () -> Unit,
    onResumeConnection: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onRestartApp: () -> Unit,
    onSetUpConnection: () -> Unit,
    camera: CameraLightSettings,
    onCameraChange: (CameraLightSettings) -> Unit,
    onEditLight: () -> Unit,
    renderer: PatternRenderer
) {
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
            title = stringResource(R.string.hero_camera_title),
            statusText = if (camera.enabled) {
                stringResource(R.string.hero_status_on, stringResource(camera.pattern.titleRes))
            } else {
                stringResource(R.string.hero_status_off)
            },
            checked = camera.enabled,
            onCheckedChange = { onCameraChange(camera.copy(enabled = it)) }
        )

        // Shown whether it's on or off, so it's read before the lights are switched on.
        EmptyRuleHint(text = stringResource(R.string.camera_footage_warning), icon = Icons.Rounded.Info)

        SectionBody(enabled = camera.enabled) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                RuleGroupHeader(stringResource(R.string.camera_group_recording))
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
                EmptyRuleHint(text = stringResource(R.string.camera_sound_hint), icon = Icons.Rounded.MicNone)
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.mwilky.hilight.plus.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * One semantic status treatment: OK uses primary, not-OK uses error.
 * LED / rule colours stay on the domain objects, not here.
 */
@Composable
fun StandardDiagnosticCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    statusText: String,
    isOk: Boolean,
    modifier: Modifier = Modifier,
    bottomAction: (@Composable () -> Unit)? = null
) {
    // A check that comes good fades from error to primary as its tick pops in.
    val colorSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val accentColor by animateColorAsState(
        if (isOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        colorSpec,
        label = "statusAccent"
    )
    val containerColor by animateColorAsState(
        if (isOk) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
        },
        colorSpec,
        label = "statusContainer"
    )
    val contentColor by animateColorAsState(
        if (isOk) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
        colorSpec,
        label = "statusContent"
    )

    ExpressiveStatusCard(
        title = title,
        subtitle = subtitle,
        icon = icon,
        statusText = statusText,
        accentColor = accentColor,
        containerColor = containerColor,
        contentColor = contentColor,
        modifier = modifier,
        bottomAction = bottomAction
    )
}

@Composable
fun ExpressiveStatusCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    statusText: String,
    accentColor: Color,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    bottomAction: (@Composable () -> Unit)? = null
) {
    val iconSpatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val iconEffects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = HiLightTheme.CardShape,
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(MaterialShapes.Cookie9Sided.toShape())
                            .background(accentColor.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        // A new icon (a tick, once a check passes) pops in with a little overshoot.
                        AnimatedContent(
                            targetState = icon,
                            transitionSpec = {
                                (scaleIn(iconSpatial, initialScale = 0.3f) + fadeIn(iconEffects))
                                    .togetherWith(scaleOut(iconSpatial, targetScale = 0.3f) + fadeOut(iconEffects))
                            },
                            label = "statusIcon"
                        ) { shown ->
                            Icon(
                                shown,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = contentColor
                        )

                        Surface(
                            shape = CircleShape,
                            color = accentColor.copy(alpha = 0.15f),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(accentColor)
                                )
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accentColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor.copy(alpha = 0.85f)
            )

            if (bottomAction != null) {
                HorizontalDivider(
                    color = accentColor.copy(alpha = 0.15f),
                    thickness = 1.dp
                )
                Box(modifier = Modifier.fillMaxWidth()) {
                    bottomAction()
                }
            }
        }
    }
}

/** The tinted backdrop behind a tab's title, which its [PageSheet] sits on. */
@Composable
internal fun pageHeaderColor() = MaterialTheme.colorScheme.surfaceContainer

/** A tab's top bar, tinted as the header and staying so when the page scrolls under it. */
@Composable
internal fun pageHeaderBarColors() = TopAppBarDefaults.topAppBarColors(
    containerColor = pageHeaderColor(),
    scrolledContainerColor = pageHeaderColor()
)

/**
 * The sheet a tab's content sits on, below its header: rounded at the top and running straight
 * down into the navigation bar, which shares its colour.
 */
@Composable
internal fun PageSheet(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxSize(),
        shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0), bottomEnd = CornerSize(0)),
        color = MaterialTheme.colorScheme.surface
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = 680.dp)
                    .fillMaxWidth(),
                content = content
            )
        }
    }
}

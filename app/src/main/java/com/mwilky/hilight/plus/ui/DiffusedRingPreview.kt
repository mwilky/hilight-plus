package com.mwilky.hilight.plus.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val LED_COS = FloatArray(8) { i -> cos(i * (2.0 * PI / 8.0) - (PI / 2.0)).toFloat() }
private val LED_SIN = FloatArray(8) { i -> sin(i * (2.0 * PI / 8.0) - (PI / 2.0)).toFloat() }

private class CachedLedBrush {
    var color: Int = 0
    var minDim: Float = -1f
    var outer: Brush? = null
    var core: Brush? = null
}

/**
 * Reusable diffused camera ring preview mimicking the Pixel 11 rear micro-LED array.
 * Adapts dynamically to light and dark theme surfaces with no heavy solid container background.
 */
@Composable
fun DiffusedRingPreview(
    frames: IntArray,
    modifier: Modifier = Modifier,
    size: Dp = 100.dp
) {
    val inactiveChannelColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val frostedLensColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val ringBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    val brushCache = remember { Array(8) { CachedLedBrush() } }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val minDim = this.size.minDimension
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val ringRadius = minDim * 0.35f
            val channelStrokeWidth = (minDim * 0.11f).coerceAtMost(11.dp.toPx())
            val spotRadius = minDim * 0.18f
            val outerRadius = spotRadius * 1.4f
            val coreRadius = spotRadius * 0.45f
            val channelStroke = Stroke(width = channelStrokeWidth)
            val borderStroke = Stroke(width = 1.dp.toPx())

            // Base unlit translucent channel ring (themed to current light/dark palette)
            drawCircle(
                color = inactiveChannelColor,
                radius = ringRadius,
                center = center,
                style = channelStroke
            )

            // Outer & Inner subtle lens edge outlines for clean definition on any theme background
            drawCircle(
                color = ringBorderColor,
                radius = ringRadius + (channelStrokeWidth / 2f),
                center = center,
                style = borderStroke
            )
            drawCircle(
                color = ringBorderColor,
                radius = (ringRadius - (channelStrokeWidth / 2f)).coerceAtLeast(1f),
                center = center,
                style = borderStroke
            )

            // Render diffused radial glow spots for each LED
            for (i in 0 until 8) {
                val c = frames.getOrElse(i) { 0x00000000 }
                val alpha = (c ushr 24) and 0xFF
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val maxChannel = maxOf(r, g, b)

                // Only render glow if the color has non-black RGB luminance
                if (alpha > 0 && maxChannel > 5) {
                    val spotCenter = Offset(
                        x = center.x + ringRadius * LED_COS[i],
                        y = center.y + ringRadius * LED_SIN[i]
                    )
                    val entry = brushCache[i]
                    if (entry.outer == null || entry.color != c || entry.minDim != minDim) {
                        val ledColor = Color(c)
                        val intensity = maxChannel / 255f
                        entry.color = c
                        entry.minDim = minDim
                        entry.outer = Brush.radialGradient(
                            colors = listOf(
                                ledColor.copy(alpha = 0.95f),
                                ledColor.copy(alpha = 0.55f),
                                ledColor.copy(alpha = 0.15f),
                                Color.Transparent
                            ),
                            center = spotCenter,
                            radius = outerRadius
                        )
                        entry.core = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.70f * intensity),
                                ledColor.copy(alpha = 0.95f)
                            ),
                            center = spotCenter,
                            radius = coreRadius
                        )
                    }

                    // Outer soft diffusion flare
                    drawCircle(
                        brush = entry.outer!!,
                        radius = outerRadius,
                        center = spotCenter
                    )

                    // High-intensity core emitter
                    drawCircle(
                        brush = entry.core!!,
                        radius = coreRadius,
                        center = spotCenter
                    )
                }
            }

            // Translucent frosted glass cap
            drawCircle(
                color = frostedLensColor,
                radius = ringRadius,
                center = center,
                style = channelStroke
            )
        }
    }
}

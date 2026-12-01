package com.mwilky.hilight.plus.core

import com.mwilky.hilight.plus.BatteryPattern
import com.mwilky.hilight.plus.DEFAULT_SPEED
import com.mwilky.hilight.plus.LowBatteryPattern
import com.mwilky.hilight.plus.PatternMode
import com.mwilky.hilight.plus.SplitAnimation
import com.mwilky.hilight.plus.SplitLook
import com.mwilky.hilight.plus.clampSpeed
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Generates smooth 8-LED color frames based on active pattern mode, elapsed time, and color parameters.
 */
class PatternRenderer {

    fun renderFrame(
        pattern: String,
        colorLong: Long,
        brightness: Float,
        speedMs: Long,
        elapsedTimeMs: Long,
        ledCount: Int = 8
    ): IntArray {
        val count = maxOf(1, ledCount)
        val clampedBrightness = brightness.coerceIn(0f, 1f)
        val baseColor = (colorLong.toInt() or 0xFF000000.toInt())
        val speed = maxOf(200L, speedMs)

        val frame = IntArray(count)

        when (pattern.lowercase()) {
            "off" -> {
                frame.fill(0x00000000)
            }

            "solid" -> {
                val c = scaleColor(baseColor, clampedBrightness.toDouble())
                frame.fill(c)
            }

            "breathe" -> {
                val phase = (elapsedTimeMs % speed) / speed.toDouble()
                val k = (1.0 - cos(phase * 2.0 * PI)) / 2.0
                val intensity = (0.05 + 0.95 * k) * clampedBrightness
                val c = scaleColor(baseColor, intensity)
                frame.fill(c)
            }

            "pulse" -> {
                val phase = (elapsedTimeMs % speed) / speed.toDouble()
                val k = if (phase < 0.30) {
                    val t = phase / 0.30
                    t * t
                } else if (phase < 0.85) {
                    val t = (phase - 0.30) / 0.55
                    (1.0 + cos(t * PI)) / 2.0
                } else {
                    0.0
                }
                val c = if (k > 0.001) scaleColor(baseColor, k * clampedBrightness) else 0x00000000
                frame.fill(c)
            }

            "wave" -> {
                val phase = (elapsedTimeMs % speed) / speed.toDouble()
                for (i in 0 until count) {
                    val angle = 2.0 * PI * (phase - i.toDouble() / count)
                    val k = (1.0 + sin(angle)) / 2.0
                    val intensity = (0.10 + 0.90 * k) * clampedBrightness
                    frame[i] = scaleColor(baseColor, intensity)
                }
            }

            "comet" -> {
                val headPos = ((elapsedTimeMs % speed) / speed.toDouble()) * count
                for (i in 0 until count) {
                    val k = cometLevel(headPos - i, count, COMET_TAIL)
                    frame[i] = if (k > 0.01) scaleColor(baseColor, k * clampedBrightness) else 0x00000000
                }
            }

            "orbit" -> {
                // Dual counter-rotating colliding comets
                val phase = (elapsedTimeMs % speed) / speed.toDouble()
                val head1 = phase * count
                val head2 = (1.0 - phase) * count

                for (i in 0 until count) {
                    // The second comet runs the other way, so its tail trails on the other side.
                    val k1 = cometLevel(head1 - i, count, ORBIT_TAIL)
                    val k2 = cometLevel(i - head2, count, ORBIT_TAIL)
                    val combined = (k1 + k2).coerceIn(0.0, 1.0)
                    frame[i] = if (combined > 0.01) scaleColor(baseColor, combined * clampedBrightness) else 0x00000000
                }
            }

            "beacon" -> {
                // High-visibility alternating quadrant strobe
                val phase = (elapsedTimeMs % speed) / speed.toDouble()
                val kTop = when {
                    phase < 0.15 -> 1.0
                    phase < 0.25 -> 0.0
                    phase < 0.40 -> 1.0
                    else -> 0.0
                }
                val kBottom = when {
                    phase >= 0.50 && phase < 0.65 -> 1.0
                    phase >= 0.65 && phase < 0.75 -> 0.0
                    phase >= 0.75 && phase < 0.90 -> 1.0
                    else -> 0.0
                }

                for (i in 0 until count) {
                    val isTopHalf = i == 0 || i == 1 || i == 7 || i == 6
                    val k = if (isTopHalf) kTop else kBottom
                    frame[i] = if (k > 0.01) scaleColor(baseColor, k * clampedBrightness) else 0x00000000
                }
            }

            "ripple" -> {
                // Top-to-bottom split cascade with expansion bounce
                val phase = (elapsedTimeMs % speed) / speed.toDouble()
                for (i in 0 until count) {
                    // Distance from top LED 0: 0, 1, 2, 3, 4, 3, 2, 1
                    val distFromTop = when (i) {
                        0 -> 0.0
                        1, 7 -> 1.0
                        2, 6 -> 2.0
                        3, 5 -> 3.0
                        4 -> 4.0
                        else -> 0.0
                    }
                    // The crest reaches the top a window after the loop starts and the bottom a
                    // window before it ends, so every LED is dark at the loop point and it doesn't
                    // snap from bottom to top.
                    val targetPhase = RIPPLE_WINDOW + distFromTop / 4.0 * (1.0 - 2.0 * RIPPLE_WINDOW)
                    val diff = abs(phase - targetPhase)
                    val k = if (diff < RIPPLE_WINDOW) {
                        val t = diff / RIPPLE_WINDOW
                        (1.0 + cos(t * PI)) / 2.0
                    } else 0.0

                    frame[i] = if (k > 0.01) scaleColor(baseColor, k * clampedBrightness) else 0x00000000
                }
            }

            "sparkle" -> {
                // Glints at uneven places round the ring, each at its own brightness, so the loop
                // doesn't show as a repeating sweep. Two per LED per loop: one glint is three
                // keyframes (dark, peak, dark) and the hardware allows nine per LED.
                // Glints are spaced evenly round the whole loop and the last ones run on past the
                // end into the start, so as many are showing at the loop point as anywhere else.
                val t = elapsedTimeMs % speed
                val spacing = speed / SPARKLE_ORDER.size.toDouble()
                // Glints keep the same share of the loop at any speed.
                val glint = SPARKLE_GLINT_MS * paceScale(PatternMode.SPARKLE, speed)
                val rise = glint * SPARKLE_RISE
                for (i in 0 until count) {
                    var k = 0.0
                    for (n in SPARKLE_ORDER.indices) {
                        if (SPARKLE_ORDER[n] != i % SPARKLE_LEDS) continue
                        val since = ((t - n * spacing) % speed + speed) % speed
                        if (since >= glint) continue
                        val shape = if (since < rise) since / rise else 1.0 - (since - rise) / (glint - rise)
                        k = maxOf(k, shape * SPARKLE_PEAKS[n])
                    }
                    val intensity = k * clampedBrightness
                    frame[i] = if (intensity > 0.02) scaleColor(baseColor, intensity) else 0x00000000
                }
            }

            "rainbow" -> {
                val phase = (elapsedTimeMs % speed) / speed.toDouble()
                for (i in 0 until count) {
                    val hue = ((phase + (i.toDouble() / count)) * 360.0) % 360.0
                    frame[i] = scaleColor(hsvToRgb(hue, 1f, 1f), clampedBrightness.toDouble())
                }
            }

            "gemini_listening", "gemini_thinking" -> {
                // Stock Gemini comet: each LED fades through its own evenly spaced colour steps.
                val steps = if (pattern.lowercase() == "gemini_listening") GEMINI_LISTENING_STEPS else GEMINI_THINKING_STEPS
                val phase = (elapsedTimeMs % speed) / speed.toDouble() * (steps[0].size - 1)
                val index = phase.toInt()
                for (i in 0 until count) {
                    val led = steps[i % steps.size]
                    val c = lerpColor(led[index], led[index + 1], phase - index)
                    frame[i] = scaleColor(c, clampedBrightness.toDouble())
                }
            }

            "gemini_replying" -> {
                // The stock key times are for its own pace; stretch them to the loop's.
                val t = (elapsedTimeMs % speed) / paceScale(PatternMode.GEMINI_REPLYING, speed)
                for (i in 0 until count) {
                    val (times, color) = GEMINI_REPLYING_KEYS[i % GEMINI_REPLYING_KEYS.size]
                    // Every LED fades to black at the same moment; the shorter ones come back
                    // early and hold their colour until the loop restarts.
                    val k = when {
                        t < times[0] -> 1.0 - t / times[0].toDouble()
                        t < times[1] -> 0.0
                        t < times[2] -> (t - times[1]) / (times[2] - times[1]).toDouble()
                        else -> 1.0
                    }
                    frame[i] = if (k > 0.001) scaleColor(color, k * clampedBrightness) else 0x00000000
                }
            }

            "dnd_minus" -> {
                // The Do Not Disturb sign drawn on the ring: the ring is the circle, and the 3 and 9
                // o'clock LEDs are the two ends of its bar.
                val c = scaleColor(baseColor, clampedBrightness.toDouble())
                for (i in minusLeds(count)) frame[i] = c
            }

            "dnd_crescent" -> {
                // A moon on the left: full at 9 o'clock, thinning towards the top and bottom.
                val middle = 3 * count / 4
                for (i in 0 until count) {
                    val k = CRESCENT_PROFILE.getOrElse(ringDistance(i, middle, count)) { 0.0 }
                    frame[i] = if (k > 0.0) scaleColor(baseColor, k * clampedBrightness) else 0x00000000
                }
            }

            "dnd_sleep" -> {
                // A sleeping light: a long, slow breath that spends most of its time near dark.
                val phase = (elapsedTimeMs % speed) / speed.toDouble()
                val k = (1.0 - cos(phase * 2.0 * PI)) / 2.0
                val intensity = (SLEEP_FLOOR + (1.0 - SLEEP_FLOOR) * k * k) * clampedBrightness
                frame.fill(scaleColor(baseColor, intensity))
            }

            "dnd_snooze" -> {
                // Three soft blinks, each fainter than the last, like a "z z z", then a long rest.
                // Straight ramps, so each blink is exactly three keyframes on the hardware.
                val phase = (elapsedTimeMs % speed) / speed.toDouble()
                val blink = (phase / SNOOZE_BLINK).toInt()
                val k = if (blink < SNOOZE_PEAKS.size) {
                    val t = phase / SNOOZE_BLINK - blink
                    SNOOZE_PEAKS[blink] * (1.0 - abs(2.0 * t - 1.0))
                } else 0.0
                frame.fill(if (k > 0.001) scaleColor(baseColor, k * clampedBrightness) else 0x00000000)
            }

            "dnd_glance" -> {
                // Dark, with the Do Not Disturb sign's two LEDs glowing once a loop.
                val phase = (elapsedTimeMs % speed) / speed.toDouble()
                val k = when {
                    phase < GLANCE_RISE -> (1.0 - cos(phase / GLANCE_RISE * PI)) / 2.0
                    phase < GLANCE_END -> (1.0 + cos((phase - GLANCE_RISE) / (GLANCE_END - GLANCE_RISE) * PI)) / 2.0
                    else -> 0.0
                }
                if (k > 0.001) {
                    val c = scaleColor(baseColor, k * clampedBrightness)
                    for (i in minusLeds(count)) frame[i] = c
                }
            }

            "dnd_drift" -> {
                // One light creeping round the ring, handing over to the next LED as it goes.
                val position = ((elapsedTimeMs % speed) / speed.toDouble()) * count
                for (i in 0 until count) {
                    var diff = abs(position - i)
                    if (diff > count / 2.0) diff = count - diff
                    val k = (1.0 - diff).coerceAtLeast(0.0)
                    frame[i] = if (k > 0.01) scaleColor(baseColor, k * clampedBrightness) else 0x00000000
                }
            }

            "camera_dot" -> {
                // The recording light: one steady LED, the one furthest from the lenses.
                frame[cameraLed(count)] = scaleColor(baseColor, clampedBrightness.toDouble())
            }

            "camera_blink" -> {
                // On for the first half of each loop, then out, like a camcorder's record light.
                val phase = (elapsedTimeMs % speed) / speed.toDouble()
                if (phase < 0.5) frame[cameraLed(count)] = scaleColor(baseColor, clampedBrightness.toDouble())
            }

            "camera_glow" -> {
                // A slow swell that never quite goes out, so the light still reads as on.
                val phase = (elapsedTimeMs % speed) / speed.toDouble()
                val k = (1.0 - cos(phase * 2.0 * PI)) / 2.0
                frame[cameraLed(count)] = scaleColor(baseColor, (CAMERA_FLOOR + (1.0 - CAMERA_FLOOR) * k) * clampedBrightness)
            }

            "camera_heartbeat" -> {
                // Two beats, the second softer, then a rest at the floor. Straight ramps keep it
                // to a handful of keyframes on the hardware.
                val phase = (elapsedTimeMs % speed) / speed.toDouble()
                val k = HEARTBEAT_KEYS.indexOfFirst { phase < it.first }.let { next ->
                    if (next <= 0) CAMERA_FLOOR
                    else {
                        val (t0, v0) = HEARTBEAT_KEYS[next - 1]
                        val (t1, v1) = HEARTBEAT_KEYS[next]
                        v0 + (v1 - v0) * (phase - t0) / (t1 - t0)
                    }
                }
                frame[cameraLed(count)] = scaleColor(baseColor, k * clampedBrightness)
            }

            DND_FLASH_ON, DND_FLASH_OFF -> {
                // Do Not Disturb turning on fills the ring clockwise from the top, then fades;
                // turning off lights the whole ring, then empties it the other way. Played once.
                val t = elapsedTimeMs.coerceIn(0L, speed) / speed.toDouble()
                val turningOn = pattern.lowercase() == DND_FLASH_ON
                val step = FLASH_SWEEP / count
                for (i in 0 until count) {
                    val k = if (turningOn) {
                        val start = step * i
                        when {
                            t < start -> 0.0
                            t < start + step -> (t - start) / step
                            t < FLASH_ON_HOLD_END -> 1.0
                            else -> (1.0 - (t - FLASH_ON_HOLD_END) / (1.0 - FLASH_ON_HOLD_END)).coerceAtLeast(0.0)
                        }
                    } else {
                        // Top LED first, then round anticlockwise: the on sweep played backwards.
                        val start = FLASH_OFF_DRAIN_START + step * Math.floorMod(-i, count)
                        when {
                            t < FLASH_OFF_FILL -> t / FLASH_OFF_FILL
                            t < start -> 1.0
                            t < start + step -> 1.0 - (t - start) / step
                            else -> 0.0
                        }
                    }
                    frame[i] = if (k > 0.001) scaleColor(baseColor, k * clampedBrightness) else 0x00000000
                }
            }

            else -> {
                // Diagnostic: "led:N" lights only LED N, so the index order the lights service
                // reports can be checked against where each LED physically sits on the ring.
                val single = pattern.removePrefix(SINGLE_LED_PREFIX).toIntOrNull()
                    ?.takeIf { pattern.startsWith(SINGLE_LED_PREFIX) }
                if (single != null) {
                    if (single in 0 until count) frame[single] = scaleColor(baseColor, clampedBrightness.toDouble())
                } else {
                    val c = scaleColor(baseColor, clampedBrightness.toDouble())
                    frame.fill(c)
                }
            }
        }

        return frame
    }

    /**
     * Renders the battery indicator layer: a charging pattern, or a fixed "full" / "low battery"
     * look that always overrides the chosen charging pattern.
     */
    fun renderBatteryFrame(
        pattern: BatteryPattern,
        levelPercent: Int,
        charging: Boolean,
        full: Boolean,
        low: Boolean,
        autoColor: Boolean,
        fixedColor: Long,
        brightness: Float,
        elapsedTimeMs: Long,
        lowPattern: LowBatteryPattern = LowBatteryPattern.HEARTBEAT,
        ledCount: Int = 8
    ): IntArray {
        val count = maxOf(1, ledCount)
        val clampedBrightness = brightness.coerceIn(0f, 1f)
        val level = levelPercent.coerceIn(0, 100)
        val baseColor = if (autoColor) {
            batteryLevelColor(level)
        } else {
            fixedColor.toInt() or 0xFF000000.toInt()
        }

        return when {
            full -> renderBatteryFull(baseColor, clampedBrightness, elapsedTimeMs, count)
            low && !charging -> renderBatteryLow(baseColor, clampedBrightness, level, lowPattern, elapsedTimeMs, count)
            pattern == BatteryPattern.GRADIENT_RING -> renderBatteryGradientRing(baseColor, clampedBrightness, elapsedTimeMs, count)
            pattern == BatteryPattern.CHARGE_FILL -> renderBatteryGauge(baseColor, clampedBrightness, level, count, breathe = true, elapsedTimeMs)
            else -> renderBatteryGauge(baseColor, clampedBrightness, level, count, breathe = false, elapsedTimeMs)
        }
    }

    /**
     * Split-ring layer for several waiting notifications: each gets its own arc in its colour,
     * with one dark LED between arcs. On the diffused ring two colours placed side by side just
     * blend into a third, so the gap is what makes "two things" readable rather than "one odd
     * colour". Whatever the [animation], every arc stays whole, so the count is readable through
     * the whole cycle. The default [look] also never dims an arc below the point where it reads
     * as bleed, nor holds steady arcs bright enough to merge; the user may choose otherwise.
     *
     * [colors] is newest first; the newest arc starts at LED 0 (the top) and arcs run clockwise.
     * [elapsedTimeMs] should count from when the current set of arcs appeared, so Spotlight
     * starts on the newest arc and Rotate starts with it at the top.
     */
    fun renderSplitFrame(
        colors: LongArray,
        look: SplitLook,
        elapsedTimeMs: Long,
        ledCount: Int = 8,
        animation: SplitAnimation = SplitAnimation.BREATHE,
        speed: Float = DEFAULT_SPEED
    ): IntArray {
        val count = maxOf(1, ledCount)
        val layout = splitLayout(colors.size, count)
        val segments = layout.max() + 1
        val levels = look.clamped()
        val dimmest = levels.dimmest.toDouble()
        val brightest = levels.brightest.toDouble()
        // A faster speed runs the whole animation on a faster clock.
        val elapsed = (maxOf(0L, elapsedTimeMs) * clampSpeed(speed)).roundToLong()

        // Rotate moves in whole-LED steps with no crossfade: blending across a gap would merge
        // neighbouring colours, and any frame left frozen by a stalled render is still a clean layout.
        val shift = if (animation == SplitAnimation.ROTATE) ((elapsed / SPLIT_ROTATE_STEP_MS) % count).toInt() else 0

        fun level(segment: Int): Double = when (animation) {
            SplitAnimation.BREATHE -> {
                val phase = (elapsed % SPLIT_BREATHE_MS) / SPLIT_BREATHE_MS.toDouble()
                dimmest + (brightest - dimmest) * (1.0 - cos(phase * 2.0 * PI)) / 2.0
            }
            SplitAnimation.SOLID, SplitAnimation.ROTATE -> levels.steady.toDouble()
            SplitAnimation.SPOTLIGHT -> {
                val cycle = SPLIT_SPOTLIGHT_STEP_MS * segments
                val sinceTurn = (elapsed % cycle) - segment * SPLIT_SPOTLIGHT_STEP_MS
                val lift = if (sinceTurn in 0 until SPLIT_SPOTLIGHT_STEP_MS) {
                    (1.0 - cos(sinceTurn / SPLIT_SPOTLIGHT_STEP_MS.toDouble() * 2.0 * PI)) / 2.0
                } else {
                    0.0
                }
                dimmest + (brightest - dimmest) * lift
            }
        }

        val frame = IntArray(count)
        for (i in 0 until count) {
            val segment = layout[i]
            if (segment >= 0) {
                frame[(i + shift) % count] = scaleColor(colors[segment].toInt() or 0xFF000000.toInt(), level(segment))
            }
        }
        return frame
    }

    /** Red (0%) -> amber (50%) -> green (100%), so level reads at a glance without a legend. */
    private fun batteryLevelColor(level: Int): Int {
        val hue = if (level <= 50) {
            40.0 * (level / 50.0)
        } else {
            40.0 + 80.0 * ((level - 50) / 50.0)
        }
        return hsvToRgb(hue, 1f, 1f)
    }

    /**
     * Whole LEDs snapped to the nearest 12.5% of level — no partial-brightness boundary LED.
     * The diffused ring bleeds so heavily that a dim leading LED next to a full-brightness one
     * just reads as glow spilling from its neighbour, not as a boundary; a hard on/off edge is
     * the only thing that survives the diffusion. Breathing (for CHARGE_FILL) stays shallow for
     * the same reason: dipping too low makes "on" indistinguishable from bleed.
     */
    private fun renderBatteryGauge(
        baseColor: Int,
        brightness: Float,
        level: Int,
        count: Int,
        breathe: Boolean,
        elapsedTimeMs: Long
    ): IntArray {
        val litCount = ((level / 100.0) * count).roundToInt().coerceIn(0, count)

        val breatheK = if (breathe) {
            val phase = (elapsedTimeMs % BATTERY_BREATHE_MS) / BATTERY_BREATHE_MS.toDouble()
            0.8 + 0.2 * (1.0 - cos(phase * 2.0 * PI)) / 2.0
        } else {
            1.0
        }
        val c = scaleColor(baseColor, breatheK * brightness)

        val frame = IntArray(count)
        for (i in 0 until litCount) frame[i] = c
        return frame
    }

    /** All LEDs lit in the level colour, breathing slowly since this is only used while charging. */
    private fun renderBatteryGradientRing(baseColor: Int, brightness: Float, elapsedTimeMs: Long, count: Int): IntArray {
        val phase = (elapsedTimeMs % BATTERY_BREATHE_MS) / BATTERY_BREATHE_MS.toDouble()
        val breatheK = 0.55 + 0.45 * (1.0 - cos(phase * 2.0 * PI)) / 2.0
        val c = scaleColor(baseColor, breatheK * brightness)
        return IntArray(count) { c }
    }

    /** All LEDs solid, with a brief brighter highlight sweeping round every 10s so it still looks alive. */
    private fun renderBatteryFull(baseColor: Int, brightness: Float, elapsedTimeMs: Long, count: Int): IntArray {
        val phaseInCycle = elapsedTimeMs % BATTERY_FULL_SWEEP_PERIOD_MS
        val headPos = if (phaseInCycle < BATTERY_FULL_SWEEP_DURATION_MS) {
            (phaseInCycle / BATTERY_FULL_SWEEP_DURATION_MS.toDouble()) * count
        } else {
            -1.0
        }
        val tailLength = 2.0

        val frame = IntArray(count)
        for (i in 0 until count) {
            var k = 0.78
            if (headPos >= 0.0) {
                var diff = abs(headPos - i)
                if (diff > count / 2.0) diff = count - diff
                if (diff <= tailLength) {
                    k = max(k, 1.0 - (diff / tailLength) * 0.22)
                }
            }
            frame[i] = scaleColor(baseColor, k * brightness)
        }
        return frame
    }

    /**
     * Low battery: the remaining LEDs (at least one, so it's never invisible) in the chosen
     * pattern. Heartbeat is a sharp pulse, breathe a slow swell, solid is simply lit.
     */
    private fun renderBatteryLow(
        baseColor: Int,
        brightness: Float,
        level: Int,
        pattern: LowBatteryPattern,
        elapsedTimeMs: Long,
        count: Int
    ): IntArray {
        val litLeds = ((level / 100.0) * count).roundToInt().coerceIn(1, count)

        val k = when (pattern) {
            LowBatteryPattern.SOLID -> 1.0
            LowBatteryPattern.BREATHE -> {
                val phase = (elapsedTimeMs % BATTERY_BREATHE_MS) / BATTERY_BREATHE_MS.toDouble()
                0.35 + 0.65 * (1.0 - cos(phase * 2.0 * PI)) / 2.0
            }
            LowBatteryPattern.HEARTBEAT -> {
                val phase = (elapsedTimeMs % BATTERY_HEARTBEAT_MS) / BATTERY_HEARTBEAT_MS.toDouble()
                val beat = when {
                    phase < 0.20 -> {
                        val t = phase / 0.20
                        t * t
                    }
                    phase < 0.35 -> 1.0
                    phase < 0.55 -> {
                        val t = (phase - 0.35) / 0.20
                        1.0 - t * t
                    }
                    else -> 0.0
                }
                0.15 + 0.85 * beat
            }
        }
        val c = scaleColor(baseColor, k * brightness)

        val frame = IntArray(count)
        for (i in 0 until litLeds) frame[i] = c
        return frame
    }

    /** The recording light's LED, the one furthest from the camera lenses. */
    private fun cameraLed(count: Int): Int = CAMERA_LED.coerceAtMost(count - 1)

    /** The two LEDs of the Do Not Disturb sign's bar, at 3 and 9 o'clock. */
    private fun minusLeds(count: Int): IntArray = intArrayOf(count / 4, 3 * count / 4)

    /** Steps between LEDs [a] and [b] the short way round a ring of [count]. */
    private fun ringDistance(a: Int, b: Int, count: Int): Int {
        val diff = abs(a - b) % count
        return minOf(diff, count - diff)
    }

    /** How much longer than [pattern]'s own pace a loop of [speedMs] is. */
    private fun paceScale(pattern: PatternMode, speedMs: Long): Double =
        speedMs / pattern.speedMs().toDouble()

    private fun scaleColor(color: Int, factor: Double): Int {
        val k = factor.coerceIn(0.0, 1.0)
        val a = 0xFF
        val r = (((color ushr 16) and 0xFF) * k).toInt().coerceIn(0, 255)
        val g = (((color ushr 8) and 0xFF) * k).toInt().coerceIn(0, 255)
        val b = ((color and 0xFF) * k).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Brightness of an LED [behind] LEDs behind a comet's head (negative when the head hasn't
     * reached it yet), on a ring of [count]. With only eight LEDs, one snapping to full as the head
     * arrives reads as LEDs blinking in turn, so the LED ahead fades up over [COMET_LEAD] of a
     * spacing and the tail eases out over [tail] LEDs. Most of the ring stays dark, which is what
     * keeps a comet looking like one light rather than a wave.
     */
    private fun cometLevel(behind: Double, count: Int, tail: Double): Double {
        val diff = ((behind % count) + count) % count
        val k = when {
            diff >= count - COMET_LEAD -> (diff - (count - COMET_LEAD)) / COMET_LEAD
            diff <= tail -> 1.0 - diff / tail
            else -> 0.0
        }.coerceIn(0.0, 1.0)
        return k * k * (3.0 - 2.0 * k)
    }

    private fun lerpColor(from: Int, to: Int, fraction: Double): Int {
        val f = fraction.coerceIn(0.0, 1.0)
        fun channel(shift: Int): Int {
            val a = (from ushr shift) and 0xFF
            val b = (to ushr shift) and 0xFF
            return (a + (b - a) * f).roundToInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    private fun hsvToRgb(hue: Double, saturation: Float, value: Float): Int {
        val h = ((hue % 360.0) + 360.0) % 360.0
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)

        val c = v * s
        val x = c * (1.0f - abs(((h / 60.0) % 2.0 - 1.0).toFloat()))
        val m = v - c

        var rPrime = 0f
        var gPrime = 0f
        var bPrime = 0f

        when {
            h < 60.0 -> { rPrime = c; gPrime = x; bPrime = 0f }
            h < 120.0 -> { rPrime = x; gPrime = c; bPrime = 0f }
            h < 180.0 -> { rPrime = 0f; gPrime = c; bPrime = x }
            h < 240.0 -> { rPrime = 0f; gPrime = x; bPrime = c }
            h < 300.0 -> { rPrime = x; gPrime = 0f; bPrime = c }
            else -> { rPrime = c; gPrime = 0f; bPrime = x }
        }

        val r = ((rPrime + m) * 255f).toInt().coerceIn(0, 255)
        val g = ((gPrime + m) * 255f).toInt().coerceIn(0, 255)
        val b = ((bPrime + m) * 255f).toInt().coerceIn(0, 255)

        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    companion object {
        const val SINGLE_LED_PREFIX = "led:"

        /**
         * Played once as Do Not Disturb turns on or off, lasting [DND_FLASH_MS]. Not rule patterns,
         * so they're not in [PatternMode].
         */
        const val DND_FLASH_ON = "dnd_flash_on"
        const val DND_FLASH_OFF = "dnd_flash_off"
        const val DND_FLASH_MS = 1200L

        // Shares of the flash: the sweep round the ring, then the on flash holds before fading;
        // the off flash fades in, holds, then sweeps out.
        private const val FLASH_SWEEP = 0.5
        private const val FLASH_ON_HOLD_END = 0.7
        private const val FLASH_OFF_FILL = 0.2
        private const val FLASH_OFF_DRAIN_START = 0.3

        // The LED furthest from the lenses, found on the Pixel 11 Pro with the About screen's LED walk.
        private const val CAMERA_LED = 2
        // The glow and heartbeat never drop below this, so the light still reads as on between beats.
        private const val CAMERA_FLOOR = 0.15
        // The heartbeat's (share of the loop, level) keyframes, joined by straight ramps.
        private val HEARTBEAT_KEYS = listOf(
            0.0 to CAMERA_FLOOR, 0.08 to 1.0, 0.18 to 0.3, 0.26 to 0.8, 0.42 to CAMERA_FLOOR, 1.0 to CAMERA_FLOOR
        )

        // Crescent brightness by steps from its middle LED; anything further is dark.
        private val CRESCENT_PROFILE = doubleArrayOf(1.0, 0.5, 0.15)
        // Sleep never quite goes out, so the ring still reads as on between breaths.
        private const val SLEEP_FLOOR = 0.03
        // Snooze: each blink's share of the loop, and how bright each of the three gets.
        private const val SNOOZE_BLINK = 0.1
        private val SNOOZE_PEAKS = doubleArrayOf(1.0, 0.6, 0.3)
        // Glance: shares of the loop to its brightest, and back to dark.
        private const val GLANCE_RISE = 0.06
        private const val GLANCE_END = 0.15

        private const val COMET_LEAD = 0.5
        private const val COMET_TAIL = 2.0
        private const val ORBIT_TAIL = 1.5
        private const val RIPPLE_WINDOW = 0.25

        // Which LED glints at each of the loop's evenly spaced slots: every LED twice, never a
        // ring neighbour straight after, and the same LED never within four slots, counting
        // round the loop point too.
        private val SPARKLE_ORDER = intArrayOf(6, 3, 0, 4, 1, 7, 2, 5, 1, 6, 3, 0, 5, 2, 7, 4)
        private val SPARKLE_PEAKS = doubleArrayOf(1.0, 0.7, 0.9, 0.6, 1.0, 0.75, 0.55, 0.95, 0.8, 0.65, 1.0, 0.7, 0.9, 0.6, 0.85, 1.0)
        private const val SPARKLE_LEDS = 8
        private const val SPARKLE_GLINT_MS = 500.0
        // Share of a glint spent brightening; the rest is its fade.
        private const val SPARKLE_RISE = 0.25

        private const val SPLIT_BREATHE_MS = 2400L
        private const val SPLIT_SPOTLIGHT_STEP_MS = 900L
        private const val SPLIT_ROTATE_STEP_MS = 800L

        /**
         * How long [renderBatteryFrame] takes to repeat for the look it would show, so it can be
         * handed to the hardware as one loop. Looks that don't move repeat at any length.
         */
        fun batteryLoopMs(pattern: BatteryPattern, charging: Boolean, full: Boolean, low: Boolean, lowPattern: LowBatteryPattern): Long = when {
            full -> BATTERY_FULL_SWEEP_PERIOD_MS
            low && !charging -> when (lowPattern) {
                LowBatteryPattern.HEARTBEAT -> BATTERY_HEARTBEAT_MS
                LowBatteryPattern.BREATHE -> BATTERY_BREATHE_MS
                LowBatteryPattern.SOLID -> STATIC_LOOP_MS
            }
            pattern == BatteryPattern.GAUGE -> STATIC_LOOP_MS
            else -> BATTERY_BREATHE_MS
        }

        /** How long [renderSplitFrame] takes to repeat for [colorCount] arcs. */
        fun splitLoopMs(animation: SplitAnimation, colorCount: Int, ledCount: Int, speed: Float = DEFAULT_SPEED): Long {
            val ownPace = when (animation) {
                SplitAnimation.BREATHE -> SPLIT_BREATHE_MS
                SplitAnimation.SOLID -> return STATIC_LOOP_MS
                SplitAnimation.SPOTLIGHT -> SPLIT_SPOTLIGHT_STEP_MS * (splitLayout(colorCount, ledCount).max() + 1)
                SplitAnimation.ROTATE -> SPLIT_ROTATE_STEP_MS * maxOf(1, ledCount)
            }
            return (ownPace / clampSpeed(speed)).roundToLong()
        }

        private const val STATIC_LOOP_MS = 1000L

        /** Each arc needs at least one lit LED plus its gap, and more than four arcs stop being countable. */
        const val MAX_SPLIT_SEGMENTS = 4

        /**
         * Maps each LED to the arc index it belongs to, or -1 for a gap. Arcs are always the same
         * size as each other. Two arcs split the ring in half, 2 lit + 2 dark each on 8 LEDs: a
         * single dark LED is not enough of a gap on the diffused ring and the two halves merge into
         * one blended circle. Three or more use four fixed single-LED slots at the quarter points,
         * so three alerts read as "three of four slots" with one dark slot, rather than as an
         * uneven 2+2+1: eight LEDs cannot be split three ways evenly, and equal arcs with a
         * consistent grid beat equal gaps.
         */
        fun splitLayout(segments: Int, ledCount: Int): IntArray {
            val count = maxOf(1, ledCount)
            val n = segments.coerceIn(1, minOf(MAX_SPLIT_SEGMENTS, maxOf(1, count / 2)))
            val layout = IntArray(count) { -1 }

            if (n >= 3) {
                val stride = maxOf(2, count / MAX_SPLIT_SEGMENTS)
                for (segment in 0 until n) {
                    val at = segment * stride
                    if (at < count) layout[at] = segment
                }
                return layout
            }

            // Each arc takes half of its share of the ring; the other half is its gap.
            val share = count / n
            val size = maxOf(1, share / 2)
            for (segment in 0 until n) {
                val start = segment * share
                for (offset in 0 until size) layout[start + offset] = segment
            }
            return layout
        }

        // Stock Gemini ring effects, read back from the lights service while Gemini played them
        // (ILightsManager.getLightSequence). One row per LED, top LED first; colour steps are
        // evenly spaced over the loop and the last one matches the first so the loop is seamless.
        private val GEMINI_LISTENING_STEPS = arrayOf(
            intArrayOf(0x0099FF, 0x0000FF, 0x0000FF, 0x0000FF, 0x0099FF, 0xC7FCFF, 0xC7FCFF, 0x00FFFF, 0x0099FF),
            intArrayOf(0x00FFFF, 0x00C8FF, 0x0000FF, 0x0000FF, 0x0000FF, 0x0099FF, 0xC7FCFF, 0xC7FCFF, 0x00FFFF),
            intArrayOf(0xC7FCFF, 0x00FFFF, 0x0099FF, 0x0000FF, 0x0000FF, 0x0000FF, 0x0099FF, 0xC7FCFF, 0xC7FCFF),
            intArrayOf(0xC8FCFF, 0xC7FCFF, 0x00FFFF, 0x0099FF, 0x0000FF, 0x0000FF, 0x0000FF, 0x0099FF, 0xC7FCFF),
            intArrayOf(0x0099FF, 0xC7FCFF, 0xC7FCFF, 0x00FFFF, 0x0099FF, 0x0000FF, 0x0000FF, 0x0000FF, 0x0099FF),
            intArrayOf(0x0000FF, 0x0099FF, 0xC7FCFF, 0xC7FCFF, 0x00FFFF, 0x0099FF, 0x0000FF, 0x0000FF, 0x0000FF),
            intArrayOf(0x0000FF, 0x0000FF, 0x0099FF, 0xC7FCFF, 0xC7FCFF, 0x00FFFF, 0x0099FF, 0x0000FF, 0x0000FF),
            intArrayOf(0x0000FF, 0x0000FF, 0x0000FF, 0x0099FF, 0xC7FCFF, 0xC7FCFF, 0x00FFFF, 0x0099FF, 0x0000FF)
        )
        private val GEMINI_THINKING_STEPS = arrayOf(
            intArrayOf(0x0099FF, 0x0000FF, 0x0000FF, 0x0000FF, 0x0099FF, 0xC7FCFF, 0xC7FCFF, 0xC7FCFF, 0x0099FF),
            intArrayOf(0x00FFFF, 0x0099FF, 0x0000FF, 0x0000FF, 0x0000FF, 0x0099FF, 0x00C7FF, 0xC7FCFF, 0xC7FCFF),
            intArrayOf(0xC7FCFF, 0x00FFFF, 0x0099FF, 0x0000FF, 0x0000FF, 0x0000FF, 0x0099FF, 0x00C7FF, 0xC7FCFF),
            intArrayOf(0xC7FCFF, 0xC7FCFF, 0x00FFFF, 0x0099FF, 0x0000FF, 0x0000FF, 0x0000FF, 0x0099FF, 0x00C7FF),
            intArrayOf(0x0099FF, 0xC7FCFF, 0xC7FCFF, 0x00FFFF, 0x0099FF, 0x0000FF, 0x0000FF, 0x0000FF, 0x0099FF),
            intArrayOf(0x0000FF, 0x0099FF, 0xC7FCFF, 0xC7FCFF, 0x00FFFF, 0x0099FF, 0x0000FF, 0x0000FF, 0x0000FF),
            intArrayOf(0x0000FF, 0x0000FF, 0x0099FF, 0xC7FCFF, 0xC7FCFF, 0x00FFFF, 0x0099FF, 0x0000FF, 0x0000FF),
            intArrayOf(0x0000FF, 0x0000FF, 0x0000F4, 0x3399FF, 0xC7FCFF, 0xC7FCFF, 0xC7FCFF, 0x0099FF, 0x0000FF)
        )
        // Per LED: (end of fade out, end of dark hold, back at full colour) in ms, and the colour.
        private val GEMINI_REPLYING_KEYS = arrayOf(
            longArrayOf(500, 1000, 1300) to 0xFFFF00,
            longArrayOf(500, 1000, 1300) to 0xFF4600,
            longArrayOf(500, 750, 1133) to 0x9600FF,
            longArrayOf(500, 500, 966) to 0x0000FF,
            longArrayOf(500, 500, 966) to 0x0000FF,
            longArrayOf(500, 500, 966) to 0x0000FF,
            longArrayOf(500, 750, 1133) to 0x0000FF,
            longArrayOf(500, 1000, 1300) to 0x00FF00
        )

        private const val BATTERY_BREATHE_MS = 2200L
        private const val BATTERY_HEARTBEAT_MS = 1800L
        private const val BATTERY_FULL_SWEEP_PERIOD_MS = 10_000L
        private const val BATTERY_FULL_SWEEP_DURATION_MS = 900L
    }
}

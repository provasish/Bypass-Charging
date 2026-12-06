// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlin.math.roundToInt

/** The backdrop that glass surfaces blur. Provided by the screen root. */
val LocalHaze = compositionLocalOf<HazeState?> { null }

/**
 * Design tokens. Direction: a bench power supply at night. Graphite
 * instrument glass, quiet readouts, and one indicator colour per state.
 */
object Glass {
    // Graphite ramp.
    val Base = Color(0xFF0E0F12)
    val Text = Color(0xFFEDEDED)      // primary
    // Both keep 4.5:1 or better on the brightest tinted glass, not just on
    // plain graphite.
    val Muted = Color(0xFFB4B4B9)     // secondary
    val Faint = Color(0xFF9E9EA4)     // muted: meta and captions only
    val Hairline = Color.White.copy(alpha = 0.10f)
    val Raised = Color.White.copy(alpha = 0.06f)
    /** Card edge, lit from above so panels hold their shape on the dark mesh. */
    val Edge = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.08f)),
    )

    // State indicators, toned to sit inside the ramp.
    val Green = Color(0xFF4CC38A)
    val Blue = Color(0xFF5B9DF5)
    val Amber = Color(0xFFE8A33D)
    val Red = Color(0xFFE5484D)

    /** One easing curve for every transition. */
    val Ease = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    val Style = HazeStyle(
        // Let the blurred backdrop show through clearly (music-app style glass):
        // a translucent base, a soft white frost, and a strong blur radius.
        backgroundColor = Color.Transparent,
        tints = listOf(HazeTint(Color.White.copy(alpha = 0.12f))),
        blurRadius = 32.dp,
        noiseFactor = 0.03f,
        // Android 10/11 can't blur: a translucent dark pane instead.
        fallbackTint = HazeTint(Color(0xB31A1B1F)),
    )
}

/** Full-resolution backdrop blur used by every glass surface. */
fun Modifier.glassBlur(state: HazeState): Modifier =
    hazeEffect(state = state, style = Glass.Style)

/**
 * Bakes the iOS frosted-glass look into a panel so it reads as glass even
 * when live backdrop blur is unavailable: a milky translucent fill, a fine
 * frost grain, and a soft top light. Generated once per size (fixed seed)
 * so the grain never flickers between recompositions.
 */
fun Modifier.frostPanel(milk: Float = 0.06f, grain: Float = 0.05f): Modifier =
    drawWithCache {
        val rnd = java.util.Random(7)
        val dots = Path()
        val n = ((size.width * size.height) / 700f).toInt().coerceIn(300, 1400)
        for (i in 0 until n) {
            val x = rnd.nextFloat() * size.width
            val y = rnd.nextFloat() * size.height
            val r = 0.4f + rnd.nextFloat() * 1.3f
            dots.addOval(Rect(x - r, y - r, x + r, y + r))
        }
        onDrawBehind {
            // Milky fill: the "milk" of frosted glass, tinted by what's behind.
            drawRect(Color.White.copy(alpha = milk))
            // Frost grain: fine speckle that sells the texture.
            drawPath(dots, Color.White.copy(alpha = grain))
            // Top light: where the room light catches the pane.
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.08f), Color.Transparent),
                ),
            )
        }
    }

/** Raised fill and hairline for small elements inside a glass panel. */
fun Modifier.glassChip(shape: Shape, tint: Color = Color.Transparent): Modifier =
    clip(shape)
        .background(Glass.Raised)
        .background(tint)
        .border(1.dp, Glass.Hairline, shape)

/** Frosted-glass panel: blurred backdrop, light frost and a hairline edge. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    contentPadding: Dp = 20.dp,
    tint: Color = Color.Transparent,
    content: @Composable ColumnScope.() -> Unit,
) {
    val haze = LocalHaze.current
    val tintColor by animateColorAsState(tint, tween(300, easing = Glass.Ease), label = "cardTint")
    Column(
        modifier
            .clip(shape)
            .then(if (haze != null) Modifier.glassBlur(haze) else Modifier.background(Color(0xB31A1B1F)))
            // Frosted glass: milky fill + frost grain + top light, baked in so
            // the panel reads as iOS glass even without live backdrop blur.
            .frostPanel()
            .background(tintColor)
            .border(1.dp, Glass.Edge, shape)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * Switch with a white knob on a track that fills with [accent]. Pass a null
 * [onCheckedChange] when the whole row around it is the toggle: the row then
 * owns the touch target and what a screen reader announces.
 */
@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = Glass.Green,
    width: Dp = 52.dp,
    height: Dp = 32.dp,
) {
    val view = LocalView.current
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(160, easing = Glass.Ease),
        label = "switch",
    )
    val track by animateColorAsState(
        if (checked) accent else Color.White.copy(alpha = 0.14f),
        animationSpec = tween(160, easing = Glass.Ease),
        label = "track",
    )
    val interactive = if (onCheckedChange == null) Modifier else Modifier.toggleable(
        value = checked,
        enabled = enabled,
        role = Role.Switch,
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
    ) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        onCheckedChange(it)
    }
    Canvas(modifier.size(width, height).then(interactive)) {
        val alpha = if (enabled) 1f else 0.4f
        val r = size.height / 2
        drawRoundRect(track.copy(alpha = track.alpha * alpha), cornerRadius = CornerRadius(r, r))
        val pad = 3.dp.toPx()
        val knobR = r - pad
        val x = pad + knobR + (size.width - 2 * (pad + knobR)) * progress
        drawCircle(Color.Black.copy(alpha = 0.18f * alpha), knobR, Offset(x, r + 1.dp.toPx()))
        drawCircle(Color.White.copy(alpha = alpha), knobR, Offset(x, r))
    }
}

/** A labelled row with a switch, used in the settings cards. */
@Composable
fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    accent: Color = Glass.Green,
) {
    val view = LocalView.current
    // The whole row is the switch: a big touch target, and a screen reader
    // reads it as one control ("Charge limit, switch, on").
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .toggleable(value = checked, enabled = enabled, role = Role.Switch) {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onCheckedChange(it)
            }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp).alpha(if (enabled) 1f else 0.5f)) {
            Text(title, color = Glass.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(
                    subtitle,
                    color = Glass.Muted,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        GlassSwitch(checked, null, enabled = enabled, accent = accent)
    }
}

/** Thin track with a white knob, snapping to [step]. */
@Composable
fun GlassSlider(
    value: Int,
    range: IntRange,
    step: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = Glass.Green,
    label: String = "",
) {
    val view = LocalView.current
    val latest by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onChange)
    var widthPx by remember { mutableFloatStateOf(1f) }
    val span = (range.last - range.first).toFloat()
    val fraction by animateFloatAsState(
        (value - range.first) / span,
        animationSpec = tween(120, easing = Glass.Ease),
        label = "slider",
    )

    fun valueAt(x: Float): Int {
        val raw = range.first + (x / widthPx).coerceIn(0f, 1f) * span
        return ((raw / step).roundToInt() * step).coerceIn(range.first, range.last)
    }

    fun emit(v: Int) {
        if (v != latest) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            latestOnChange(v)
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics {
                contentDescription = label
                stateDescription = "$value%"
                // Lets TalkBack and switch access step the value, not just read it.
                progressBarRangeInfo = ProgressBarRangeInfo(
                    value.toFloat(),
                    range.first.toFloat()..range.last.toFloat(),
                    steps = (range.last - range.first) / step - 1,
                )
                setProgress { target ->
                    val snapped = ((target / step).roundToInt() * step).coerceIn(range.first, range.last)
                    emit(snapped)
                    true
                }
            }
            .pointerInput(range, step) {
                detectTapGestures { emit(valueAt(it.x)) }
            }
            .pointerInput(range, step) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    emit(valueAt(change.position.x))
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(Modifier.fillMaxWidth().height(48.dp)) {
            widthPx = size.width
            val trackH = 4.dp.toPx()
            val y = size.height / 2
            val knobR = 12.dp.toPx()
            val usable = size.width - 2 * knobR
            val x = knobR + usable * fraction
            drawRoundRect(
                Color.White.copy(alpha = 0.12f),
                topLeft = Offset(knobR, y - trackH / 2),
                size = Size(usable, trackH),
                cornerRadius = CornerRadius(trackH / 2),
            )
            drawRoundRect(
                accent,
                topLeft = Offset(knobR, y - trackH / 2),
                size = Size(x - knobR, trackH),
                cornerRadius = CornerRadius(trackH / 2),
            )
            drawCircle(Color.Black.copy(alpha = 0.2f), knobR, Offset(x, y + 1.dp.toPx()))
            drawCircle(Color.White, knobR, Offset(x, y))
        }
    }
}

/**
 * The signature detail: a small indicator LED, like the ones on a bench
 * supply, next to a quiet text label. Used for status only.
 */
@Composable
fun StatusLed(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Led(color)
        Text(
            text,
            color = Glass.Muted,
            fontSize = 13.sp,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** The indicator LED itself: a solid dot with a faint lens ring. */
@Composable
fun Led(color: Color, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(color)
            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
    )
}

/**
 * The main chart: battery power over the last minute. A smooth line in the
 * state colour on a muted grid, with the live value marked by the LED.
 */
@Composable
fun PowerChart(values: List<Float>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val grid = Color.White.copy(alpha = 0.07f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
        for (i in 0..3) {
            val y = size.height * i / 3f
            drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f, pathEffect = if (i == 3) null else dash)
        }
        if (values.size < 2) return@Canvas

        // Scale from zero so the height of the line means something; give
        // near-idle readings (bypass) a small ceiling instead of noise at full height.
        val max = (values.max()).coerceAtLeast(0.5f) * 1.15f
        val stepX = size.width / (MainViewModel.HISTORY - 1)
        val startX = size.width - stepX * (values.size - 1)
        fun pt(i: Int) = Offset(startX + i * stepX, size.height - (values[i].coerceAtLeast(0f) / max) * size.height)

        val line = Path()
        var prev = pt(0)
        line.moveTo(prev.x, prev.y)
        for (i in 1 until values.size) {
            val p = pt(i)
            val midX = (prev.x + p.x) / 2
            line.cubicTo(midX, prev.y, midX, p.y, p.x, p.y)
            prev = p
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(prev.x, size.height)
            lineTo(startX, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.18f), color.copy(alpha = 0f))))
        drawPath(line, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color, 4.dp.toPx(), prev)
        drawCircle(Color.White.copy(alpha = 0.5f), 4.dp.toPx(), prev, style = Stroke(1.dp.toPx()))
    }
}

/** Section caption above a group of cards. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Glass.Muted,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier.padding(start = 4.dp, top = 32.dp, bottom = 12.dp).semantics { heading() },
    )
}

/** Draws a hairline divider under a row inside a glass card. */
fun Modifier.hairline(): Modifier = drawBehind {
    drawLine(
        Color.White.copy(alpha = 0.08f),
        Offset(0f, size.height),
        Offset(size.width, size.height),
        strokeWidth = 1f,
    )
}

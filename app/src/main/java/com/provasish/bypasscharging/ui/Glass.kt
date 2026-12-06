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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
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
 * iOS-style design tokens. Direction: iOS Control Center / Settings glass —
 * semi-transparent frosted panels, bright hairline borders, near-white text,
 * and system accent colours. The ramp reads as glass on the dark mesh.
 */
object Glass {
    // Graphite ramp, iOS-toned.
    val Base = Color(0xFF0E0F12)         // sheet background
    val Text = Color(0xFFFFFFFF)          // iOS primary label
    val Muted = Color(0xFF8E8E93)         // iOS secondary label
    val Faint = Color(0xFF636366)         // iOS tertiary label / captions
    val Hairline = Color.White.copy(alpha = 0.38f)   // iOS bright 1px border
    val Raised = Color.White.copy(alpha = 0.14f)     // subtle raised fill
    /** Card edge, lit from above so panels hold their shape on the dark mesh. */
    val Edge = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.50f), Color.White.copy(alpha = 0.18f)),
    )

    // iOS system accent colours.
    val Green = Color(0xFF34C759)
    val Blue = Color(0xFF0A84FF)
    val Amber = Color(0xFFFF9500)
    val Red = Color(0xFFFF3B30)

    /** One easing curve for every transition. */
    val Ease = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /**
     * iOS-style frost: translucent base so the blurred backdrop shows through,
     * a vibrant white tint, clean blur with minimal noise.
     *
     * Android 10/11 can't blur: a plain raised graphite pane instead.
     */
    val Style = HazeStyle(
        backgroundColor = Base.copy(alpha = 0.82f),
        tints = listOf(HazeTint(Color.White.copy(alpha = 0.14f))),
        blurRadius = 20.dp,
        noiseFactor = 0.02f,
        fallbackTint = HazeTint(Color(0xCC1A1B1F)),
    )
}

/** Full-resolution backdrop blur used by every glass surface. */
fun Modifier.glassBlur(state: HazeState): Modifier =
    hazeEffect(state = state, style = Glass.Style)

/**
 * iOS-style raised fill and bright hairline border for small elements inside
 * a glass panel (chips, buttons, rows).
 */
fun Modifier.glassChip(shape: Shape, tint: Color = Color.Transparent): Modifier =
    clip(shape)
        .background(Glass.Raised)
        .background(tint)
        .border(1.dp, Glass.Hairline, shape)

/**
 * Frosted-glass panel: translucent fill, blurred backdrop, bright hairline
 * edge and a subtle lift so it reads as a sheet floating on the mesh.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    contentPadding: Dp = 20.dp,
    tint: Color = Color.Transparent,
    content: @Composable ColumnScope.() -> Unit,
) {
    val haze = LocalHaze.current
    val tintColor by animateColorAsState(tint, tween(300, easing = Glass.Ease), label = "cardTint")
    Column(
        modifier
            .clip(shape)
            .then(if (haze != null) Modifier.glassBlur(haze) else Modifier.background(Color(0xCC1A1B1F)))
            .background(tintColor)
            .border(1.dp, Glass.Edge, shape)
            .shadow(1.dp, shape = shape)   // iOS-style subtle lift
            .padding(contentPadding),
        content = content,
    )
}

/**
 * iOS-style switch: thin pill track, large white knob, coloured track when on.
 * Pass a null [onCheckedChange] when the whole row around it is the toggle.
 */
@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = Glass.Green,
    width: Dp = 51.dp,
    height: Dp = 31.dp,
) {
    val view = LocalView.current
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(200, easing = Glass.Ease),
        label = "switch",
    )
    val track by animateColorAsState(
        if (checked) accent else Color.White.copy(alpha = 0.28f),
        animationSpec = tween(200, easing = Glass.Ease),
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
        val alpha = if (enabled) 1f else 0.45f
        val r = size.height / 2
        // iOS track: thin rounded rect.
        drawRoundRect(track.copy(alpha = track.alpha * alpha), cornerRadius = CornerRadius(r, r))
        val pad = 3.dp.toPx()
        val knobR = r - pad
        val x = pad + knobR + (size.width - 2 * (pad + knobR)) * progress
        // iOS knob: soft drop shadow, white fill, faint rim.
        drawCircle(Color.Black.copy(alpha = 0.24f * alpha), knobR, Offset(x, r + 1.dp.toPx()))
        drawCircle(Color.White.copy(alpha = alpha), knobR, Offset(x, r))
        drawCircle(Color.White.copy(alpha = 0.12f * alpha), knobR - 1f, Offset(x, r), style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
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
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .toggleable(value = checked, enabled = enabled, role = Role.Switch) {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onCheckedChange(it)
            }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp).alpha(if (enabled) 1f else 0.5f)) {
            Text(title, color = Glass.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(
                    subtitle,
                    color = Glass.Muted,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
        GlassSwitch(checked, null, enabled = enabled, accent = accent)
    }
}

/** Thin track with a white knob, snapping to [step]. iOS-style slider. */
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
            .height(44.dp)
            .semantics {
                contentDescription = label
                stateDescription = "$value%"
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
        Canvas(Modifier.fillMaxWidth().height(44.dp)) {
            widthPx = size.width
            val trackH = 3.dp.toPx()
            val y = size.height / 2
            val knobR = 11.dp.toPx()
            val usable = size.width - 2 * knobR
            val x = knobR + usable * fraction
            // Track: thin iOS line.
            drawRoundRect(
                Color.White.copy(alpha = 0.20f),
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
            // Knob: white with soft shadow.
            drawCircle(Color.Black.copy(alpha = 0.20f), knobR, Offset(x, y + 1.dp.toPx()))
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
            .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape),
    )
}

/**
 * The main chart: battery power over the last minute. A smooth line in the
 * state colour on a muted grid, with the live value marked by the LED.
 */
@Composable
fun PowerChart(values: List<Float>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val grid = Color.White.copy(alpha = 0.06f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
        for (i in 0..3) {
            val y = size.height * i / 3f
            drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f, pathEffect = if (i == 3) null else dash)
        }
        if (values.size < 2) return@Canvas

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
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.16f), color.copy(alpha = 0f))))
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
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier.padding(start = 4.dp, top = 32.dp, bottom = 10.dp).semantics { heading() },
    )
}

/** Draws a hairline divider under a row inside a glass card. */
fun Modifier.hairline(): Modifier = drawBehind {
    drawLine(
        Color.White.copy(alpha = 0.14f),
        Offset(0f, size.height),
        Offset(size.width, size.height),
        strokeWidth = 1f,
    )
}

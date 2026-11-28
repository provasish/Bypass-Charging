// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlin.math.abs
import kotlin.math.roundToInt

/** The backdrop that glass surfaces blur. Provided by the screen root. */
val LocalHaze = compositionLocalOf<HazeState?> { null }

object Glass {
    val Base = Color(0xFF06070B)
    val Text = Color(0xFFF5F6FA)
    val Muted = Color(0xB3EBEEF5)
    val Faint = Color(0x66EBEEF5)
    val Green = Color(0xFF34D399)
    val Blue = Color(0xFF5AA9FF)
    val Amber = Color(0xFFFFB547)
    val Red = Color(0xFFFF5A6A)

    val Style = HazeStyle(
        backgroundColor = Base,
        // White frost, brighter at the top like glass catching light.
        tints = listOf(
            HazeTint(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.17f),
                    1f to Color.White.copy(alpha = 0.07f),
                ),
            ),
        ),
        // Soft enough that the orbs behind stay recognisable as shapes.
        blurRadius = 24.dp,
        // A little grain is what makes it look frosted rather than smoked.
        noiseFactor = 0.09f,
        // Android 10/11 can't blur: use a translucent pane instead.
        fallbackTint = HazeTint(Color(0xCC2A2F45)),
    )

    /** Light catching the top-left edge, fading out towards the bottom-right. */
    val Rim = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.65f),
        0.25f to Color.White.copy(alpha = 0.18f),
        0.65f to Color.White.copy(alpha = 0.05f),
        1f to Color.White.copy(alpha = 0.30f),
    )

    /** Diagonal highlight across the top-left of a panel. */
    val Sheen = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.14f),
        0.4f to Color.White.copy(alpha = 0.02f),
        0.6f to Color.Transparent,
    )

    /** Fill for small glass elements that sit on top of a glass panel. */
    val ChipFill = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.16f),
        1f to Color.White.copy(alpha = 0.07f),
    )
}

/** Full-resolution backdrop blur used by every glass surface. */
fun Modifier.glassBlur(state: HazeState): Modifier =
    hazeEffect(state = state, style = Glass.Style)

/** Frosted fill and lit rim for small glass elements (chips, buttons, bubbles). */
fun Modifier.glassChip(shape: Shape, tint: Color = Color.Transparent): Modifier =
    clip(shape)
        .background(Glass.ChipFill)
        .background(tint)
        .border(1.dp, Glass.Rim, shape)

/** Frosted-glass panel: blurred backdrop, soft tint, bright rim and top sheen. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    contentPadding: Dp = 18.dp,
    tint: Color = Color.Transparent,
    content: @Composable ColumnScope.() -> Unit,
) {
    val haze = LocalHaze.current
    val tintColor by animateColorAsState(tint, tween(500), label = "cardTint")
    Column(
        modifier
            .clip(shape)
            .then(if (haze != null) Modifier.glassBlur(haze) else Modifier.background(Color(0xCC2A2F45)))
            .background(Brush.verticalGradient(listOf(tintColor, tintColor.copy(alpha = tintColor.alpha * 0.3f))))
            .background(Glass.Sheen)
            .border(1.2.dp, Glass.Rim, shape)
            .padding(contentPadding),
        content = content,
    )
}

/** iOS-style switch: springy white knob on a track that fills with [accent]. */
@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = Glass.Green,
    width: Dp = 56.dp,
    height: Dp = 34.dp,
) {
    val view = LocalView.current
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "switch",
    )
    val track by animateColorAsState(
        if (checked) accent else Color.White.copy(alpha = 0.16f),
        label = "track",
    )
    Canvas(
        modifier
            .size(width, height)
            .semantics {
                stateDescription = if (checked) "On" else "Off"
            }
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onCheckedChange(!checked)
            },
    ) {
        val alpha = if (enabled) 1f else 0.4f
        val r = size.height / 2
        drawRoundRect(track.copy(alpha = track.alpha * alpha), cornerRadius = CornerRadius(r, r))
        drawRoundRect(
            Color.White.copy(alpha = 0.18f * alpha),
            cornerRadius = CornerRadius(r, r),
            style = Stroke(1.dp.toPx()),
        )
        val pad = 2.5.dp.toPx()
        val knobR = r - pad
        val x = pad + knobR + (size.width - 2 * (pad + knobR)) * progress
        drawCircle(Color.Black.copy(alpha = 0.25f * alpha), knobR, Offset(x, r + 1.5.dp.toPx()))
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
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Glass.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, color = Glass.Muted, fontSize = 13.sp, lineHeight = 17.sp)
            }
        }
        GlassSwitch(checked, onCheckedChange, enabled = enabled, accent = accent)
    }
}

/** Thin capsule slider with a glass knob, snapping to [step]. */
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
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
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
            .height(36.dp)
            .semantics { contentDescription = label; stateDescription = "$value%" }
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
        Canvas(Modifier.fillMaxWidth().height(36.dp)) {
            widthPx = size.width
            val trackH = 6.dp.toPx()
            val y = size.height / 2
            val knobR = 13.dp.toPx()
            val usable = size.width - 2 * knobR
            val x = knobR + usable * fraction
            drawRoundRect(
                Color.White.copy(alpha = 0.14f),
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
            drawCircle(Color.Black.copy(alpha = 0.3f), knobR, Offset(x, y + 2.dp.toPx()))
            drawCircle(Color.White, knobR, Offset(x, y))
        }
    }
}

/** Small capsule label. */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier
            .glassChip(CircleShape, tint = color.copy(alpha = 0.10f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Text(
            text,
            color = Glass.Text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

/** Line chart with a soft gradient fill underneath, newest value at the right. */
@Composable
fun Sparkline(values: List<Float>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        var min = values.min()
        var max = values.max()
        // Don't blow sensor noise up to full height: give the chart a floor
        // span proportional to the values themselves.
        val floor = maxOf(abs(max), abs(min)) * 0.25f + 0.01f
        if (max - min < floor) {
            val mid = (max + min) / 2
            min = mid - floor / 2
            max = mid + floor / 2
        }
        val range = max - min
        val stepX = size.width / (MainViewModel.HISTORY - 1)
        val startX = size.width - stepX * (values.size - 1)
        fun pt(i: Int) = Offset(
            startX + i * stepX,
            size.height * 0.92f - ((values[i] - min) / range) * size.height * 0.84f,
        )

        val line = Path()
        var last = pt(0)
        line.moveTo(last.x, last.y)
        for (i in 1 until values.size) {
            last = pt(i)
            line.lineTo(last.x, last.y)
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(last.x, size.height)
            lineTo(startX, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent)))
        drawPath(line, color, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color.copy(alpha = 0.25f), 6.dp.toPx(), last)
        drawCircle(color, 2.8.dp.toPx(), last)
    }
}

/** Faint section caption above a group of cards. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        color = Glass.Faint,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.2.sp,
        modifier = modifier.padding(start = 6.dp, top = 22.dp, bottom = 8.dp),
    )
}

/** Draws a hairline divider inside glass cards. */
fun Modifier.hairline(): Modifier = drawBehind {
    drawLine(
        Color.White.copy(alpha = 0.08f),
        Offset(0f, size.height),
        Offset(size.width, size.height),
        strokeWidth = 1f,
    )
}

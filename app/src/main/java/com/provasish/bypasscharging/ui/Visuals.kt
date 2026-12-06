// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * What the hardware is doing. Each state has one indicator colour (the
 * accent) and two deep shades of the same hue for the backdrop.
 */
enum class Mode(val accent: Color, val fieldA: Color, val fieldB: Color) {
    BYPASS(Glass.Green, Color(0xFF1F7A5A), Color(0xFF155E62)),
    CHARGING(Glass.Blue, Color(0xFF2B5CA8), Color(0xFF1D4276)),
    BATTERY(Glass.Amber, Color(0xFF8A5B1F), Color(0xFF65401B)),
}

/**
 * The mesh behind the glass: a graphite field with two broad, soft washes
 * in the current state's hue. One hue at a time, so the backdrop reads as
 * the room's light rather than decoration.
 *
 * It doesn't move: every change here makes every glass panel re-blur. The
 * hue still fades when the charging state changes.
 */
@Composable
fun AuroraBackground(mode: Mode, modifier: Modifier = Modifier) {
    val spec = tween<Color>(600, easing = Glass.Ease)
    val a by animateColorAsState(mode.fieldA, spec, label = "a")
    val b by animateColorAsState(mode.fieldB, spec, label = "b")

    Canvas(modifier) {
        drawRect(
            Brush.verticalGradient(
                0f to Color(0xFF1A1C22),
                1f to Glass.Base,
            ),
        )
        val w = size.width
        val h = size.height

        fun field(color: Color, cx: Float, cy: Float, r: Float, alpha: Float) {
            val center = Offset(cx, cy)
            drawCircle(
                Brush.radialGradient(
                    0f to color.copy(alpha = alpha),
                    0.4f to color.copy(alpha = alpha * 0.6f),
                    0.75f to color.copy(alpha = alpha * 0.18f),
                    1f to Color.Transparent,
                    center = center,
                    radius = r,
                ),
                radius = r,
                center = center,
            )
        }

        // Rich, high-contrast washes so the frosted glass has colour to
        // diffuse — matching the reference's vibrant backdrop.
        field(a, w * 0.15f, h * 0.04f, w * 1.35f, 0.95f)
        field(b, w * 1.00f, h * 0.55f, w * 1.25f, 0.85f)
        field(a, w * 0.90f, h * 0.92f, w * 1.00f, 0.65f)
        field(b, w * 0.05f, h * 0.70f, w * 0.90f, 0.55f)
    }
}

/**
 * The instrument: a dial of ticks with the battery level as a solid arc in
 * the state colour, and the reading in the middle.
 */
@Composable
fun BatteryRing(
    level: Int,
    mode: Mode,
    headline: String,
    detail: String,
    modifier: Modifier = Modifier,
    diameter: Dp = 256.dp,
) {
    val sweep by animateFloatAsState(
        (level.coerceIn(0, 100)) / 100f,
        animationSpec = tween(400, easing = Glass.Ease),
        label = "sweep",
    )
    val accent by animateColorAsState(mode.accent, tween(400, easing = Glass.Ease), label = "accent")

    Box(modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(diameter)) {
            val stroke = 12.dp.toPx()
            val inset = stroke / 2 + 4.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            val r = arcSize.width / 2

            // Dial ticks, every 10% a longer one, like a meter face.
            val ticks = 50
            val tickOuter = r - stroke / 2 - 8.dp.toPx()
            for (i in 0 until ticks) {
                val f = i / ticks.toFloat()
                val angle = (f * 2 * PI - PI / 2).toFloat()
                val major = i % 5 == 0
                val len = if (major) 8.dp.toPx() else 4.dp.toPx()
                val dir = Offset(cos(angle), sin(angle))
                drawLine(
                    Color.White.copy(alpha = if (major) 0.28f else 0.12f),
                    center + dir * (tickOuter - len),
                    center + dir * tickOuter,
                    strokeWidth = 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            drawArc(
                Color.White.copy(alpha = 0.08f), 0f, 360f, false,
                topLeft = topLeft, size = arcSize, style = Stroke(stroke),
            )
            rotate(-90f) {
                drawArc(
                    accent, 0f, 360f * sweep, false,
                    topLeft = topLeft, size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            if (sweep > 0.005f) {
                val a = (sweep * 2 * PI - PI / 2).toFloat()
                val tip = center + Offset(cos(a), sin(a)) * r
                drawCircle(Color.White, stroke * 0.22f, tip)
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(diameter * 0.6f),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    if (level >= 0) "$level" else "--",
                    style = TextStyle(
                        fontFamily = AppFont,
                        color = Glass.Text,
                        fontSize = 64.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-1.5).sp,
                        fontFeatureSettings = "tnum",
                    ),
                )
                Text(
                    "%",
                    color = Glass.Muted,
                    fontSize = 20.sp,
                    modifier = Modifier.padding(top = 12.dp, start = 4.dp),
                )
            }
            Text(headline, color = accent, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            Text(
                detail,
                color = Glass.Muted,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = AppFont, fontFeatureSettings = "tnum"),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/**
 * Charger -> phone -> battery. Each node is a raised glass disc with its
 * label underneath; a lit node gets the indicator LED. Moving dots show
 * where the energy actually goes (live, so they keep moving).
 */
@Composable
fun PowerFlow(
    plugged: Boolean,
    batteryFlow: Int, // +1 into battery, -1 out of battery, 0 idle
    level: Int,
    accent: Color,
    labels: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
) {
    val phase by rememberInfiniteTransition(label = "flow").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing)),
        label = "phase",
    )
    val tint by animateColorAsState(accent, tween(400, easing = Glass.Ease), label = "tint")
    val node = 56.dp

    Box(modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(node)) {
            val cy = size.height / 2
            val xs = floatArrayOf(size.width / 6, size.width / 2, size.width * 5 / 6)
            val gap = node.toPx() / 2 + 8.dp.toPx()
            link(xs[0] + gap, xs[1] - gap, cy, if (plugged) 1 else 0, phase, tint)
            link(xs[1] + gap, xs[2] - gap, cy, batteryFlow, phase, tint)
        }
        Row(Modifier.fillMaxWidth()) {
            val nodes = listOf<DrawScope.(Float) -> Unit>(
                { s -> drawPlug(center, s, if (plugged) Glass.Text else Glass.Faint) },
                { s -> drawPhone(center, s, Glass.Text) },
                { s -> drawBattery(center, s, level, tint) },
            )
            nodes.forEachIndexed { i, paint ->
                val lit = when (i) {
                    0 -> plugged
                    2 -> batteryFlow != 0
                    else -> false
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(node)) {
                        Box(Modifier.size(node).glassChip(CircleShape), contentAlignment = Alignment.Center) {
                            Canvas(Modifier.fillMaxSize().padding(16.dp)) { this.paint(size.minDimension) }
                        }
                        if (lit) {
                            Led(tint, Modifier.align(Alignment.TopEnd).offset(x = (-4).dp, y = 4.dp), size = 8.dp)
                        }
                    }
                    labels.getOrNull(i)?.let { (title, value) ->
                        Text(
                            title,
                            color = Glass.Faint,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        Text(
                            value,
                            color = Glass.Text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = AppFont, fontFeatureSettings = "tnum"),
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.link(x0: Float, x1: Float, y: Float, dir: Int, phase: Float, color: Color) {
    val active = dir != 0
    drawLine(
        Color.White.copy(alpha = if (active) 0.14f else 0.06f),
        Offset(x0, y), Offset(x1, y),
        strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
    )
    if (!active) return
    val len = x1 - x0
    val dots = 3
    for (i in 0 until dots) {
        var f = (phase + i.toFloat() / dots) % 1f
        if (dir < 0) f = 1f - f
        val edge = (minOf(f, 1f - f) * 5f).coerceIn(0f, 1f)
        drawCircle(color.copy(alpha = edge), 2.5.dp.toPx(), Offset(x0 + len * f, y))
    }
}

private fun DrawScope.drawPlug(c: Offset, s: Float, color: Color) {
    val stroke = Stroke(s * 0.07f, cap = StrokeCap.Round)
    val bodyW = s * 0.52f
    val bodyH = s * 0.36f
    val top = c.y - s * 0.16f
    for (dx in floatArrayOf(-bodyW * 0.25f, bodyW * 0.25f)) {
        drawLine(color, Offset(c.x + dx, top - s * 0.24f), Offset(c.x + dx, top), strokeWidth = s * 0.07f, cap = StrokeCap.Round)
    }
    drawRoundRect(
        color, topLeft = Offset(c.x - bodyW / 2, top), size = Size(bodyW, bodyH),
        cornerRadius = CornerRadius(s * 0.12f), style = stroke,
    )
    val cable = Path().apply {
        moveTo(c.x, top + bodyH)
        cubicTo(c.x, top + bodyH + s * 0.18f, c.x - s * 0.18f, top + bodyH + s * 0.12f, c.x - s * 0.2f, top + bodyH + s * 0.3f)
    }
    drawPath(cable, color, style = stroke)
}

private fun DrawScope.drawPhone(c: Offset, s: Float, color: Color) {
    val w = s * 0.56f
    val h = s * 0.96f
    drawRoundRect(
        color, topLeft = Offset(c.x - w / 2, c.y - h / 2), size = Size(w, h),
        cornerRadius = CornerRadius(s * 0.13f), style = Stroke(s * 0.07f),
    )
    drawLine(
        color, Offset(c.x - w * 0.16f, c.y + h * 0.34f), Offset(c.x + w * 0.16f, c.y + h * 0.34f),
        strokeWidth = s * 0.06f, cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawBattery(c: Offset, s: Float, level: Int, fill: Color) {
    val w = s * 0.54f
    val h = s * 0.88f
    val left = c.x - w / 2
    val top = c.y - h / 2 + s * 0.05f
    val stroke = s * 0.07f
    drawRoundRect(
        Glass.Text, topLeft = Offset(c.x - w * 0.2f, top - s * 0.1f), size = Size(w * 0.4f, s * 0.1f),
        cornerRadius = CornerRadius(s * 0.03f),
    )
    drawRoundRect(
        Glass.Text, topLeft = Offset(left, top), size = Size(w, h),
        cornerRadius = CornerRadius(s * 0.12f), style = Stroke(stroke),
    )
    val pad = stroke * 1.6f
    val innerH = h - pad * 2
    val filled = innerH * (level.coerceIn(0, 100) / 100f)
    drawRoundRect(
        fill, topLeft = Offset(left + pad, top + pad + innerH - filled), size = Size(w - pad * 2, filled),
        cornerRadius = CornerRadius(s * 0.05f),
    )
}

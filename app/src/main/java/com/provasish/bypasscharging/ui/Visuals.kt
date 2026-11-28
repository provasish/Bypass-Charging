// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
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

/** What the hardware is doing, which drives every colour in the UI. */
enum class Mode(val accent: Color, val glowA: Color, val glowB: Color, val glowC: Color) {
    BYPASS(Glass.Green, Color(0xFF10B981), Color(0xFF06B6D4), Color(0xFF6366F1)),
    CHARGING(Glass.Blue, Color(0xFF3B82F6), Color(0xFFA855F7), Color(0xFF06B6D4)),
    BATTERY(Glass.Amber, Color(0xFFF59E0B), Color(0xFFEC4899), Color(0xFF8B5CF6)),
}

/**
 * The scene behind the glass: a deep gradient with glossy colour orbs spread
 * down the screen. Glassmorphism only reads as glass when there are distinct
 * shapes behind the panels to soften, so the orbs have defined edges.
 *
 * It deliberately doesn't move: every change here forces every glass panel
 * to re-blur. The colours still fade smoothly when the charging mode changes.
 */
@Composable
fun AuroraBackground(mode: Mode, modifier: Modifier = Modifier) {
    val spec = tween<Color>(1200)
    val a by animateColorAsState(mode.glowA, spec, label = "a")
    val b by animateColorAsState(mode.glowB, spec, label = "b")
    val c by animateColorAsState(mode.glowC, spec, label = "c")

    Canvas(modifier) {
        drawRect(
            Brush.verticalGradient(
                0f to Color(0xFF0B1026),
                0.5f to Color(0xFF110B24),
                1f to Glass.Base,
            ),
        )
        val w = size.width
        val h = size.height

        fun orb(color: Color, cx: Float, cy: Float, r: Float) {
            val center = Offset(cx, cy)
            // Soft halo so the orb glows into the dark around it.
            drawCircle(
                Brush.radialGradient(
                    0f to color.copy(alpha = 0.32f),
                    1f to Color.Transparent,
                    center = center,
                    radius = r * 1.9f,
                ),
                radius = r * 1.9f,
                center = center,
            )
            // Glossy body: lit from the top-left, deeper towards the edge.
            drawCircle(
                Brush.radialGradient(
                    0f to lerp(color, Color.White, 0.45f),
                    0.55f to color,
                    1f to lerp(color, Color.Black, 0.35f),
                    center = center + Offset(-r * 0.4f, -r * 0.45f),
                    radius = r * 1.6f,
                ),
                radius = r,
                center = center,
            )
        }

        orb(a, w * 0.88f, h * 0.09f, w * 0.40f)
        orb(b, w * 0.02f, h * 0.30f, w * 0.34f)
        orb(c, w * 0.62f, h * 0.43f, w * 0.10f)
        orb(c, w * 0.98f, h * 0.55f, w * 0.30f)
        orb(a, w * 0.14f, h * 0.71f, w * 0.27f)
        orb(b, w * 0.82f, h * 0.90f, w * 0.36f)

        // Gentle overall dimming keeps white text readable over the orbs.
        drawRect(Glass.Base.copy(alpha = 0.18f))
    }
}

/**
 * Activity-ring style battery gauge: tick dial, gradient arc with a glowing
 * end cap, and the percentage with status inside.
 */
@Composable
fun BatteryRing(
    level: Int,
    mode: Mode,
    headline: String,
    detail: String,
    modifier: Modifier = Modifier,
    diameter: Dp = 260.dp,
) {
    val sweep by animateFloatAsState(
        (level.coerceIn(0, 100)) / 100f,
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "sweep",
    )
    val accent by animateColorAsState(mode.accent, tween(900), label = "accent")
    val breathe by rememberInfiniteTransition(label = "breathe").animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "b",
    )
    val glow = if (mode == Mode.BATTERY) 0.6f else breathe

    Box(modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(diameter)) {
            val stroke = 20.dp.toPx()
            val inset = stroke / 2 + 6.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            val r = arcSize.width / 2

            // Ambient glow.
            drawCircle(
                Brush.radialGradient(
                    0f to accent.copy(alpha = 0.26f * glow),
                    0.7f to accent.copy(alpha = 0.08f * glow),
                    1f to Color.Transparent,
                ),
                radius = size.minDimension / 2,
            )

            // Dial ticks inside the ring; the ones already "filled" light up.
            val ticks = 60
            val tickOuter = r - stroke / 2 - 8.dp.toPx()
            for (i in 0 until ticks) {
                val f = i / ticks.toFloat()
                val angle = (f * 2 * PI - PI / 2).toFloat()
                val major = i % 5 == 0
                val len = if (major) 8.dp.toPx() else 4.dp.toPx()
                val dir = Offset(cos(angle), sin(angle))
                drawLine(
                    if (f <= sweep) accent.copy(alpha = if (major) 0.7f else 0.4f) else Color.White.copy(alpha = if (major) 0.18f else 0.08f),
                    center + dir * (tickOuter - len),
                    center + dir * tickOuter,
                    strokeWidth = if (major) 2.dp.toPx() else 1.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Track.
            drawArc(
                Color.White.copy(alpha = 0.08f), 0f, 360f, false,
                topLeft = topLeft, size = arcSize, style = Stroke(stroke),
            )

            rotate(-90f) {
                drawArc(
                    Brush.sweepGradient(
                        0f to accent.copy(alpha = 0.35f),
                        sweep.coerceAtLeast(0.01f) to accent,
                        1f to accent.copy(alpha = 0.35f),
                    ),
                    0f, 360f * sweep, false,
                    topLeft = topLeft, size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }

            // Glowing end cap at the tip of the arc.
            if (sweep > 0.005f) {
                val a = (sweep * 2 * PI - PI / 2).toFloat()
                val tip = center + Offset(cos(a), sin(a)) * r
                drawCircle(accent.copy(alpha = 0.35f * glow), stroke * 0.95f, tip)
                drawCircle(Color.White, stroke * 0.32f, tip)
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(diameter * 0.62f),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    if (level >= 0) "$level" else "--",
                    style = TextStyle(
                        fontFamily = AppFont,
                        color = Glass.Text,
                        fontSize = 72.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-1.5).sp,
                        fontFeatureSettings = "tnum",
                    ),
                )
                Text(
                    "%",
                    color = Glass.Muted,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 14.dp, start = 2.dp),
                )
            }
            Text(headline, color = accent, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                detail,
                color = Glass.Muted,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = AppFont, fontFeatureSettings = "tnum"),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/**
 * Charger -> phone -> battery. Each node is a glass bubble with its label
 * centred underneath; moving dots show where the energy actually goes.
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
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "phase",
    )
    val tint by animateColorAsState(accent, tween(900), label = "tint")
    val bubble = 58.dp

    Box(modifier.fillMaxWidth()) {
        // Links between the three equal columns, behind the bubbles.
        Canvas(Modifier.fillMaxWidth().height(bubble)) {
            val cy = size.height / 2
            val xs = floatArrayOf(size.width / 6, size.width / 2, size.width * 5 / 6)
            val gap = bubble.toPx() / 2 + 6.dp.toPx()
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
                    1 -> true
                    else -> batteryFlow != 0
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .size(bubble)
                            .glassChip(CircleShape, tint = if (lit) tint.copy(alpha = 0.22f) else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.fillMaxSize().padding(14.dp)) { this.paint(size.minDimension) }
                    }
                    labels.getOrNull(i)?.let { (title, value) ->
                        Text(
                            title.uppercase(),
                            color = Glass.Faint,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                        Text(
                            value,
                            color = Glass.Text,
                            fontSize = 15.sp,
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
        Color.White.copy(alpha = if (active) 0.16f else 0.07f),
        Offset(x0, y), Offset(x1, y),
        strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round,
    )
    if (!active) return
    val len = x1 - x0
    val dots = 3
    for (i in 0 until dots) {
        var f = (phase + i.toFloat() / dots) % 1f
        if (dir < 0) f = 1f - f
        // Fade dots in and out at the ends of the line.
        val edge = (minOf(f, 1f - f) * 5f).coerceIn(0f, 1f)
        val p = Offset(x0 + len * f, y)
        drawCircle(color.copy(alpha = 0.3f * edge), 7.dp.toPx(), p)
        drawCircle(color.copy(alpha = edge), 3.dp.toPx(), p)
    }
}

private fun DrawScope.drawPlug(c: Offset, s: Float, color: Color) {
    val stroke = Stroke(s * 0.08f, cap = StrokeCap.Round)
    val bodyW = s * 0.52f
    val bodyH = s * 0.36f
    val top = c.y - s * 0.16f
    for (dx in floatArrayOf(-bodyW * 0.25f, bodyW * 0.25f)) {
        drawLine(color, Offset(c.x + dx, top - s * 0.24f), Offset(c.x + dx, top), strokeWidth = s * 0.08f, cap = StrokeCap.Round)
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
        cornerRadius = CornerRadius(s * 0.13f), style = Stroke(s * 0.08f),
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
    val stroke = s * 0.08f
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

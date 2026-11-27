package dev.glassbypass.ui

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What the hardware is doing, which drives every colour in the UI. */
enum class Mode(val accent: Color, val glowA: Color, val glowB: Color, val glowC: Color) {
    BYPASS(Glass.Green, Color(0xFF10B981), Color(0xFF06B6D4), Color(0xFF3B82F6)),
    CHARGING(Glass.Blue, Color(0xFF3B82F6), Color(0xFF8B5CF6), Color(0xFF06B6D4)),
    BATTERY(Glass.Amber, Color(0xFFF59E0B), Color(0xFFEC4899), Color(0xFF8B5CF6)),
}

/**
 * Slowly drifting colour fields behind everything. This is what the glass
 * cards blur, so it is what gives them their tint.
 */
@Composable
fun AuroraBackground(mode: Mode, modifier: Modifier = Modifier) {
    val spec = tween<Color>(1200)
    val a by animateColorAsState(mode.glowA, spec, label = "a")
    val b by animateColorAsState(mode.glowB, spec, label = "b")
    val c by animateColorAsState(mode.glowC, spec, label = "c")
    val t by rememberInfiniteTransition(label = "aurora").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(26_000, easing = LinearEasing)),
        label = "t",
    )

    Canvas(modifier) {
        drawRect(Glass.Base)
        val w = size.width
        val h = size.height
        fun blob(color: Color, cx: Float, cy: Float, r: Float, alpha: Float) {
            val center = Offset(cx, cy)
            drawCircle(
                Brush.radialGradient(
                    listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * 0.35f), Color.Transparent),
                    center = center,
                    radius = r,
                ),
                radius = r,
                center = center,
            )
        }
        blob(a, w * (0.25f + 0.12f * cos(t)), h * (0.16f + 0.05f * sin(t * 2)), w * 0.95f, 0.55f)
        blob(b, w * (0.85f + 0.10f * sin(t)), h * (0.42f + 0.08f * cos(t)), w * 0.85f, 0.42f)
        blob(c, w * (0.30f + 0.15f * sin(t + 1.3f)), h * (0.80f + 0.06f * cos(t * 2)), w * 1.0f, 0.38f)
        // Darken the bottom so text stays readable on long scrolls.
        drawRect(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Glass.Base.copy(alpha = 0.7f)))
    }
}

/** Large battery ring with the percentage and a one-line status inside. */
@Composable
fun BatteryRing(
    level: Int,
    mode: Mode,
    headline: String,
    detail: String,
    modifier: Modifier = Modifier,
    diameter: Dp = 248.dp,
) {
    val sweep by animateFloatAsState(
        (level.coerceIn(0, 100)) / 100f,
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "sweep",
    )
    val accent by animateColorAsState(mode.accent, tween(900), label = "accent")
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "p",
    )

    Box(modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(diameter)) {
            val stroke = 16.dp.toPx()
            val inset = stroke / 2 + 10.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)

            // Soft glow behind the arc.
            drawCircle(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.22f), Color.Transparent)),
                radius = size.minDimension / 2,
            )
            drawArc(
                Color.White.copy(alpha = 0.10f), 0f, 360f, false,
                topLeft = topLeft, size = arcSize, style = Stroke(stroke),
            )
            rotate(-90f) {
                drawArc(
                    Brush.sweepGradient(
                        0f to accent.copy(alpha = 0.55f),
                        sweep.coerceAtLeast(0.01f) to accent,
                        1f to accent.copy(alpha = 0.55f),
                    ),
                    0f, 360f * sweep, false,
                    topLeft = topLeft, size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            // A ripple ring that pulses outward while energy is moving.
            if (mode != Mode.BATTERY) {
                val r = arcSize.width / 2 + stroke * (0.6f + pulse * 1.2f)
                drawCircle(
                    accent.copy(alpha = 0.35f * (1f - pulse)),
                    radius = r,
                    style = Stroke(2.dp.toPx()),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (level >= 0) "$level" else "--",
                style = TextStyle(
                    color = Glass.Text,
                    fontSize = 76.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-3).sp,
                    fontFeatureSettings = "tnum",
                ),
            )
            Text(headline, color = accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(
                detail,
                color = Glass.Muted,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
    }
}

/**
 * Charger -> phone <- battery diagram with moving dots showing where the
 * energy actually goes. In bypass the battery link goes quiet.
 */
@Composable
fun PowerFlow(
    plugged: Boolean,
    batteryFlow: Int, // +1 into battery, -1 out of battery, 0 idle
    level: Int,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val phase by rememberInfiniteTransition(label = "flow").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "phase",
    )
    val tint by animateColorAsState(accent, tween(900), label = "tint")

    Canvas(modifier) {
        val cy = size.height / 2
        val icon = size.height * 0.62f
        val xs = floatArrayOf(icon * 0.6f, size.width / 2, size.width - icon * 0.6f)

        drawPlug(Offset(xs[0], cy), icon, if (plugged) Glass.Text else Glass.Faint)
        drawPhone(Offset(xs[1], cy), icon, Glass.Text)
        drawBattery(Offset(xs[2], cy), icon, level, tint)

        val gap = icon * 0.62f
        link(xs[0] + gap, xs[1] - gap, cy, if (plugged) 1 else 0, phase, tint)
        link(xs[1] + gap, xs[2] - gap, cy, batteryFlow, phase, tint)
    }
}

private fun DrawScope.link(x0: Float, x1: Float, y: Float, dir: Int, phase: Float, color: Color) {
    val active = dir != 0
    drawLine(
        Color.White.copy(alpha = if (active) 0.18f else 0.08f),
        Offset(x0, y), Offset(x1, y),
        strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round,
    )
    if (!active) return
    val len = x1 - x0
    val dots = 4
    for (i in 0 until dots) {
        var f = (phase + i.toFloat() / dots) % 1f
        if (dir < 0) f = 1f - f
        // Fade dots in and out at the ends of the line.
        val edge = minOf(f, 1f - f) * 5f
        drawCircle(
            color.copy(alpha = edge.coerceIn(0f, 1f)),
            radius = 3.5.dp.toPx(),
            center = Offset(x0 + len * f, y),
        )
    }
}

private fun DrawScope.drawPlug(c: Offset, s: Float, color: Color) {
    val stroke = Stroke(s * 0.07f, cap = StrokeCap.Round)
    val bodyW = s * 0.5f
    val bodyH = s * 0.36f
    val top = c.y - s * 0.12f
    // prongs
    for (dx in floatArrayOf(-bodyW * 0.25f, bodyW * 0.25f)) {
        drawLine(color, Offset(c.x + dx, top - s * 0.22f), Offset(c.x + dx, top), strokeWidth = s * 0.07f, cap = StrokeCap.Round)
    }
    drawRoundRect(
        color, topLeft = Offset(c.x - bodyW / 2, top), size = Size(bodyW, bodyH),
        cornerRadius = CornerRadius(s * 0.1f), style = stroke,
    )
    val cable = Path().apply {
        moveTo(c.x, top + bodyH)
        cubicTo(c.x, top + bodyH + s * 0.2f, c.x - s * 0.2f, top + bodyH + s * 0.12f, c.x - s * 0.22f, top + bodyH + s * 0.3f)
    }
    drawPath(cable, color, style = stroke)
}

private fun DrawScope.drawPhone(c: Offset, s: Float, color: Color) {
    val w = s * 0.52f
    val h = s * 0.92f
    drawRoundRect(
        color, topLeft = Offset(c.x - w / 2, c.y - h / 2), size = Size(w, h),
        cornerRadius = CornerRadius(s * 0.12f), style = Stroke(s * 0.07f),
    )
    drawLine(
        color, Offset(c.x - w * 0.15f, c.y + h * 0.36f), Offset(c.x + w * 0.15f, c.y + h * 0.36f),
        strokeWidth = s * 0.05f, cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawBattery(c: Offset, s: Float, level: Int, fill: Color) {
    val w = s * 0.5f
    val h = s * 0.86f
    val left = c.x - w / 2
    val top = c.y - h / 2 + s * 0.05f
    val stroke = s * 0.07f
    drawRoundRect(
        Glass.Text, topLeft = Offset(c.x - w * 0.2f, top - s * 0.1f), size = Size(w * 0.4f, s * 0.1f),
        cornerRadius = CornerRadius(s * 0.03f),
    )
    drawRoundRect(
        Glass.Text, topLeft = Offset(left, top), size = Size(w, h),
        cornerRadius = CornerRadius(s * 0.1f), style = Stroke(stroke),
    )
    val pad = stroke * 1.6f
    val innerH = h - pad * 2
    val filled = innerH * (level.coerceIn(0, 100) / 100f)
    drawRoundRect(
        fill, topLeft = Offset(left + pad, top + pad + innerH - filled), size = Size(w - pad * 2, filled),
        cornerRadius = CornerRadius(s * 0.04f),
    )
}

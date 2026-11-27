package dev.glassbypass.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.draw.shadow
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
        tints = listOf(HazeTint(Color.White.copy(alpha = 0.07f))),
        blurRadius = 30.dp,
        noiseFactor = 0.05f,
        // Android 10/11 can't blur: use a darker translucent pane instead.
        fallbackTint = HazeTint(Color(0xD9161922)),
    )

    /** Light catching the top-left edge, fading out towards the bottom-right. */
    val Rim = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.42f),
        0.35f to Color.White.copy(alpha = 0.08f),
        0.7f to Color.White.copy(alpha = 0.04f),
        1f to Color.White.copy(alpha = 0.16f),
    )

    val Sheen = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.10f),
        0.45f to Color.Transparent,
    )
}

/** Frosted-glass panel: blurred backdrop, soft tint, bright rim and top sheen. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(30.dp),
    contentPadding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val haze = LocalHaze.current
    Column(
        modifier
            .shadow(24.dp, shape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f))
            .clip(shape)
            .then(if (haze != null) Modifier.hazeEffect(state = haze, style = Glass.Style) else Modifier.background(Color(0xD9161922)))
            .background(Glass.Sheen)
            .border(1.dp, Glass.Rim, shape)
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
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.35f), CircleShape)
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

/** Smoothed line chart with a soft gradient fill underneath. */
@Composable
fun Sparkline(values: List<Float>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val min = values.min()
        val max = values.max()
        val range = (max - min).takeIf { it > 1e-3f } ?: 1f
        val stepX = size.width / (MainViewModel.HISTORY - 1)
        val startX = size.width - stepX * (values.size - 1)
        fun pt(i: Int) = Offset(
            startX + i * stepX,
            size.height - ((values[i] - min) / range) * size.height * 0.86f - size.height * 0.07f,
        )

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
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.32f), Color.Transparent)))
        drawPath(line, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color, 3.dp.toPx(), prev)
        drawCircle(color.copy(alpha = 0.25f), 7.dp.toPx(), prev)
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

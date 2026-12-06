package fuel.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fuel.core.FuelLevel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * A car-style fuel dial: E on the left, F on the right, a needle at [fraction] (0..1).
 * [fraction] null means the tank is unknown: the needle rests dimmed in the middle and the dial shows "؟".
 * [label] (the fuel grade) sits on the dial face.
 */
@Composable
fun FuelGauge(fraction: Float?, level: FuelLevel, label: String, modifier: Modifier = Modifier) {
    val known = fraction != null
    val target = (fraction ?: 0.5f).coerceIn(0f, 1f)
    // Starts at E and sweeps to the level when the screen opens, then glides as the tank drains.
    val anim = remember { Animatable(0f) }
    LaunchedEffect(target) { anim.animateTo(target, tween(durationMillis = 1100, easing = FastOutSlowInEasing)) }
    val p = anim.value

    val accent = when {
        !known -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        level == FuelLevel.CRITICAL -> MaterialTheme.colorScheme.error
        level == FuelLevel.LOW -> Warning
        else -> MaterialTheme.colorScheme.primary
    }
    val track = MaterialTheme.colorScheme.surfaceVariant
    val danger = MaterialTheme.colorScheme.error
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val letterStyle = TextStyle(color = muted, fontSize = 15.sp, fontWeight = FontWeight.Medium)

    Box(modifier.fillMaxWidth().aspectRatio(2f)) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 14.dp.toPx()
            val r = min(size.width / 2f, size.height * 0.92f) - stroke
            val c = Offset(size.width / 2f, size.height * 0.92f)
            val arcTopLeft = Offset(c.x - r, c.y - r)
            val arcSize = Size(r * 2, r * 2)

            // Track, reserve zone (first quarter from E), then the filled part up to the needle.
            drawArc(track, 180f, 180f, false, arcTopLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(danger.copy(alpha = 0.28f), 180f, 45f, false, arcTopLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            if (known && p > 0.005f) {
                drawArc(accent, 180f, 180f * p, false, arcTopLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }

            // Ticks: long at E, ¼, ½, ¾, F; short in between.
            for (i in 0..8) {
                val a = PI + PI * i / 8
                val outer = r - stroke * 0.9f
                val inner = outer - (if (i % 2 == 0) 12.dp.toPx() else 6.dp.toPx())
                drawLine(
                    muted.copy(alpha = if (i % 2 == 0) 0.8f else 0.4f),
                    Offset(c.x + inner * cos(a).toFloat(), c.y + inner * sin(a).toFloat()),
                    Offset(c.x + outer * cos(a).toFloat(), c.y + outer * sin(a).toFloat()),
                    strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
                )
            }

            // E and F under the ends of the arc (drawn, so they stay put in right-to-left layout).
            val e = measurer.measure("E", letterStyle)
            val f = measurer.measure("F", letterStyle)
            val ly = c.y - e.size.height / 2f
            drawText(e, topLeft = Offset(c.x - r + stroke + 14.dp.toPx(), ly))
            drawText(f, topLeft = Offset(c.x + r - stroke - 14.dp.toPx() - f.size.width, ly))

            // Needle and hub.
            val a = PI + PI * p
            val len = r - stroke * 1.6f
            drawLine(
                if (known) ink else ink.copy(alpha = 0.25f),
                c, Offset(c.x + len * cos(a).toFloat(), c.y + len * sin(a).toFloat()),
                strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round,
            )
            drawCircle(accent.takeIf { known } ?: muted, radius = 9.dp.toPx(), center = c)
            drawCircle(Color.Black.copy(alpha = 0.35f), radius = 3.5.dp.toPx(), center = c)
        }

        // Dial face: fuel grade, and "؟" while the tank is unknown.
        Column(
            Modifier.align(Alignment.Center).padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(label, color = muted, style = MaterialTheme.typography.titleSmall, letterSpacing = 1.sp)
            if (!known) Text("؟", color = muted, style = MaterialTheme.typography.headlineMedium)
        }
    }
}

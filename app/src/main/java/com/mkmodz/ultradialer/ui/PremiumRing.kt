package com.mkmodz.ultradialer.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

private const val DEG = 0.017453292f
private val RingRose = Color(0xFFFF5FA2)
private val RingViolet = Color(0xFFB07CFF)

/**
 * Picture for the lists on the dialer page, with a premium animated border: a gold-to-rose light comet with a glowing
 * glint at its head circles the picture, a thinner cyan-to-violet arc turns the other way inside it, and a soft glow
 * breathes underneath. The ring is drawn outside the picture's own bounds, so the rows keep their size, and
 * everything is drawn in the draw phase (nothing recomposes while it animates).
 */
@Composable
fun RingAvatar(name: String, photo: String?, size: Dp = 40.dp) {
    val inf = rememberInfiniteTransition(label = "pring")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "ps")
    val spin2 by inf.animateFloat(360f, 0f, infiniteRepeatable(tween(7600, easing = LinearEasing)), label = "ps2")
    val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2400), RepeatMode.Reverse), label = "pp")
    Box(
        Modifier
            .size(size)
            .drawBehind {
                val c = center
                val r = this.size.minDimension / 2f + 3.5.dp.toPx()
                val r2 = r - 1.6.dp.toPx()

                // breathing glow and a hairline track
                drawCircle(Gold.copy(alpha = 0.10f + 0.12f * pulse), r + 0.5.dp.toPx(), c, style = Stroke(5.dp.toPx()))
                drawCircle(Color.White.copy(alpha = 0.14f), r, c, style = Stroke(0.8.dp.toPx()))

                // main comet
                rotate(spin, c) {
                    val b = Brush.sweepGradient(
                        0f to Color.Transparent, 0.45f to Color.Transparent,
                        0.7f to Gold.copy(alpha = 0.55f), 0.92f to RingRose, 1f to Color.White, center = c
                    )
                    drawCircle(b, r, c, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
                }
                // thin counter arc
                rotate(spin2, c) {
                    val b2 = Brush.sweepGradient(
                        0f to Color.Transparent, 0.6f to Color.Transparent,
                        0.85f to Cyan.copy(alpha = 0.6f), 1f to RingViolet, center = c
                    )
                    drawCircle(b2, r2, c, style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round))
                }

                // glints at the heads of both arcs
                val a1 = spin * DEG
                drawSpark(Offset(c.x + r * cos(a1), c.y + r * sin(a1)), 3.8.dp.toPx(), Color.White, 0.95f)
                val a2 = spin2 * DEG
                drawSpark(Offset(c.x + r2 * cos(a2), c.y + r2 * sin(a2)), 2.4.dp.toPx(), RingViolet, 0.8f)
            },
        contentAlignment = Alignment.Center
    ) { Avatar(name, photo, size) }
}

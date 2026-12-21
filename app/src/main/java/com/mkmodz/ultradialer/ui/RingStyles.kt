package com.mkmodz.ultradialer.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Heart ring styles for the caller picture. All are drawn with vector maths (no bitmaps), so they are razor sharp on
 * any screen, and every style uses the SAME fixed layout: a 196dp box with the photo as a 132dp circle in the middle.
 * The photo size never changes with the style or with the picture the user picked.
 */
object RingStyles {
    val names = listOf("Comet", "Crown", "Orbit", "Neon", "Bloom", "Rainbow", "Sparkle", "Ice")
    val count = names.size
}

private const val DEG = 0.017453292f
private val Rose = Color(0xFFFF4F8F)
private val Gold2 = Color(0xFFFFD27A)
private val Aqua = Color(0xFF22D3EE)
private val Violet = Color(0xFFB07CFF)

private fun DrawScope.halo(c: Offset, a: Color, b: Color, p: Float) {
    val big = size.minDimension / 2f
    drawCircle(
        Brush.radialGradient(
            listOf(a.copy(alpha = 0.28f + 0.32f * p), b.copy(alpha = 0.08f), Color.Transparent),
            center = c, radius = big
        ), radius = big, center = c
    )
}

private fun DrawScope.ripples(c: Offset, color: Color, ripple: Float, from: Float, ringing: Boolean) {
    if (!ringing) return
    for (k in 0..1) {
        val q = (ripple + k * 0.5f) % 1f
        drawCircle(color.copy(alpha = (1f - q) * 0.45f), from + q * 20.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
    }
}

private fun DrawScope.comet(c: Offset, r: Float, spin: Float, tail: Color, mid: Color, head: Color) {
    rotate(spin, c) {
        val glow = Brush.sweepGradient(
            0f to Color.Transparent, 0.4f to Color.Transparent,
            0.72f to tail.copy(alpha = 0.15f), 0.9f to mid.copy(alpha = 0.35f), 1f to head.copy(alpha = 0.45f), center = c
        )
        val sharp = Brush.sweepGradient(
            0f to Color.Transparent, 0.4f to Color.Transparent,
            0.72f to tail.copy(alpha = 0.7f), 0.9f to mid, 1f to head, center = c
        )
        drawCircle(glow, r, c, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(sharp, r, c, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Draws ring [style] (0 until RingStyles.count) behind the photo. */
internal fun DrawScope.drawRingStyle(style: Int, spin: Float, spinBack: Float, beat: Float, ripple: Float, ringing: Boolean) {
    val c = center
    val photoR = 66.dp.toPx()
    val p = heartPulse(beat)
    when (style) {
        1 -> { // Crown: a ring of twelve tumbling 3D hearts, big and small in turn
            val ringR = photoR + 11.dp.toPx()
            halo(c, Rose, Aqua, p)
            ripples(c, Rose, ripple, ringR, ringing)
            drawCircle(Color.White.copy(alpha = 0.12f), ringR, c, style = Stroke(1.dp.toPx()))
            val n = 12
            for (k in 0 until n) {
                val a = (spin * 0.5f + k * 360f / n) * DEG
                val big = k % 2 == 0
                val r = (if (big) 6.5f else 4.2f).dp.toPx() * (1f + 0.25f * p)
                heart3d(c.x + ringR * cos(a), c.y + ringR * sin(a), r, spin * DEG * 3f + k * 0.9f, 0f, if (big) 1f else 0.8f, 325f + k * 9f)
            }
        }
        2 -> { // Orbit: two rings of hearts turning in opposite directions, rose inside and gold outside
            val r1 = photoR + 8.dp.toPx()
            val r2 = photoR + 21.dp.toPx()
            halo(c, Gold2, Rose, p)
            ripples(c, Gold2, ripple, r2, ringing)
            drawCircle(Gold2.copy(alpha = 0.35f), r1, c, style = Stroke(0.9.dp.toPx()))
            drawCircle(Color.White.copy(alpha = 0.14f), r2, c, style = Stroke(0.9.dp.toPx()))
            for (k in 0 until 8) {
                val a = (spin + k * 45f) * DEG
                heart3d(c.x + r1 * cos(a), c.y + r1 * sin(a), 4.6.dp.toPx() * (1f + 0.2f * p), a * 2f, 0f, 1f, 345f)
            }
            for (k in 0 until 6) {
                val a = (spinBack + k * 60f) * DEG
                heart3d(c.x + r2 * cos(a), c.y + r2 * sin(a), 5.6.dp.toPx(), -a * 2f + k, 0f, 0.95f, 42f)
            }
        }
        3 -> { // Neon: double glowing ring that throbs with the heartbeat, hearts at the four corners
            val r1 = photoR + 8.dp.toPx()
            val r2 = photoR + 17.dp.toPx()
            halo(c, Violet, Rose, p)
            ripples(c, Violet, ripple, r2, ringing)
            drawCircle(Rose.copy(alpha = 0.16f + 0.22f * p), r1, c, style = Stroke(8.dp.toPx()))
            drawCircle(Rose, r1, c, style = Stroke(1.8.dp.toPx()))
            rotate(spinBack, c) {
                drawCircle(
                    Violet, r2, c,
                    style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18.dp.toPx(), 9.dp.toPx())))
                )
            }
            for (k in 0..3) {
                val a = (spin * 0.6f + k * 90f) * DEG
                drawCircle(Rose.copy(alpha = 0.28f), 9.dp.toPx(), Offset(c.x + r1 * cos(a), c.y + r1 * sin(a)))
                heart3d(c.x + r1 * cos(a), c.y + r1 * sin(a), 6.dp.toPx() * (1f + 0.3f * p), 0f, 0f, 1f, 335f)
            }
        }
        4 -> { // Bloom: ten heart petals with their tips to the photo, breathing like a flower
            val ringR = photoR + 11.dp.toPx() + 2.dp.toPx() * p
            halo(c, Rose, Gold2, p)
            ripples(c, Rose, ripple, ringR, ringing)
            rotate(spinBack, c) {
                drawCircle(
                    Color.White.copy(alpha = 0.4f), photoR + 4.dp.toPx(), c,
                    style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 6.dp.toPx())))
                )
            }
            val n = 10
            for (k in 0 until n) {
                val deg = spin * 0.35f + k * 360f / n
                val a = deg * DEG
                heart3d(
                    c.x + ringR * cos(a), c.y + ringR * sin(a), 8.dp.toPx() * (1f + 0.15f * p),
                    0f, deg + 90f, 0.96f, 335f + 20f * (k % 2)
                )
            }
        }
        5 -> { // Rainbow: a slowly turning colour-wheel ring with three hearts riding on it
            val ringR = photoR + 10.dp.toPx()
            halo(c, Aqua, Rose, p)
            ripples(c, Aqua, ripple, ringR, ringing)
            rotate(spin, c) {
                val stops = Array(7) { i -> (i / 6f) to hsv(i * 60f, 0.75f, 1f) }
                val glow = Brush.sweepGradient(*Array(7) { i -> (i / 6f) to hsv(i * 60f, 0.75f, 1f).copy(alpha = 0.28f) }, center = c)
                drawCircle(glow, ringR, c, style = Stroke(10.dp.toPx()))
                drawCircle(Brush.sweepGradient(*stops, center = c), ringR, c, style = Stroke(2.8.dp.toPx()))
            }
            for (k in 0..2) {
                val a = (spinBack + k * 120f) * DEG
                heart3d(c.x + ringR * cos(a), c.y + ringR * sin(a), 5.6.dp.toPx() * (1f + 0.2f * p), a * 2f, 0f, 1f, spin + k * 120f)
            }
        }
        6 -> { // Sparkle: a ring of tiny twinkling hearts and glints
            val ringR = photoR + 10.dp.toPx()
            halo(c, Rose, Violet, p)
            ripples(c, Rose, ripple, ringR, ringing)
            drawCircle(Color.White.copy(alpha = 0.10f), ringR, c, style = Stroke(1.dp.toPx()))
            val n = 16
            for (k in 0 until n) {
                val a = (spin * 0.3f + k * 360f / n) * DEG
                val tw = 0.55f + 0.45f * sin((spin + k * 40f) * DEG * 2f)
                val r = (if (k % 2 == 0) 5f else 3f).dp.toPx() * tw
                heart3d(c.x + ringR * cos(a), c.y + ringR * sin(a), max(r, 1f), 0f, 0f, 0.6f + 0.4f * tw, 320f + k * 6f)
            }
            val outer = ringR + 14.dp.toPx()
            for (k in 0 until 6) {
                val a = (spinBack + k * 60f) * DEG
                val tw = max(0f, sin((spin * 2f + k * 60f) * DEG))
                drawSpark(Offset(c.x + outer * cos(a), c.y + outer * sin(a)), (2.5f + 2f * (k % 3)).dp.toPx() * (0.5f + 0.5f * tw), Color.White, tw)
            }
        }
        7 -> { // Ice: cool cyan comet with frosty hearts
            val ringR = photoR + 10.dp.toPx()
            halo(c, Aqua, Violet, p)
            ripples(c, Aqua, ripple, ringR, ringing)
            drawCircle(Color.White.copy(alpha = 0.12f), ringR, c, style = Stroke(1.dp.toPx()))
            comet(c, ringR, spin, Aqua, Color(0xFF7DE3FF), Color.White)
            for (k in 0 until 8) {
                val a = (spinBack + k * 45f) * DEG
                val rr = ringR + 12.dp.toPx()
                heart3d(c.x + rr * cos(a), c.y + rr * sin(a), 3.6.dp.toPx(), spin * DEG * 2f + k, 0f, 0.5f + 0.4f * p, 195f + 6f * k)
            }
        }
        else -> drawHeartRing(spin, spinBack, beat, ripple, ringing)
    }
}

/** The caller picture with the chosen ring style. Photo is always the same 132dp circle in a 196dp box. */
@Composable
fun StyledAvatarRing(style: Int, ringing: Boolean, content: @Composable () -> Unit) {
    val inf = rememberInfiniteTransition(label = "ringfx")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "spin")
    val spinBack by inf.animateFloat(360f, 0f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "spinb")
    val beat by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "beat")
    val ripple by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "ripple")

    Box(
        Modifier
            .size(196.dp)
            .drawBehind { drawRingStyle(style, spin, spinBack, beat, ripple, ringing) },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(136.dp)
                .graphicsLayer {
                    val sc = 1f + 0.025f * heartPulse(beat)
                    scaleX = sc
                    scaleY = sc
                }
                .background(Color(0xFF0B0C10), CircleShape),
            contentAlignment = Alignment.Center
        ) { content() }
    }
}

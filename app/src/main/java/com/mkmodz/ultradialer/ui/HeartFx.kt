package com.mkmodz.ultradialer.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/* Heart effects for the call screen: a modern light-ring around the caller picture (with small orbiting 3D hearts and
 * a heartbeat pulse) and a few slowly falling, spinning 3D hearts in the background. Everything is drawn in the
 * draw phase from one infinite transition, so nothing recomposes while it animates. */

private val Rose = Color(0xFFFF4F8F)
private val Sun = Color(0xFFFFE08A)
private val Aqua = Color(0xFF22D3EE)

internal fun hsv(h: Float, sat: Float, v: Float): Color =
    Color(android.graphics.Color.HSVToColor(floatArrayOf(((h % 360f) + 360f) % 360f, sat, v)))

private const val TAU = 6.2831855f
private const val DEG = 0.017453292f

/** Heart outline in unit coordinates (x and y both within -1..1, tip pointing down). */
internal val HeartPath: Path = Path().apply {
    val n = 72
    for (i in 0..n) {
        val t = 2.0 * PI * i / n
        val x = 16.0 * sin(t).pow(3)
        val y = 13.0 * cos(t) - 5.0 * cos(2 * t) - 2.0 * cos(3 * t) - cos(4 * t)
        val px = (x / 17.0).toFloat()
        val py = (-(y + 2.5) / 17.0).toFloat()
        if (i == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
}

/** Two quick beats, then a rest: 0..1 in, 0..1 out. */
internal fun heartPulse(p: Float): Float {
    val a = exp(-((p - 0.12f) / 0.07f).pow(2))
    val b = 0.65f * exp(-((p - 0.34f) / 0.08f).pow(2))
    return max(a, b)
}

/** A glossy heart with some thickness. spinRad turns it around its vertical axis, so it looks like a solid object. */
internal fun DrawScope.heart3d(cx: Float, cy: Float, r: Float, spinRad: Float, tiltDeg: Float, alpha: Float, hue: Float = 340f) {
    // light comes from the upper left: pale highlight -> body colour -> deep shade at the far edge (all from one hue)
    val fill = Brush.radialGradient(
        0f to hsv(hue, 0.22f, 1f), 0.4f to hsv(hue, 0.72f, 1f), 1f to hsv(hue, 0.95f, 0.62f),
        center = Offset(-0.35f, -0.4f), radius = 1.6f
    )
    val side = hsv(hue, 0.95f, 0.45f)
    val rim = hsv(hue, 0.15f, 1f)
    val c = cos(spinRad)
    val s = sin(spinRad)
    val sx = if (abs(c) < 0.06f) (if (c < 0f) -0.06f else 0.06f) else c
    val depth = r * 0.24f

    // soft coloured glow around the heart
    drawCircle(hsv(hue, 0.65f, 1f).copy(alpha = 0.20f * alpha), r * 1.55f, Offset(cx, cy))

    // thickness: a few darker copies pushed sideways, drawn first
    if (abs(s * depth) > 0.5f) {
        for (i in 4 downTo 1) {
            val off = s * depth * i / 4f
            withTransform({
                translate(cx + off, cy)
                rotate(tiltDeg, Offset.Zero)
                scale(sx * r, r, Offset.Zero)
            }) { drawPath(HeartPath, side, alpha) }
        }
    }

    withTransform({
        translate(cx, cy)
        rotate(tiltDeg, Offset.Zero)
        scale(sx * r, r, Offset.Zero)
    }) {
        drawPath(HeartPath, fill, alpha)
        drawPath(HeartPath, rim.copy(alpha = 0.55f), alpha, Stroke(0.045f))
        // glossy highlight on the upper left lobe
        rotate(-35f, Offset(-0.45f, -0.5f)) {
            drawOval(Color.White.copy(alpha = 0.6f), Offset(-0.62f, -0.58f), Size(0.34f, 0.16f), alpha)
        }
        drawCircle(Color.White.copy(alpha = 0.5f), 0.04f, Offset(-0.18f, -0.62f), alpha)
        // warm bounce light on the lower right edge and a fine inner bevel line
        drawOval(hsv(hue + 25f, 0.35f, 1f).copy(alpha = 0.30f), Offset(0.12f, 0.28f), Size(0.42f, 0.2f), alpha)
        drawPath(HeartPath, Color.White.copy(alpha = 0.18f), alpha, Stroke(0.02f))
    }
}

private class HeartSpec(
    val x: Float, val z: Float, val k: Int, val phase: Float,
    val sway: Float, val swayP: Float, val spin: Int, val spinP: Float, val hueP: Float
)

/** A few 3D hearts drifting down the screen like slow rain: far ones are small and faint, near ones bigger and brighter. */
@Composable
fun FloatingHearts(modifier: Modifier = Modifier, count: Int = 12) {
    val specs = remember(count) {
        val rnd = java.util.Random(2024)
        List(count) { i ->
            val z = rnd.nextFloat()
            HeartSpec(
                x = 0.06f + 0.88f * ((i + rnd.nextFloat() * 0.6f) / count),
                z = z,
                k = 4 + (z * 2.99f).toInt(),          // whole number of falls per loop, so the loop has no jump
                phase = rnd.nextFloat(),
                sway = 0.015f + 0.025f * rnd.nextFloat(),
                swayP = rnd.nextFloat(),
                spin = 6 + rnd.nextInt(5),
                spinP = rnd.nextFloat(),
                hueP = rnd.nextFloat() * 360f
            )
        }
    }
    val inf = rememberInfiniteTransition(label = "hearts")
    val t by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(36000, easing = LinearEasing)), label = "ht")
    Canvas(modifier) {
        val tt = t
        val w = size.width
        val h = size.height
        for (s in specs) {
            val prog = (tt * s.k + s.phase) % 1f
            val r = (9f + 14f * s.z).dp.toPx()
            val y = -r * 1.5f + prog * (h + r * 3f)
            val x = (s.x + sin(TAU * (tt * s.k + s.swayP)) * s.sway) * w
            val edge = min(1f, min(prog, 1f - prog) / 0.1f)
            val a = (0.30f + 0.55f * s.z) * edge
            // the colour slowly drifts around the colour wheel (two full turns per loop, so it never jumps); every heart is at its own point of it
            heart3d(x, y, r, TAU * (tt * s.spin + s.spinP), sin(TAU * (tt * s.k + s.swayP)) * 14f, a, tt * 720f + s.hueP)
        }
    }
}

/** The ring around the caller picture (drawn behind the photo; the photo itself is 132dp in a 196dp box). */
internal fun DrawScope.drawHeartRing(spin: Float, spinBack: Float, beat: Float, ripple: Float, ringing: Boolean) {
    val c = center
    val photoR = 66.dp.toPx()
    val ringR = photoR + 10.dp.toPx()
    val innerR = photoR + 4.dp.toPx()
    val p = heartPulse(beat)

    // heartbeat halo
    drawCircle(
        Brush.radialGradient(
            listOf(Rose.copy(alpha = 0.30f + 0.35f * p), Aqua.copy(alpha = 0.08f), Color.Transparent),
            center = c, radius = size.minDimension / 2f
        ),
        radius = size.minDimension / 2f, center = c
    )

    // ripples while the call is being set up
    if (ringing) {
        for (k in 0..1) {
            val q = (ripple + k * 0.5f) % 1f
            drawCircle(
                Rose.copy(alpha = (1f - q) * 0.45f),
                radius = ringR + q * 20.dp.toPx(), center = c, style = Stroke(1.5.dp.toPx())
            )
        }
    }

    // glass track
    drawCircle(Color.White.copy(alpha = 0.10f), radius = ringR, center = c, style = Stroke(1.dp.toPx()))

    // thin dotted ring turning the other way
    rotate(spinBack, c) {
        drawCircle(
            Color.White.copy(alpha = 0.35f), radius = innerR, center = c,
            style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 7.dp.toPx())))
        )
    }

    // light comet: soft glow layer + sharp layer
    rotate(spin, c) {
        val glow = Brush.sweepGradient(
            0f to Color.Transparent, 0.4f to Color.Transparent,
            0.72f to Aqua.copy(alpha = 0.15f), 0.9f to Rose.copy(alpha = 0.35f), 1f to Sun.copy(alpha = 0.45f), center = c
        )
        val sharp = Brush.sweepGradient(
            0f to Color.Transparent, 0.4f to Color.Transparent,
            0.72f to Aqua.copy(alpha = 0.7f), 0.9f to Rose, 1f to Sun, center = c
        )
        drawCircle(glow, radius = ringR, center = c, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(sharp, radius = ringR, center = c, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }

    // a heart leads the comet
    val a = spin * DEG
    val hx = c.x + ringR * cos(a)
    val hy = c.y + ringR * sin(a)
    drawCircle(Sun.copy(alpha = 0.30f), 10.dp.toPx(), Offset(hx, hy))
    heart3d(hx, hy, 6.5.dp.toPx(), 0f, 0f, 1f)

    // three small 3D hearts orbit outside the ring, tumbling as they go
    val orbit = ringR + 12.dp.toPx()
    for (k in 0..2) {
        val ang = (spinBack + k * 120f) * DEG
        heart3d(
            c.x + orbit * cos(ang), c.y + orbit * sin(ang), 4.5.dp.toPx(),
            spin * DEG * 2f + k * 2.1f, 0f, 0.55f + 0.45f * p
        )
    }
}

private val SparkPath: Path = Path().apply {
    moveTo(0f, -1f)
    quadraticBezierTo(0.10f, -0.10f, 1f, 0f)
    quadraticBezierTo(0.10f, 0.10f, 0f, 1f)
    quadraticBezierTo(-0.10f, 0.10f, -1f, 0f)
    quadraticBezierTo(-0.10f, -0.10f, 0f, -1f)
    close()
}

/** A small four-point glint with a soft glow, used on the rings and frames. */
internal fun DrawScope.drawSpark(c: Offset, r: Float, color: Color, alpha: Float) {
    if (alpha <= 0.01f) return
    drawCircle(color.copy(alpha = 0.22f * alpha), r * 1.1f, c)
    withTransform({ translate(c.x, c.y); scale(r, r, Offset.Zero) }) { drawPath(SparkPath, color, alpha) }
    withTransform({ translate(c.x, c.y); rotate(45f, Offset.Zero); scale(r * 0.55f, r * 0.55f, Offset.Zero) }) { drawPath(SparkPath, Color.White, alpha * 0.8f) }
}

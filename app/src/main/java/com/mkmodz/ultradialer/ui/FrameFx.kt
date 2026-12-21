package com.mkmodz.ultradialer.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mkmodz.ultradialer.R
import com.mkmodz.ultradialer.data.CustomFrame
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The picture frames for the caller picture on the call screen. Every file is the same 768px square, cut out with a
 *  transparent middle and a transparent outside, and centred on the hole, so the caller's photo shows through 100%.
 *  `hole` is the photo's diameter as a fraction of the frame square (each frame has a different size of opening). */
object CallFrames {
    val res = intArrayOf(
        R.drawable.frame_01, R.drawable.frame_02, R.drawable.frame_03, R.drawable.frame_04,
        R.drawable.frame_05, R.drawable.frame_06, R.drawable.frame_07, R.drawable.frame_08,
        R.drawable.frame_09, R.drawable.frame_10, R.drawable.frame_11, R.drawable.frame_12
    )
    val hole = floatArrayOf(
        0.5415f, 0.5439f, 0.5315f, 0.4885f, 0.6085f, 0.5652f,
        0.5349f, 0.5914f, 0.5550f, 0.5731f, 0.5697f, 0.7115f
    )
    /** Frame number used for the user's own frame (see CustomFrame). */
    const val CUSTOM = 99

    /** True when [frame] is a frame that can be drawn (the built-in heart ring is frame 0, and is not one of these). */
    fun active(frame: Int): Boolean = frame in 1..res.size || (frame == CUSTOM && CustomFrame.path() != null)

    /** Glow colour behind each frame. */
    val accent = arrayOf(
        Color(0xFFFF3B3B), Color(0xFFB46CFF), Color(0xFFD7A6FF), Color(0xFFFF7A90),
        Color(0xFFFF3347), Color(0xFFE02030), Color(0xFFFF8A1E), Color(0xFFFFB3D9),
        Color(0xFFFFC94D), Color(0xFFB02A5A), Color(0xFFFF5A7A), Color(0xFFFF2D3D)
    )
}

private const val TAU = 6.2831855f
private const val DEG = 0.017453292f

/**
 * Caller picture with one of the picture frames around it (frame = 1..12). The photo sits a little under the inner edge of
 * the frame, so no gap is left. The frame breathes, a soft shine sweeps across it (only over the frame's own pixels),
 * glints twinkle on it, and a coloured glow pulses behind it. All animation runs in the draw phase.
 * `avatar` receives the size the photo must be drawn at.
 */
@Composable
fun FramedAvatar(frame: Int, canvas: Dp, ringing: Boolean, avatar: @Composable (Dp) -> Unit) {
    val i = (frame - 1).coerceIn(0, CallFrames.res.size - 1)
    val isCustom = frame == CallFrames.CUSTOM
    val cver by CustomFrame.version.collectAsState()
    val customBmp = remember(cver, isCustom) {
        if (isCustom) CustomFrame.path()?.let { android.graphics.BitmapFactory.decodeFile(it)?.asImageBitmap() } else null
    }
    val holeFrac = remember(cver, isCustom, i) { if (isCustom) CustomFrame.hole() else CallFrames.hole[i] }
    val accent = if (isCustom) Gold else CallFrames.accent[i]
    val photo = canvas * holeFrac * 1.04f
    val inf = rememberInfiniteTransition(label = "framefx")
    val breathe by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "fb")
    val sweep by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(4600, easing = LinearEasing)), label = "fs")
    val twinkle by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "ft")
    val ripple by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "fr")

    Box(
        Modifier
            .size(canvas)
            .drawBehind {
                val c = center
                val big = size.minDimension / 2f
                drawCircle(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = 0.22f + 0.20f * breathe), Color.Transparent),
                        center = c, radius = big
                    ),
                    radius = big, center = c
                )
                // ripples fanning out from the photo while the call is being set up
                if (ringing) {
                    val pr = photo.toPx() / 2f * 1.05f
                    for (k in 0..1) {
                        val q = (ripple + k * 0.5f) % 1f
                        drawCircle(
                            accent.copy(alpha = (1f - q) * 0.45f),
                            radius = pr + q * (big - pr) * 0.9f, center = c, style = Stroke(1.5.dp.toPx())
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(photo)) { avatar(photo) }

        val frameMod = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val sc = 1f + 0.02f * breathe
                scaleX = sc
                scaleY = sc
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                // shine: a diagonal light band that only lands on the frame's own pixels
                val w = size.width
                val x = -0.5f * w + sweep * 2f * w
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.5f), Color.Transparent),
                        start = Offset(x, 0f), end = Offset(x + 0.4f * w, 0.4f * w)
                    ),
                    blendMode = BlendMode.SrcAtop
                )
            }
        if (customBmp != null) Image(bitmap = customBmp, contentDescription = null, modifier = frameMod)
        else Image(painter = painterResource(CallFrames.res[i]), contentDescription = null, modifier = frameMod)

        // glints twinkling around the photo's edge and out over the frame
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val pr = photo.toPx() / 2f
            val maxR = size.minDimension / 2f * 0.92f
            for (k in 0 until 8) {
                val ang = (k * 45f + 11f) * DEG
                val rr = min(maxR, pr * (if (k % 2 == 0) 1.12f else 1.5f))
                val a = max(0f, sin(TAU * (twinkle + k * 0.125f)))
                val sp = (2.5f + 3f * (k % 3)).dp.toPx() * (0.5f + 0.5f * a)
                drawSpark(Offset(c.x + rr * cos(ang), c.y + rr * sin(ang)), sp, Color.White, a * a)
            }
        }
    }
}

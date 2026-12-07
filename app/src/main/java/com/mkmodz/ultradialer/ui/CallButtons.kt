package com.mkmodz.ultradialer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val GreenTop = Color(0xFF4ADE80)
private val GreenBottom = Color(0xFF15803D)
private val RedTop = Color(0xFFFF7A7A)
private val RedBottom = Color(0xFFB91C1C)

/** Slides + fades + scales a control in when it first appears. */
@Composable
fun Modifier.popIn(delayMs: Int = 0): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        a.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
    }
    return this.graphicsLayer {
        alpha = a.value
        translationY = (1f - a.value) * 48f
        val s = 0.88f + 0.12f * a.value
        scaleX = s
        scaleY = s
    }
}

/** Light sweep that glides across a button face (draw phase only, no recomposition). */
fun Modifier.shine(progress: androidx.compose.runtime.State<Float>, shape: androidx.compose.ui.graphics.Shape = CircleShape): Modifier =
    this.clip(shape).drawWithContent {
        drawContent()
        val w = size.width
        val x = -w + progress.value * 2f * w
        drawRect(
            Brush.linearGradient(
                listOf(Color.Transparent, Color.White.copy(0.45f), Color.Transparent),
                start = androidx.compose.ui.geometry.Offset(x, 0f),
                end = androidx.compose.ui.geometry.Offset(x + w, size.height)
            )
        )
    }

/** Compact round answer / decline button: flat gradient face, thin rim, soft breathing halo, haptic on tap. */
@Composable
private fun CallOrb(
    size: Dp, top: Color, bottom: Color, ringColor: Color, icon: ImageVector,
    desc: String, wiggle: Boolean, onClick: () -> Unit
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val sc by animateFloatAsState(
        if (pressed) 0.92f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "orb"
    )
    val inf = rememberInfiniteTransition(label = "orbfx")
    val ringP = inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "ring")
    val shake = inf.animateFloat(-10f, 10f, infiniteRepeatable(tween(240, easing = LinearEasing), RepeatMode.Reverse), label = "shake")

    Box(Modifier.size(size * 1.5f), contentAlignment = Alignment.Center) {
        for (k in 0..1) {
            Box(
                Modifier
                    .size(size)
                    .graphicsLayer {
                        val p = (ringP.value + k * 0.5f) % 1f
                        scaleX = 1f + p * 0.42f
                        scaleY = 1f + p * 0.42f
                        alpha = (1f - p) * 0.28f
                    }
                    .background(ringColor, CircleShape)
            )
        }
        Box(
            Modifier
                .size(size)
                .scale(sc)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(top, bottom)), CircleShape)
                .border(1.dp, Color.White.copy(if (pressed) 0.15f else 0.30f), CircleShape)
                .clickable(interactionSource = src, indication = null) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon, desc, tint = Color.White,
                modifier = Modifier
                    .size(size * 0.42f)
                    .graphicsLayer { rotationZ = if (wiggle) shake.value else 0f }
            )
        }
    }
}

/** Green answer button: ringing handset wiggles, pulse rings, light sweep. */
@Composable
fun AnswerButton(size: Dp = 62.dp, onClick: () -> Unit) =
    CallOrb(size, GreenTop, GreenBottom, GreenTop, Icons.Filled.Call, "Answer", wiggle = true, onClick = onClick)

/** Red decline button, same design language as Answer. */
@Composable
fun DeclineButton(size: Dp = 62.dp, onClick: () -> Unit) =
    CallOrb(size, RedTop, RedBottom, RedTop, Icons.Filled.CallEnd, "Decline", wiggle = false, onClick = onClick)

/** Round glass button (mute, keypad, speaker...). Frosted when idle, gold when active. */
@Composable
fun CallActionButton(icon: ImageVector, label: String, active: Boolean, delayMs: Int = 0, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(
        if (pressed) 0.9f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "act"
    )
    Column(Modifier.popIn(delayMs), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(54.dp)
                .scale(sc)
                .clip(CircleShape)
                .background(
                    if (active) Brush.verticalGradient(listOf(GoldTop, Gold))
                    else Brush.verticalGradient(listOf(Color.White.copy(if (pressed) 0.22f else 0.14f), Color.White.copy(if (pressed) 0.14f else 0.07f))),
                    CircleShape
                )
                .border(1.dp, if (active) Color.White.copy(0.6f) else Color.White.copy(0.22f), CircleShape)
                .clickable(interactionSource = src, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, label, tint = if (active) Color.Black else Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label, color = Color.White.copy(if (active) 1f else 0.8f),
            fontSize = 11.sp, fontWeight = FontWeight.Medium
        )
    }
}

/** Premium end-call button: red glass disc inside a slowly circling red light trail with a breathing glow. */
@Composable
fun EndCallButton(onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val sc by animateFloatAsState(
        if (pressed) 0.92f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "end"
    )
    val inf = rememberInfiniteTransition(label = "endfx")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(2800, easing = LinearEasing)), label = "spin")
    val glow by inf.animateFloat(0.18f, 0.5f, infiniteRepeatable(tween(1500), RepeatMode.Reverse), label = "glow")
    val hot = Color(0xFFFF3B30)
    val warm = Color(0xFFFF9A8B)
    Box(
        Modifier
            .popIn(200)
            .size(92.dp)
            .drawBehind {
                val c = center
                val r = size.minDimension / 2f
                drawCircle(
                    Brush.radialGradient(listOf(hot.copy(alpha = glow), Color.Transparent), center = c, radius = r),
                    radius = r, center = c
                )
                rotate(spin, c) {
                    val trail = Brush.sweepGradient(
                        0f to Color.Transparent, 0.5f to Color.Transparent,
                        0.85f to hot.copy(alpha = 0.8f), 1f to warm, center = c
                    )
                    drawCircle(trail, radius = r - 6.dp.toPx(), center = c, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                    drawCircle(Color.White, radius = 2.2.dp.toPx(), center = Offset(c.x + r - 6.dp.toPx(), c.y))
                }
                drawCircle(Color.White.copy(alpha = 0.08f), radius = r - 6.dp.toPx(), center = c, style = Stroke(1.dp.toPx()))
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(60.dp)
                .scale(sc)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Color(0xFFFF6A5E), Color(0xFFD32017))), CircleShape)
                .border(1.dp, Color.White.copy(if (pressed) 0.15f else 0.35f), CircleShape)
                .clickable(interactionSource = src, indication = null) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.CallEnd, "End call", tint = Color.White, modifier = Modifier.size(26.dp))
        }
    }
}

/**
 * Incoming-call control: one glass capsule. Slide the centre handle right to answer or left to decline;
 * the capsule glows green or red as you drag, light chevrons flow outward as a hint, and a halo breathes
 * around the handle. The two end icons can also simply be tapped.
 */
@Composable
fun SwipeCallControl(onAnswer: () -> Unit, onDecline: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val x = remember { Animatable(0f) }
    var travel by remember { mutableFloatStateOf(1f) }
    val answer by rememberUpdatedState(onAnswer)
    val decline by rememberUpdatedState(onDecline)
    val frac by remember { derivedStateOf { (x.value / travel).coerceIn(-1f, 1f) } }
    val leaning by remember { derivedStateOf { kotlin.math.abs(frac) > 0.15f } }

    val inf = rememberInfiniteTransition(label = "swipefx")
    val wave by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "wave")
    val halo by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1900, easing = LinearEasing)), label = "halo")
    val handleSize = 64.dp

    fun settle() {
        scope.launch {
            val f = x.value / travel
            when {
                f >= 0.78f -> {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    x.animateTo(travel, tween(110)); answer()
                }
                f <= -0.78f -> {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    x.animateTo(-travel, tween(110)); decline()
                }
                else -> x.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 320f))
            }
        }
    }

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(78.dp)
                .clip(RoundedCornerShape(39.dp))
                .drawBehind {
                    drawRect(
                        Brush.horizontalGradient(
                            listOf(
                                CallRed.copy(alpha = 0.16f + 0.30f * (-frac).coerceAtLeast(0f)),
                                Color.White.copy(alpha = 0.07f),
                                CallGreen.copy(alpha = 0.16f + 0.30f * frac.coerceAtLeast(0f))
                            )
                        )
                    )
                }
                .border(1.dp, Color.White.copy(0.20f), RoundedCornerShape(39.dp))
                .onSizeChanged { travel = ((it.width - with(density) { handleSize.toPx() }) / 2f - with(density) { 5.dp.toPx() }).coerceAtLeast(1f) },
            contentAlignment = Alignment.Center
        ) {
            // tappable end caps
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = 9.dp).size(46.dp).clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(Color(0xFFFF6A5E), Color(0xFFD32017))), CircleShape)
                    .clickable { haptic.performHapticFeedback(HapticFeedbackType.LongPress); decline() },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.CallEnd, "Decline", tint = Color.White, modifier = Modifier.size(22.dp)) }
            Box(
                Modifier.align(Alignment.CenterEnd).padding(end = 9.dp).size(46.dp).clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF4ADE80), Color(0xFF16A34A))), CircleShape)
                    .clickable { haptic.performHapticFeedback(HapticFeedbackType.LongPress); answer() },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Call, "Answer", tint = Color.White, modifier = Modifier.size(22.dp)) }

            // flowing chevrons (bright spot travels away from the handle)
            Row(Modifier.align(Alignment.CenterStart).padding(start = 64.dp)) {
                for (i in 2 downTo 0) Icon(
                    Icons.Filled.ChevronLeft, null, tint = Color.White,
                    modifier = Modifier.size(22.dp).graphicsLayer {
                        val ph = (wave * 3f - i + 3f) % 3f
                        alpha = (0.15f + 0.85f * (1f - ph / 3f)) * (1f - kotlin.math.abs(frac))
                    }
                )
            }
            Row(Modifier.align(Alignment.CenterEnd).padding(end = 64.dp)) {
                for (i in 0..2) Icon(
                    Icons.Filled.ChevronRight, null, tint = Color.White,
                    modifier = Modifier.size(22.dp).graphicsLayer {
                        val ph = (wave * 3f - i + 3f) % 3f
                        alpha = (0.15f + 0.85f * (1f - ph / 3f)) * (1f - kotlin.math.abs(frac))
                    }
                )
            }

            // the draggable handle
            Box(
                Modifier
                    .offset { IntOffset(x.value.roundToInt(), 0) }
                    .size(handleSize)
                    .drawBehind {
                        val r = size.minDimension / 2f
                        // breathing halo
                        drawCircle(Color.White.copy(alpha = (1f - halo) * 0.28f), radius = r * (1f + halo * 0.22f), center = center)
                        // face: soft white, turning green / red while dragged
                        val base = Color(0xFFF4F5F7)
                        val tint = if (frac >= 0f) CallGreen else CallRed
                        drawCircle(lerp(base, tint, kotlin.math.abs(frac)), radius = r, center = center)
                        drawCircle(Color.White.copy(alpha = 0.6f), radius = r, center = center, style = Stroke(1.dp.toPx()))
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragEnd = { settle() },
                            onDragCancel = { settle() }
                        ) { change, dx ->
                            change.consume()
                            scope.launch { x.snapTo((x.value + dx).coerceIn(-travel, travel)) }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (frac < -0.15f) Icons.Filled.CallEnd else Icons.Filled.Call,
                    null,
                    tint = if (leaning) Color.White else Color(0xFF16181D),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Slide right to answer  •  left to decline", color = Color.White.copy(0.7f), fontSize = 12.sp)
    }
}

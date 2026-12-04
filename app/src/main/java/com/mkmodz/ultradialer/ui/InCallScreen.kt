package com.mkmodz.ultradialer.ui

import android.telecom.Call
import android.telecom.CallAudioState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mkmodz.ultradialer.call.CallManager
import com.mkmodz.ultradialer.call.CallRecorder
import com.mkmodz.ultradialer.call.CallUi
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.util.Dialer
import com.mkmodz.ultradialer.util.formatDuration
import com.mkmodz.ultradialer.util.formatNumber
import kotlinx.coroutines.delay

@Suppress("DEPRECATION")
@Composable
fun InCallScreen(onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val calls by CallManager.calls.collectAsState()
    val audio by CallManager.audio.collectAsState()
    val ver by Store.bgVersion.collectAsState()

    LaunchedEffect(calls.isEmpty()) {
        if (calls.isEmpty()) {
            delay(800)
            if (CallManager.calls.value.isEmpty()) onFinish()
        }
    }

    val ui: CallUi? = calls.firstOrNull { it.state == Call.STATE_RINGING }
        ?: calls.firstOrNull { it.state != Call.STATE_HOLDING }
        ?: calls.firstOrNull()

    // The screen going dark near the ear is handled by the call service (MkInCallService.updateProximity), from the
    // call state and audio route, so it no longer depends on this screen pausing and resuming.

    // A cheek or a pocket must never be able to hang up: taps on End / Mute / Hold / Speaker are ignored for a
    // moment right after this screen opens or the display comes back on.
    val guardUntil = remember { longArrayOf(android.os.SystemClock.elapsedRealtime() + 700L) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        guardUntil[0] = android.os.SystemClock.elapsedRealtime() + 700L
    }
    fun touchOk(): Boolean = android.os.SystemClock.elapsedRealtime() >= guardUntil[0]

    // Only an incoming call may light the screen up by itself; once it is answered the flag is dropped so this
    // screen can never switch the display back on against the ear.
    val ringMode = when {
        ui == null -> 0
        ui.state == Call.STATE_RINGING -> 1
        else -> 2
    }
    LaunchedEffect(ringMode) {
        if (ringMode == 0) return@LaunchedEffect
        var c: android.content.Context = ctx
        while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
        val act = c as? android.app.Activity ?: return@LaunchedEffect
        if (ringMode == 1) act.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        else act.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        if (android.os.Build.VERSION.SDK_INT >= 27) act.setTurnScreenOn(ringMode == 1)
    }

    if (ui == null) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }

    val bg = remember(ui.number, ui.incoming, ver) { Store.getBg(if (ui.incoming) "in" else "out", ui.number) }
    var keypad by remember { mutableStateOf(false) }

    val displayName = ui.name ?: if (ui.number.isBlank()) "Unknown" else formatNumber(ui.number)
    val muted = audio?.isMuted ?: false
    val route = audio?.route ?: CallAudioState.ROUTE_EARPIECE
    val speaker = route == CallAudioState.ROUTE_SPEAKER
    val btSupported = ((audio?.supportedRouteMask ?: 0) and CallAudioState.ROUTE_BLUETOOTH) != 0
    val btOn = route == CallAudioState.ROUTE_BLUETOOTH

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CallBackground(bg, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Black.copy(.6f), Color.Transparent, Color.Black.copy(.85f)))
            )
        )
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("MKMODZ", color = Gold, letterSpacing = 4.sp, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            CallStatusText(ui.state, ui.connectMs)
            val rec by CallRecorder.active.collectAsState()
            if (rec) RecBadge()
            Spacer(Modifier.weight(0.5f))

            ProAvatarRing(
                ringing = ui.state == Call.STATE_RINGING || ui.state == Call.STATE_DIALING || ui.state == Call.STATE_CONNECTING
            ) { Avatar(displayName, ui.photo, 132.dp) }
            Spacer(Modifier.height(18.dp))
            Text(displayName, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            if (ui.name != null && ui.number.isNotBlank()) Text(formatNumber(ui.number), color = Cyan, fontSize = 16.sp)
            Spacer(Modifier.height(16.dp))
            if (ui.state != Call.STATE_RINGING) WaveBars()
            Spacer(Modifier.weight(1f))

            // other calls (waiting / held)
            calls.filter { it.call != ui.call }.forEach { o ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp).glass(RoundedCornerShape(18.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        (if (o.state == Call.STATE_RINGING) "Waiting: " else "On hold: ") + (o.name ?: formatNumber(o.number)),
                        Modifier.weight(1f), color = Color.White, maxLines = 1
                    )
                    if (o.state == Call.STATE_RINGING) {
                        TextButton({ CallManager.answer(o.call) }) { Text("Answer", color = CallGreen) }
                        TextButton({ CallManager.reject(o.call) }) { Text("Decline", color = CallRed) }
                    } else TextButton({ CallManager.hold(o.call, false) }) { Text("Resume", color = Gold) }
                }
            }

            if (ui.state == Call.STATE_RINGING) {
                SwipeCallControl(
                    onAnswer = { CallManager.answer(ui.call) },
                    onDecline = { CallManager.reject(ui.call) },
                    modifier = Modifier.padding(bottom = 20.dp).popIn()
                )
            } else {
                Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ToggleBtn(if (muted) Icons.Filled.MicOff else Icons.Filled.Mic, "Mute", muted) { if (touchOk()) CallManager.mute(!muted) }
                    ToggleBtn(Icons.Filled.Dialpad, "Keypad", keypad) { if (touchOk()) keypad = !keypad }
                    ToggleBtn(Icons.Filled.VolumeUp, "Speaker", speaker) {
                        if (touchOk()) CallManager.route(if (speaker) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_SPEAKER)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    if (btSupported) ToggleBtn(Icons.Filled.Bluetooth, "Bluetooth", btOn) {
                        if (touchOk()) CallManager.route(if (btOn) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_BLUETOOTH)
                    }
                    if (ui.canHold) ToggleBtn(Icons.Filled.Pause, if (ui.state == Call.STATE_HOLDING) "Resume" else "Hold", ui.state == Call.STATE_HOLDING) {
                        if (touchOk()) CallManager.hold(ui.call, ui.state != Call.STATE_HOLDING)
                    }
                }
                EndCallButton { if (touchOk()) CallManager.end(ui.call) }
                Spacer(Modifier.height(12.dp))
            }
        }

        if (keypad) DtmfPad(ui.call) { keypad = false }
    }

    // Telecom asks for a SIM: pick automatically unless the user chose "Always ask".
    if (ui.state == Call.STATE_SELECT_PHONE_ACCOUNT) {
        val pref = Store.defaultSim.value
        if (pref != "ask") {
            LaunchedEffect(ui.call) {
                val h = Dialer.resolveAccount(ctx, pref)
                if (h != null) ui.call.phoneAccountSelected(h, false)
            }
        } else {
            val acc = Dialer.accounts(ctx)
            AlertDialog(
                onDismissRequest = { },
                // a stray touch outside the box (or the Back key) must not end the call; only "Cancel" does
                properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
                title = { Text("Call with") },
                text = {
                    Column {
                        acc.forEachIndexed { i, h ->
                            TextButton({ ui.call.phoneAccountSelected(h, false) }) { Text(Dialer.label(ctx, h, i)) }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton({ CallManager.end(ui.call) }) { Text("Cancel") } }
            )
        }
    }
}

/** Small blinking red "REC" mark shown while the call is being recorded. */
@Composable
private fun RecBadge() {
    val inf = rememberInfiniteTransition(label = "rec")
    val a by inf.animateFloat(0.3f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "reca")
    Row(
        Modifier.padding(top = 6.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(0.35f)).padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).graphicsLayer { alpha = a }.background(Color(0xFFFF3B30), CircleShape))
        Spacer(Modifier.width(6.dp))
        Text("REC", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}

/** Status line with its own ticking clock, so the once-a-second update redraws only this text. */
@Composable
private fun CallStatusText(state: Int, connectMs: Long) {
    val running = state == Call.STATE_ACTIVE && connectMs > 0
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running, connectMs) {
        while (running) {
            val t = System.currentTimeMillis()
            now = t
            // wake up just after the next whole second of the call, so the seconds never skip or lag behind
            val into = (t - connectMs).coerceAtLeast(0L) % 1000L
            delay(1000L - into + 15L)
        }
    }
    val text = when (state) {
        Call.STATE_RINGING -> "Incoming call"
        Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_NEW -> "Calling…"
        Call.STATE_HOLDING -> "On hold"
        Call.STATE_ACTIVE -> formatDuration(if (connectMs > 0) ((now - connectMs) / 1000).coerceAtLeast(0) else 0L)
        Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> "Call ended"
        else -> "…"
    }
    Text(text, color = Color.White.copy(.9f), fontSize = 18.sp)
}

/** Light-trail ring around the caller picture. A bright comet arc with a glowing head circles the photo, a thinner
 *  arc counter-rotates inside it, a soft halo breathes behind, and while calling, ripples fan outward.
 *  Everything is drawn in the draw phase, so the animation never recomposes anything. */
@Composable
private fun ProAvatarRing(ringing: Boolean, content: @Composable () -> Unit) {
    val inf = rememberInfiniteTransition(label = "ringfx")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "spin")
    val spinBack by inf.animateFloat(360f, 0f, infiniteRepeatable(tween(5200, easing = LinearEasing)), label = "spinb")
    val breathe by inf.animateFloat(0.25f, 0.6f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "breath")
    val ripple by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "ripple")
    val cyan = Color(0xFF22D3EE)
    val pink = Color(0xFFFF5FA2)
    val gold = Color(0xFFFFE08A)

    Box(
        Modifier
            .size(196.dp)
            .drawBehind {
                val c = center
                val photoR = 66.dp.toPx()          // radius of the photo (132dp)
                val ringR = photoR + 11.dp.toPx()  // main light track
                val innerR = photoR + 5.dp.toPx()  // thin counter-rotating track

                // breathing halo
                drawCircle(
                    Brush.radialGradient(
                        listOf(pink.copy(alpha = breathe * 0.55f), cyan.copy(alpha = breathe * 0.18f), Color.Transparent),
                        center = c, radius = size.minDimension / 2f
                    ),
                    radius = size.minDimension / 2f, center = c
                )

                // ripples while the call is being set up
                if (ringing) {
                    for (k in 0..1) {
                        val p = (ripple + k * 0.5f) % 1f
                        drawCircle(
                            Color.White.copy(alpha = (1f - p) * 0.35f),
                            radius = ringR + p * 22.dp.toPx(), center = c,
                            style = Stroke(1.5.dp.toPx())
                        )
                    }
                }

                // faint static track
                drawCircle(Color.White.copy(alpha = 0.10f), radius = ringR, center = c, style = Stroke(1.dp.toPx()))

                // comet: glow layer + sharp layer + bright head
                rotate(spin, c) {
                    val glowBrush = Brush.sweepGradient(
                        0f to Color.Transparent, 0.45f to Color.Transparent,
                        0.75f to cyan.copy(alpha = 0.18f), 0.92f to pink.copy(alpha = 0.30f),
                        1f to gold.copy(alpha = 0.40f), center = c
                    )
                    val sharpBrush = Brush.sweepGradient(
                        0f to Color.Transparent, 0.45f to Color.Transparent,
                        0.75f to cyan.copy(alpha = 0.75f), 0.92f to pink,
                        1f to gold, center = c
                    )
                    drawCircle(glowBrush, radius = ringR, center = c, style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
                    drawCircle(sharpBrush, radius = ringR, center = c, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                    val head = Offset(c.x + ringR, c.y)
                    drawCircle(gold.copy(alpha = 0.35f), radius = 7.dp.toPx(), center = head)
                    drawCircle(Color.White, radius = 2.6.dp.toPx(), center = head)
                }

                // inner thin trail, opposite direction
                rotate(spinBack, c) {
                    val thin = Brush.sweepGradient(
                        0f to Color.Transparent, 0.62f to Color.Transparent,
                        0.9f to cyan.copy(alpha = 0.55f), 1f to Color.White.copy(alpha = 0.9f), center = c
                    )
                    drawCircle(thin, radius = innerR, center = c, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(136.dp).background(Color(0xFF0B0C10), CircleShape), contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun ToggleBtn(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    CallActionButton(icon, label, active, onClick = onClick)
}

@Composable
private fun DtmfPad(call: Call, onClose: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    val keys = listOf("123", "456", "789", "*0#")
    Box(Modifier.fillMaxSize().background(Color.Black.copy(.6f)).clickable(onClick = onClose), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp).glass().clickable(enabled = false) {}.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(typed.ifEmpty { " " }, Modifier.weight(1f), color = Color.White, fontSize = 26.sp, maxLines = 1)
                IconButton(onClose) { Icon(Icons.Filled.Close, "Close keypad", tint = Gold) }
            }
            Spacer(Modifier.height(8.dp))
            keys.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    row.forEach { ch ->
                        Box(
                            Modifier
                                .size(64.dp)
                                .glass(CircleShape)
                                .pointerInput(ch) {
                                    detectTapGestures(onPress = {
                                        CallManager.dtmf(call, ch, true)
                                        typed += ch
                                        tryAwaitRelease()
                                        CallManager.dtmf(call, ch, false)
                                    })
                                },
                            contentAlignment = Alignment.Center
                        ) { Text(ch.toString(), color = Color.White, fontSize = 26.sp) }
                    }
                }
            }
        }
    }
}

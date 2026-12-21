package com.mkmodz.ultradialer.call

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Notification
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.os.PowerManager
import android.telecom.Call
import android.telecom.DisconnectCause
import android.telecom.CallAudioState
import android.telecom.InCallService
import com.mkmodz.ultradialer.R
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.util.formatNumber

/** Native in-call service: active when MKMODZ holds the default dialer role. */
class MkInCallService : InCallService() {

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
    }

    private val watchers = HashMap<Call, Call.Callback>()
    // for the "Missed call" notification: who was ringing (number, name) and which calls were ever answered
    private val ringInfo = HashMap<Call, Pair<String, String?>>()
    private val answered = HashSet<Call>()

    /** Screen is on and unlocked: an incoming call is then shown as a banner at the top, not as a full-screen takeover. */
    private fun deviceInUse(): Boolean = try {
        val pm = getSystemService(PowerManager::class.java)
        val km = getSystemService(KeyguardManager::class.java)
        pm.isInteractive && !km.isKeyguardLocked
    } catch (_: Exception) { false }

    private fun bannerPossible(): Boolean = try {
        getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    } catch (_: Exception) { false }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        CallManager.service = this
        CallManager.add(call)
        val w = object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) = handleState(call, state)
        }
        watchers[call] = w
        call.registerCallback(w)
        if (call.state == Call.STATE_RINGING) {
            RingerController.start(this)
            val num = call.details?.handle?.schemeSpecificPart ?: ""
            ringInfo[call] = Pair(num, CallManager.calls.value.firstOrNull { it.call == call }?.name)
        }
        handleState(call, call.state)
        updateNotification(null)
        updateProximity()
        // Phone in use + notifications allowed: the incoming call drops down as a banner (Answer / Decline) at the top.
        // Phone locked or screen off: the full screen call UI opens as before.
        if (!(call.state == Call.STATE_RINGING && deviceInUse() && bannerPossible())) launchUi()
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        watchers.remove(call)?.let { call.unregisterCallback(it) }
        val rang = ringInfo.remove(call)
        val wasAnswered = answered.remove(call)
        if (rang != null && !wasAnswered) {
            val code = call.details?.disconnectCause?.code
            if (code != null && code != DisconnectCause.LOCAL && code != DisconnectCause.REJECTED) {
                val name = rang.second ?: CallManager.calls.value.firstOrNull { it.call == call }?.name
                postMissed(rang.first, name)
            }
        }
        CallManager.remove(call)
        if (calls.none { it != call && it.state == Call.STATE_RINGING }) RingerController.stop()
        stopRecording(call)
        updateNotification(call)
        updateProximity(removed = call)
        if (CallManager.calls.value.isEmpty()) {
            CallManager.service = null
        }
    }

    /** The volume / power key silences the ringer. */
    override fun onSilenceRinger() {
        RingerController.stop()
    }

    override fun onDestroy() {
        RingerController.stop()
        CallRecorder.stop(this)
        Proximity.set(this, false)
        super.onDestroy()
    }

    /**
     * Screen follows the proximity sensor while a call is live (dialing / connected), no call is ringing and the
     * sound goes to the earpiece or a wired headset. Decided here, from the call itself, so it never depends on the
     * call screen being on screen (see Proximity).
     */
    @Suppress("DEPRECATION")
    private fun updateProximity(removed: Call? = null) {
        val list = calls.filter { it != removed }
        val ringing = list.any { it.state == Call.STATE_RINGING }
        val live = list.any {
            it.state == Call.STATE_DIALING || it.state == Call.STATE_CONNECTING || it.state == Call.STATE_ACTIVE
        }
        val route = CallManager.audio.value?.route ?: CallAudioState.ROUTE_EARPIECE
        val atEar = route == CallAudioState.ROUTE_EARPIECE || route == CallAudioState.ROUTE_WIRED_HEADSET
        val want = live && !ringing && atEar && Store.proximityOff.value
        // call is over (or being torn down): keep the screen dark until the phone has left the ear
        val over = list.none { it.state != Call.STATE_DISCONNECTED && it.state != Call.STATE_DISCONNECTING }
        Proximity.set(this, want, waitForFar = over)
    }

    private fun handleState(call: Call, state: Int) {
        if (state != Call.STATE_RINGING && calls.none { it.state == Call.STATE_RINGING }) RingerController.stop()
        updateNotification(null)
        updateProximity()
        // If the call screen is not on screen (closed, or Android blocked it from opening), bring it back.
        val bannerOnly = state == Call.STATE_RINGING && deviceInUse() && bannerPossible()
        if (!InCallActivity.alive && !bannerOnly &&
            (state == Call.STATE_RINGING || state == Call.STATE_DIALING || state == Call.STATE_ACTIVE)) launchUi()
        if (state == Call.STATE_ACTIVE || state == Call.STATE_HOLDING) answered.add(call)
        when (state) {
            Call.STATE_ACTIVE -> startRecording(call)
            Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> stopRecording(call)
        }
    }

    // ---- call recording (only when switched on in Settings) ----
    private fun startRecording(call: Call) {
        if (!Store.recordCalls.value || CallRecorder.active.value) return
        val number = call.details?.handle?.schemeSpecificPart ?: ""
        val label = CallManager.calls.value.firstOrNull { it.call == call }?.name
            ?: number.ifBlank { "Unknown" }
        if (!CallRecorder.start(this, call, label)) return
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(REC_CHANNEL, "Call recording", NotificationManager.IMPORTANCE_LOW)
            )
            val n = Notification.Builder(this, REC_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Recording call")
                .setContentText("Saved to Music / ${CallRecorder.FOLDER}")
                .setOngoing(true)
                .build()
            if (android.os.Build.VERSION.SDK_INT >= 29)
                startForeground(REC_NOTIF, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(REC_NOTIF, n)
        } catch (_: Throwable) {
            // Not allowed to run in the foreground right now; recording still continues while the call screen is open.
        }
    }

    private fun stopRecording(call: Call) {
        if (!CallRecorder.isRecording(call)) return
        CallRecorder.stop(this)
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Throwable) {}
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        CallManager.audio.value = audioState
        updateProximity()
    }

    /** Called when a caller's name arrives a moment after the call started, so the banner shows the name too. */
    fun refreshNotification() = updateNotification(null)

    private fun launchUi() {
        try {
            startActivity(
                Intent(this, InCallActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        } catch (_: Exception) {
            // Background activity starts may be restricted; the full-screen notification covers this.
        }
    }

    /**
     * One notification for the call(s) in progress: opens the call screen when tapped, can pop the call screen up
     * on a locked / other-app screen (full-screen intent), and shows a live ticking timer once connected.
     */
    @Suppress("DEPRECATION")
    private fun updateNotification(removed: Call?) {
        val nm = getSystemService(NotificationManager::class.java)
        val list = calls.filter { it != removed && it.state != Call.STATE_DISCONNECTED }
        if (list.isEmpty()) {
            nm.cancel(NOTIF_ID)
            return
        }
        val call = list.firstOrNull { it.state == Call.STATE_RINGING } ?: list.first()
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Incoming & ongoing calls", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)          // the ringtone is played by the app itself
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val number = call.details?.handle?.schemeSpecificPart ?: ""
        val ui = CallManager.calls.value.firstOrNull { it.call == call }
        val title = ui?.name ?: if (number.isBlank()) "Unknown" else formatNumber(number)
        val ringing = call.state == Call.STATE_RINGING
        val text = when (call.state) {
            Call.STATE_RINGING -> if (ui?.name != null && number.isNotBlank()) "Incoming call  •  " + formatNumber(number) else "Incoming call"
            Call.STATE_ACTIVE -> "Ongoing call  •  tap to return"
            Call.STATE_HOLDING -> "On hold"
            else -> "Calling…"
        }
        fun actionPi(action: String, code: Int) = PendingIntent.getBroadcast(
            this, code,
            Intent(action).setComponent(ComponentName(this, CallActionReceiver::class.java)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun build(callStyle: Boolean): Notification {
            val b = Notification.Builder(this, CHANNEL)
                .setSmallIcon(if (ringing) android.R.drawable.sym_call_incoming else android.R.drawable.sym_action_call)
                .setContentTitle(title)
                .setContentText(text)
                .setCategory(Notification.CATEGORY_CALL)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pi)
            if (call.state == Call.STATE_ACTIVE) {
                val t = (ui?.connectMs ?: 0L).takeIf { it > 0 } ?: System.currentTimeMillis()
                b.setUsesChronometer(true).setWhen(t).setShowWhen(true)
            }
            if (ringing) {
                val answer = actionPi(CallActionReceiver.ACTION_ANSWER, 1)
                val decline = actionPi(CallActionReceiver.ACTION_DECLINE, 2)
                // phone locked / screen off: pops the full call screen; phone in use: drops down as a premium banner
                b.setFullScreenIntent(pi, true)
                if (callStyle) {
                    val rv = android.widget.RemoteViews(packageName, R.layout.notif_call)
                    rv.setTextViewText(R.id.notif_title, title)
                    rv.setTextViewText(R.id.notif_sub, text)
                    rv.setImageViewBitmap(R.id.notif_photo, callerBitmap(ui?.photo))
                    rv.setOnClickPendingIntent(R.id.notif_answer, answer)
                    rv.setOnClickPendingIntent(R.id.notif_decline, decline)
                    b.setStyle(Notification.DecoratedCustomViewStyle())
                    b.setCustomContentView(rv)
                    b.setCustomHeadsUpContentView(rv)
                } else {
                    b.addAction(android.R.drawable.sym_action_call, "Answer", answer)
                    b.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Decline", decline)
                }
            }
            return b.build()
        }
        try {
            val n = try { build(true) } catch (_: Throwable) { build(false) }
            nm.notify(NOTIF_ID, n)
        } catch (_: SecurityException) {
        }
    }

    /** Round caller picture for the banner: the contact's photo, else the user's default call picture, else the built-in one. */
    private fun callerBitmap(photo: String?): android.graphics.Bitmap {
        val px = 160
        var src: android.graphics.Bitmap? = null
        try {
            if (photo != null) {
                val o = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
                src = if (photo.startsWith("content:") || photo.startsWith("file:"))
                    contentResolver.openInputStream(android.net.Uri.parse(photo))?.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
                else android.graphics.BitmapFactory.decodeFile(photo, o)
            }
        } catch (_: Throwable) {}
        if (src == null) src = try { Store.callAvatarPath()?.let { android.graphics.BitmapFactory.decodeFile(it) } } catch (_: Throwable) { null }
        val bmp: android.graphics.Bitmap = src
            ?: android.graphics.BitmapFactory.decodeResource(
                resources, R.drawable.avatar_default, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }
            )
            ?: android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)
        val out = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(out)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        cv.drawCircle(px / 2f, px / 2f, px / 2f, paint)
        paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
        val side = minOf(bmp.width, bmp.height)
        val r = android.graphics.Rect((bmp.width - side) / 2, (bmp.height - side) / 2, (bmp.width + side) / 2, (bmp.height + side) / 2)
        cv.drawBitmap(bmp, r, android.graphics.Rect(0, 0, px, px), paint)
        return out
    }

    /** "Missed call" notification (also when the screen is off). Tap opens the app. */
    private fun postMissed(number: String, name: String?) {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(MISSED_CHANNEL, "Missed calls", NotificationManager.IMPORTANCE_HIGH).apply {
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    enableVibration(true)
                }
            )
            val open = packageManager.getLaunchIntentForPackage(packageName)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pi = PendingIntent.getActivity(
                this, 5, open ?: Intent(), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val who = name?.takeIf { it.isNotBlank() } ?: if (number.isBlank()) "Unknown caller" else formatNumber(number)
            val n = Notification.Builder(this, MISSED_CHANNEL)
                .setSmallIcon(android.R.drawable.sym_call_missed)
                .setContentTitle("Missed call")
                .setContentText(who)
                .setCategory(Notification.CATEGORY_MISSED_CALL)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis())
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(MISSED_NOTIF_BASE + (number.hashCode() and 0xFFFF), n)
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val CHANNEL = "incoming_calls_v2"
        private const val MISSED_CHANNEL = "missed_calls"
        private const val MISSED_NOTIF_BASE = 5000
        private const val NOTIF_ID = 4242
        private const val REC_CHANNEL = "call_recording"
        private const val REC_NOTIF = 4243
    }
}

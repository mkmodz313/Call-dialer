package com.mkmodz.ultradialer.call

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Notification
import android.content.Intent
import android.telecom.Call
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

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        CallManager.service = this
        CallManager.add(call)
        val w = object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) = handleState(call, state)
        }
        watchers[call] = w
        call.registerCallback(w)
        if (call.state == Call.STATE_RINGING) RingerController.start(this)
        handleState(call, call.state)
        updateNotification(null)
        updateProximity()
        launchUi()
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        watchers.remove(call)?.let { call.unregisterCallback(it) }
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
        if (!InCallActivity.alive && (state == Call.STATE_RINGING || state == Call.STATE_DIALING || state == Call.STATE_ACTIVE)) launchUi()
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
    private fun updateNotification(removed: Call?) {
        val nm = getSystemService(NotificationManager::class.java)
        val list = calls.filter { it != removed && it.state != Call.STATE_DISCONNECTED }
        if (list.isEmpty()) {
            nm.cancel(NOTIF_ID)
            return
        }
        val call = list.firstOrNull { it.state == Call.STATE_RINGING } ?: list.first()
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Calls", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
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
        val text = when (call.state) {
            Call.STATE_RINGING -> "Incoming call"
            Call.STATE_ACTIVE -> "Ongoing call  •  tap to return"
            Call.STATE_HOLDING -> "On hold"
            else -> "Calling…"
        }
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pi)
        if (call.state == Call.STATE_ACTIVE) {
            val t = (ui?.connectMs ?: 0L).takeIf { it > 0 } ?: System.currentTimeMillis()
            b.setUsesChronometer(true).setWhen(t).setShowWhen(true)
        } else {
            b.setFullScreenIntent(pi, true)
        }
        try {
            nm.notify(NOTIF_ID, b.build())
        } catch (_: SecurityException) {
        }
    }

    companion object {
        private const val CHANNEL = "incoming_calls"
        private const val NOTIF_ID = 4242
        private const val REC_CHANNEL = "call_recording"
        private const val REC_NOTIF = 4243
    }
}

package com.mkmodz.ultradialer.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.Call

/** Answer / Decline buttons of the incoming-call notification that drops down at the top of the screen. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ringing = CallManager.calls.value.firstOrNull { it.state == Call.STATE_RINGING } ?: return
        RingerController.stop()
        try {
            when (intent.action) {
                ACTION_ANSWER -> CallManager.answer(ringing.call)
                ACTION_DECLINE -> CallManager.reject(ringing.call)
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        const val ACTION_ANSWER = "com.mkmodz.ultradialer.ANSWER_CALL"
        const val ACTION_DECLINE = "com.mkmodz.ultradialer.DECLINE_CALL"
    }
}

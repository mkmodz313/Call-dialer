package com.mkmodz.ultradialer.call

import android.content.Context
import android.os.PowerManager

/**
 * Turns the screen off while the phone is held to the ear, like every normal dialer.
 *
 * It is driven by the CALL (state + audio route, see MkInCallService.updateProximity) and NOT by the call screen's
 * lifecycle. The old version released the lock whenever the call screen paused; but the screen pausing is exactly
 * what happens when the sensor turns the display off, so the lock was dropped, the display came back on against the
 * cheek, the lock was re-taken, and so on: flicker, a screen stuck black, and a cheek pressing End / Mute.
 */
object Proximity {
    private var lock: PowerManager.WakeLock? = null

    /**
     * @param on          true = screen follows the proximity sensor, false = normal screen behaviour
     * @param waitForFar  when releasing at the end of a call: keep the screen off until the phone has really left the
     *                    ear, so the face cannot touch the screen the moment the call ends
     */
    @Synchronized
    fun set(ctx: Context, on: Boolean, waitForFar: Boolean = false) {
        try {
            if (on) {
                if (lock?.isHeld == true) return
                val pm = ctx.applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
                if (!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
                lock = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "mkmodz:proximity").apply {
                    setReferenceCounted(false)
                    acquire(4 * 60 * 60 * 1000L)
                }
            } else {
                val l = lock
                lock = null
                if (l != null && l.isHeld) {
                    if (waitForFar) l.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY) else l.release()
                }
            }
        } catch (_: Exception) {
        }
    }
}

package com.mkmodz.ultradialer.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.media.MediaPlayer
import com.mkmodz.ultradialer.data.BundledRingtones
import com.mkmodz.ultradialer.data.Store

/**
 * Plays the incoming-call ringtone itself (the service declares IN_CALL_SERVICE_RINGING).
 * Uses the ringtone chosen in Settings, or the phone's own default ringtone.
 * Follows the phone's ringer mode: normal = sound + vibration, vibrate = vibration only, silent = nothing.
 */
object RingerController {
    private var ringtone: Ringtone? = null
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    @Synchronized
    @Suppress("DEPRECATION")
    fun start(ctx: Context) {
        stop()
        val app = ctx.applicationContext
        val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val mode = am.ringerMode
        if (mode == AudioManager.RINGER_MODE_SILENT) return

        val pref = Store.ringtone.value
        if (mode == AudioManager.RINGER_MODE_NORMAL && pref != "silent") {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            var started = false
            val bundled = BundledRingtones.find(pref)
            if (bundled != null) {
                try {
                    val afd = app.resources.openRawResourceFd(bundled.res)
                    val mp = MediaPlayer()
                    mp.setAudioAttributes(attrs)
                    mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    afd.close()
                    mp.isLooping = true
                    mp.prepare()
                    mp.start()
                    player = mp
                    started = true
                } catch (_: Exception) {
                    try { player?.release() } catch (_: Exception) {}
                    player = null
                }
            }
            val fallback: Uri? = RingtoneManager.getActualDefaultRingtoneUri(app, RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val own = if (pref.isBlank() || pref.startsWith("raw:")) null else Uri.parse(pref)
            val candidates = if (started) emptyList() else listOfNotNull(own, fallback)
            for (u in candidates) {
                try {
                    val r = RingtoneManager.getRingtone(app, u) ?: continue
                    r.audioAttributes = attrs
                    if (Build.VERSION.SDK_INT >= 28) r.isLooping = true
                    r.play()
                    ringtone = r
                    break
                } catch (_: Exception) {
                }
            }
        }

        try {
            val v = app.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (v.hasVibrator()) {
                v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 600), 0))
                vibrator = v
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun stop() {
        try { ringtone?.stop() } catch (_: Exception) {}
        try { player?.stop() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
        player = null
        ringtone = null
        try { vibrator?.cancel() } catch (_: Exception) {}
        vibrator = null
    }
}

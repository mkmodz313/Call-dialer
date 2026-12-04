package com.mkmodz.ultradialer.data

import android.content.Context
import android.media.MediaPlayer
import com.mkmodz.ultradialer.R

/** Ringtones that ship inside the app (work fully offline). Stored in Settings as "raw:<key>". */
data class Bundled(val key: String, val title: String, val res: Int)

object BundledRingtones {
    val all = listOf(
        Bundled("classic_bell", "Classic Bell", R.raw.ring_classic_bell),
        Bundled("marimba_rise", "Marimba Rise", R.raw.ring_marimba_rise),
        Bundled("crystal_drops", "Crystal Drops", R.raw.ring_crystal_drops),
        Bundled("digital_pulse", "Digital Pulse", R.raw.ring_digital_pulse),
        Bundled("retro_phone", "Retro Phone", R.raw.ring_retro_phone),
        Bundled("soft_piano", "Soft Piano", R.raw.ring_soft_piano),
        Bundled("morning_light", "Morning Light", R.raw.ring_morning_light),
        Bundled("royal_tone", "Royal Tone", R.raw.ring_royal_tone),
        Bundled("night_groove", "Night Groove", R.raw.ring_night_groove),
        Bundled("sparkle", "Sparkle", R.raw.ring_sparkle),
    )

    fun find(pref: String): Bundled? =
        if (pref.startsWith("raw:")) all.firstOrNull { it.key == pref.removePrefix("raw:") } else null
}

/** Plays a short preview inside Settings. */
object RingPreview {
    private var mp: MediaPlayer? = null

    fun play(ctx: Context, res: Int, onDone: () -> Unit) {
        stop()
        try {
            val m = MediaPlayer.create(ctx.applicationContext, res) ?: return
            m.setOnCompletionListener { stop(); onDone() }
            m.start()
            mp = m
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try { mp?.stop() } catch (_: Exception) {}
        try { mp?.release() } catch (_: Exception) {}
        mp = null
    }
}

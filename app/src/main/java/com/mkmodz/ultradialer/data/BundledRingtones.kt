package com.mkmodz.ultradialer.data

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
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
        Bundled("marimba_dance", "Marimba Dance", R.raw.ring_marimba_dance),
        Bundled("glass_harp", "Glass Harp", R.raw.ring_glass_harp),
        Bundled("bongo_beat", "Bongo Beat", R.raw.ring_bongo_beat),
        Bundled("piano_waltz", "Piano Waltz", R.raw.ring_piano_waltz),
        Bundled("flute_breeze", "Flute Breeze", R.raw.ring_flute_breeze),
        Bundled("synth_wave", "Synth Wave", R.raw.ring_synth_wave),
        Bundled("chime_cascade", "Chime Cascade", R.raw.ring_chime_cascade),
        Bundled("harp_dream", "Harp Dream", R.raw.ring_harp_dream),
        Bundled("xylo_bounce", "Xylo Bounce", R.raw.ring_xylo_bounce),
        Bundled("bell_tower", "Bell Tower", R.raw.ring_bell_tower),
        Bundled("funk_bass", "Funk Bass", R.raw.ring_funk_bass),
        Bundled("electric_piano", "Electric Piano", R.raw.ring_electric_piano),
        Bundled("music_box", "Music Box", R.raw.ring_music_box),
        Bundled("steel_drum", "Steel Drum", R.raw.ring_steel_drum),
        Bundled("vibraphone_night", "Vibraphone Night", R.raw.ring_vibraphone_night),
        Bundled("sunrise_strings", "Sunrise Strings", R.raw.ring_sunrise_strings),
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

    /** Preview of a ringtone the user added (a file or one picked from the phone's own list). */
    fun playUri(ctx: Context, uri: Uri, onDone: () -> Unit) {
        stop()
        try {
            val m = MediaPlayer()
            m.setDataSource(ctx.applicationContext, uri)
            m.setOnCompletionListener { stop(); onDone() }
            m.prepare()
            m.start()
            mp = m
        } catch (_: Exception) {
            try { mp?.release() } catch (_: Exception) {}
            mp = null
            onDone()
        }
    }

    fun stop() {
        try { mp?.stop() } catch (_: Exception) {}
        try { mp?.release() } catch (_: Exception) {}
        mp = null
    }
}

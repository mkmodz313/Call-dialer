package com.mkmodz.ultradialer.ui

import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mkmodz.ultradialer.data.BundledRingtones
import com.mkmodz.ultradialer.data.RingPreview
import com.mkmodz.ultradialer.data.Store
import androidx.core.content.FileProvider
import com.mkmodz.ultradialer.util.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Name ringtone maker: a voice says the person's name over background music (a built-in tune or the user's own
 * audio file) and the result is saved as a ringtone, like the name-ringtone websites do. Everything happens on the
 * phone: the phone's text-to-speech engine makes the voice, the app mixes it with the music and writes a WAV file.
 */
object NameRingtoneEngine {
    private const val OUT_RATE = 32000

    class Pcm(val data: ShortArray, val rate: Int)

    /** Returns the file:// uri of the finished ringtone. Throws Exception(message) with a readable message. */
    suspend fun create(
        ctx: Context,
        name: String,
        message: String,
        locale: Locale,
        musicRes: Int?,
        musicUri: Uri?,
        seconds: Int,
        repeats: Int,
        voiceName: String,
        pitch: Float,
        rate: Float,
        onStatus: (String) -> Unit,
    ): String {
        val app = ctx.applicationContext
        val text = message.replace("{name}", name).trim()
        onStatus("Making the voice…")
        val voice = speak(app, text, locale, voiceName, pitch, rate) ?: throw Exception(
            "Could not make the voice. Check that a text-to-speech engine and voice (for this language) is installed in the phone's settings."
        )
        onStatus("Reading the music…")
        val music = withContext(Dispatchers.Default) {
            try {
                decodeMusic(app, musicRes, musicUri, seconds + 5)
            } catch (e: Exception) {
                null
            }
        } ?: throw Exception("Could not read that music. Try another file (MP3, M4A, WAV, OGG).")
        onStatus("Mixing…")
        val wav = withContext(Dispatchers.Default) {
            val mixed = mix(music, trim(voice), seconds, repeats)
            val dir = File(app.filesDir, "ringtone").apply { mkdirs() }
            val safe = name.filter { it.isLetterOrDigit() }.take(20).ifEmpty { "name" }
            val f = File(dir, safe + "_ringtone_" + System.currentTimeMillis() + ".wav")
            writeWav(f, mixed, OUT_RATE)
            f
        }
        return Uri.fromFile(wav).toString()
    }

    // ---------------- voice (text-to-speech) ----------------

    private suspend fun speak(app: Context, text: String, locale: Locale, voiceName: String, pitch: Float, rate: Float): Pcm? = withContext(Dispatchers.Main) {
        var tts: TextToSpeech? = null
        try {
            val ready = withTimeoutOrNull(15_000L) {
                suspendCancellableCoroutine<Boolean> { c ->
                    tts = TextToSpeech(app) { st -> if (c.isActive) c.resume(st == TextToSpeech.SUCCESS) }
                }
            } ?: false
            val engine = tts
            if (!ready || engine == null) return@withContext null
            if (engine.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) engine.language = locale
            if (voiceName.isNotEmpty()) {
                try { engine.voices?.firstOrNull { it.name == voiceName }?.let { engine.voice = it } } catch (_: Exception) {}
            }
            engine.setPitch(pitch)
            engine.setSpeechRate(rate)
            val out = File(app.cacheDir, "tts_" + System.nanoTime() + ".wav")
            val done = withTimeoutOrNull(30_000L) {
                suspendCancellableCoroutine<Boolean> { c ->
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) { if (c.isActive) c.resume(true) }
                        @Suppress("OVERRIDE_DEPRECATION")
                        override fun onError(utteranceId: String?) { if (c.isActive) c.resume(false) }
                        override fun onError(utteranceId: String?, errorCode: Int) { if (c.isActive) c.resume(false) }
                    })
                    val r = engine.synthesizeToFile(text, Bundle(), out, "mkname")
                    if (r != TextToSpeech.SUCCESS && c.isActive) c.resume(false)
                }
            } ?: false
            if (!done) return@withContext null
            val pcm = withContext(Dispatchers.Default) { readWav(out) }
            out.delete()
            pcm
        } finally {
            try { tts?.shutdown() } catch (_: Exception) {}
        }
    }

    private fun readWav(f: File): Pcm? {
        val b = f.readBytes()
        if (b.size < 44 || String(b, 0, 4, Charsets.US_ASCII) != "RIFF") return null
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var rate = 0
        var ch = 1
        var bits = 16
        var dataOff = -1
        var dataLen = 0
        while (pos + 8 <= b.size) {
            val id = String(b, pos, 4, Charsets.US_ASCII)
            var len = bb.getInt(pos + 4)
            val body = pos + 8
            if (id == "fmt ") {
                ch = bb.getShort(body + 2).toInt()
                rate = bb.getInt(body + 4)
                bits = bb.getShort(body + 14).toInt()
            } else if (id == "data") {
                if (len < 0 || body + len > b.size) len = b.size - body
                dataOff = body
                dataLen = len
                break
            }
            if (len < 0) break
            pos = body + len + (len and 1)
        }
        if (dataOff < 0 || rate <= 0 || bits != 16 || ch < 1) return null
        val n = dataLen / 2 / ch
        val out = ShortArray(n)
        for (i in 0 until n) {
            var s = 0
            for (c in 0 until ch) s += bb.getShort(dataOff + (i * ch + c) * 2).toInt()
            out[i] = (s / ch).toShort()
        }
        return Pcm(out, rate)
    }

    /** Cuts the silence the speech engine puts before and after the words. */
    private fun trim(p: Pcm): Pcm {
        val d = p.data
        val th = 500
        var a = 0
        while (a < d.size && Math.abs(d[a].toInt()) < th) a++
        var z = d.size - 1
        while (z > a && Math.abs(d[z].toInt()) < th) z--
        val pad = p.rate / 20
        val from = (a - pad).coerceAtLeast(0)
        val to = (z + pad).coerceAtMost(d.size - 1)
        if (to <= from) return p
        return Pcm(d.copyOfRange(from, to + 1), p.rate)
    }

    // ---------------- music (any audio file / built-in tune) ----------------

    private fun decodeMusic(ctx: Context, res: Int?, uri: Uri?, maxSeconds: Int): Pcm? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            if (uri != null) ex.setDataSource(ctx, uri, null)
            else if (res != null) ctx.resources.openRawResourceFd(res).use { ex.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            else return null
            var track = -1
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) { track = i; fmt = f; break }
            }
            if (track < 0 || fmt == null) return null
            ex.selectTrack(track)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()
            val info = MediaCodec.BufferInfo()
            val bos = ByteArrayOutputStream()
            var inDone = false
            var outDone = false
            var limit = maxSeconds.toLong() * rate * ch * 2
            var guard = 0
            while (!outDone && guard++ < 400000) {
                if (!inDone) {
                    val ii = c.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        val ib = c.getInputBuffer(ii)!!
                        val n = ex.readSampleData(ib, 0)
                        if (n < 0) {
                            c.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            c.queueInputBuffer(ii, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val oi = c.dequeueOutputBuffer(info, 10_000)
                if (oi >= 0) {
                    val ob = c.getOutputBuffer(oi)!!
                    ob.position(info.offset)
                    ob.limit(info.offset + info.size)
                    val chunk = ByteArray(info.size)
                    ob.get(chunk)
                    bos.write(chunk)
                    c.releaseOutputBuffer(oi, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 || bos.size() >= limit) outDone = true
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val nf = c.outputFormat
                    rate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    ch = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    limit = maxSeconds.toLong() * rate * ch * 2
                }
            }
            val bytes = bos.toByteArray()
            val frames = bytes.size / 2 / ch
            if (frames <= 0) return null
            val sb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val mono = ShortArray(frames)
            for (i in 0 until frames) {
                var s = 0
                for (k in 0 until ch) s += sb.get(i * ch + k).toInt()
                mono[i] = (s / ch).toShort()
            }
            return Pcm(mono, rate)
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { ex.release() } catch (_: Exception) {}
        }
    }

    // ---------------- mixing ----------------

    private fun resample(p: Pcm, to: Int): FloatArray {
        val src = p.data
        if (src.isEmpty()) return FloatArray(0)
        val n = (src.size.toLong() * to / p.rate).toInt()
        val out = FloatArray(n)
        val ratio = p.rate.toDouble() / to
        for (i in 0 until n) {
            val x = i * ratio
            val i0 = x.toInt().coerceAtMost(src.size - 1)
            val i1 = (i0 + 1).coerceAtMost(src.size - 1)
            val f = (x - i0).toFloat()
            out[i] = (src[i0] + (src[i1] - src[i0]) * f) / 32768f
        }
        return out
    }

    private fun mix(music: Pcm, voice: Pcm, seconds: Int, repeatsWanted: Int): ShortArray {
        val n = seconds * OUT_RATE
        val m = resample(music, OUT_RATE)
        val v = resample(voice, OUT_RATE)
        // voice to a clear, constant level
        var vp = 0f
        for (x in v) vp = Math.max(vp, Math.abs(x))
        if (vp > 0.001f) { val g = 0.95f / vp; for (i in v.indices) v[i] *= g }

        // where the name is said: first time after a short lead-in, then evenly spread
        val lead = OUT_RATE
        val span = n - lead - v.size - OUT_RATE
        val repeats = if (span <= 0) 1 else repeatsWanted.coerceIn(1, 3)
        val starts = IntArray(repeats) { k ->
            if (span <= 0) ((n - v.size) / 2).coerceAtLeast(0)
            else lead + (if (repeats > 1) (span.toLong() * k / (repeats - 1)).toInt() else 0)
        }

        // music gets quieter while the voice speaks (smooth, no clicks)
        val target = FloatArray(n) { 1f }
        for (s in starts) {
            val a = (s - OUT_RATE / 8).coerceAtLeast(0)
            val z = (s + v.size + OUT_RATE / 4).coerceAtMost(n)
            for (i in a until z) target[i] = 0.25f
        }
        val out = FloatArray(n)
        var duck = 1f
        val fadeIn = OUT_RATE / 20
        val fadeOut = (OUT_RATE * 1.2f).toInt()
        for (i in 0 until n) {
            duck += (target[i] - duck) * 0.002f
            var s = if (m.isNotEmpty()) m[i % m.size] * 0.6f * duck else 0f
            if (i < fadeIn) s *= i / fadeIn.toFloat()
            if (i > n - fadeOut) s *= (n - i) / fadeOut.toFloat()
            out[i] = s
        }
        for (s in starts) for (i in v.indices) { val j = s + i; if (j < n) out[j] += v[i] }

        var peak = 0f
        for (x in out) peak = Math.max(peak, Math.abs(x))
        val g = if (peak > 0.001f) 0.92f / peak else 1f
        return ShortArray(n) { (out[it] * g * 32767f).toInt().coerceIn(-32768, 32767).toShort() }
    }

    private fun writeWav(f: File, pcm: ShortArray, rate: Int) {
        val dataLen = pcm.size * 2
        val bb = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray(Charsets.US_ASCII)).putInt(36 + dataLen).put("WAVE".toByteArray(Charsets.US_ASCII))
        bb.put("fmt ".toByteArray(Charsets.US_ASCII)).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2)
            .putShort(2).putShort(16)
        bb.put("data".toByteArray(Charsets.US_ASCII)).putInt(dataLen)
        for (s in pcm) bb.putShort(s)
        f.writeBytes(bb.array())
    }
}

/** Keeps one text-to-speech engine open so the user can hear each voice (with pitch and speed) before making the ringtone. */
class VoicePreviewer(app: Context) {
    private var tts: TextToSpeech? = null
    var ready by mutableStateOf(false)

    init {
        tts = TextToSpeech(app) { st -> ready = st == TextToSpeech.SUCCESS }
    }

    /** Installed voices of one language (e.g. "en", "hi", "ur"), offline ones first. */
    fun voicesFor(lang: String): List<Voice> = try {
        (tts?.voices ?: emptySet<Voice>())
            .filter { it.locale.language == lang && !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            .sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.name }))
    } catch (_: Exception) {
        emptyList()
    }

    fun preview(text: String, locale: Locale, voice: Voice?, pitch: Float, rate: Float) {
        val t = tts ?: return
        try {
            t.stop()
            if (t.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) t.language = locale
            if (voice != null) t.voice = voice
            t.setPitch(pitch)
            t.setSpeechRate(rate)
            t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "mkprev")
        } catch (_: Exception) {}
    }

    fun stop() { try { tts?.stop() } catch (_: Exception) {} }

    fun shutdown() {
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        tts = null
    }
}

/** Opens the phone's share sheet (WhatsApp, Telegram, Bluetooth, Drive, ...) for a ringtone file made by the maker. */
fun shareRingtone(ctx: Context, fileUri: String) {
    try {
        val path = Uri.parse(fileUri).path ?: throw Exception("no file")
        val f = File(path)
        if (!f.exists()) throw Exception("missing")
        val u = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "audio/x-wav"
            putExtra(Intent.EXTRA_STREAM, u)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "Share ringtone").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(chooser)
    } catch (e: Exception) {
        toast(ctx, "Could not share this ringtone")
    }
}

private class VoiceLang(val label: String, val locale: Locale, val templates: List<String>)

private val VOICE_LANGS = listOf(
    VoiceLang(
        "English", Locale.ENGLISH,
        listOf(
            "Hello {name}, please pick up the phone",
            "{name}, you have an incoming call",
            "{name}, {name}, your phone is ringing",
            "Hey {name}, answer the call",
        )
    ),
    VoiceLang(
        "हिन्दी", Locale("hi", "IN"),
        listOf(
            "{name}, कृपया फ़ोन उठाइए",
            "हेलो {name}, आपकी कॉल आ रही है",
            "{name}, {name}, आपका फ़ोन बज रहा है",
        )
    ),
    VoiceLang(
        "اردو", Locale("ur", "PK"),
        listOf(
            "{name}، براہ کرم فون اٹھائیں",
            "ہیلو {name}، آپ کی کال آ رہی ہے",
            "{name}، {name}، آپ کا فون بج رہا ہے",
        )
    ),
)

/** Settings section: type a name, pick background music, press Create. The ringtone is added to "My ringtones". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NameRingtoneMaker() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var lang by rememberSaveable { mutableIntStateOf(0) }
    var message by rememberSaveable { mutableStateOf(VOICE_LANGS[0].templates[0]) }
    var seconds by rememberSaveable { mutableIntStateOf(20) }
    var repeats by rememberSaveable { mutableIntStateOf(2) }
    var builtIn by rememberSaveable { mutableStateOf("marimba_rise") }
    var fileUriText by rememberSaveable { mutableStateOf("") }
    var fileName by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var voiceName by rememberSaveable { mutableStateOf("") }
    var pitch by rememberSaveable { mutableStateOf(1.35f) }
    var rate by rememberSaveable { mutableStateOf(0.8f) }
    var vmenu by remember { mutableStateOf(false) }
    val previewer = remember { VoicePreviewer(ctx.applicationContext) }
    DisposableEffect(Unit) { onDispose { previewer.shutdown() } }
    val voices = remember(previewer.ready, lang) {
        if (previewer.ready) previewer.voicesFor(VOICE_LANGS[lang].locale.language) else emptyList()
    }
    val voiceLabel = voices.indexOfFirst { it.name == voiceName }.let { i ->
        if (i < 0) "Default voice" else "Voice ${i + 1}"
    }
    fun sampleText(): String = message.replace("{name}", name.trim().ifEmpty { "Ali" })
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var lastUri by remember { mutableStateOf("") }
    var playing by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { RingPreview.stop() } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            val nm = try {
                ctx.contentResolver.query(u, null, null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
                }
            } catch (_: Exception) { null }
            fileUriText = u.toString()
            fileName = nm ?: "Audio file"
            builtIn = ""
        }
    }

    val musicLabel = if (fileUriText.isNotEmpty()) "File: $fileName"
    else BundledRingtones.all.firstOrNull { it.key == builtIn }?.title ?: "Choose music"

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Make a ringtone that says a name over your music, like the name-ringtone websites. Works on the phone, no internet needed (needs the phone's text-to-speech voice for the language).",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = name, onValueChange = { if (it.length <= 40) name = it },
            label = { Text("Name to say (e.g. Ali)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
        )

        Text("Voice language", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VOICE_LANGS.forEachIndexed { i, l ->
                FilterChip(selected = lang == i, onClick = { lang = i; message = l.templates[0]; voiceName = "" }, label = { Text(l.label) })
            }
        }

        OutlinedTextField(
            value = message, onValueChange = { message = it },
            label = { Text("What the voice says ({name} = the name)") }, modifier = Modifier.fillMaxWidth()
        )
        VOICE_LANGS[lang].templates.forEach { t ->
            TextButton({ message = t }) { Text(t, fontSize = 12.sp, maxLines = 1) }
        }

        Text("Voice (listen first, then choose)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                OutlinedButton({ vmenu = true }) { Text(voiceLabel, maxLines = 1) }
                DropdownMenu(expanded = vmenu, onDismissRequest = { vmenu = false }) {
                    DropdownMenuItem(text = { Text("Default voice") }, onClick = {
                        voiceName = ""; vmenu = false
                        previewer.preview(sampleText(), VOICE_LANGS[lang].locale, null, pitch, rate)
                    })
                    voices.forEachIndexed { i, v ->
                        val tag = (if (v.isNetworkConnectionRequired) " (online)" else "") + "  " + v.locale.toLanguageTag()
                        DropdownMenuItem(text = { Text("Voice ${i + 1}$tag") }, onClick = {
                            voiceName = v.name; vmenu = false
                            previewer.preview(sampleText(), VOICE_LANGS[lang].locale, v, pitch, rate)
                        })
                    }
                }
            }
            OutlinedButton({
                previewer.preview(sampleText(), VOICE_LANGS[lang].locale, voices.firstOrNull { it.name == voiceName }, pitch, rate)
            }) { Text("Listen") }
            TextButton({ previewer.stop() }) { Text("Stop") }
        }
        if (voices.size > 1) Text(
            "Tap a voice in the list to hear it right away. Try several: ${voices.size} voices are installed for this language.",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        ) else Text(
            "Only one voice is installed for this language. More voices: phone Settings > Text-to-speech > Google engine > Install voice data.",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text("Girl-like (pitch): ${"%.2f".format(pitch)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(pitch, { pitch = it }, valueRange = 0.8f..2.0f, colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Gold))
        Text("Speed (lower = slower): ${"%.2f".format(rate)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(rate, { rate = it }, valueRange = 0.4f..1.2f, colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Gold))

        Text("Background music", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                OutlinedButton({ menu = true }) { Text(musicLabel, maxLines = 1) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    BundledRingtones.all.forEach { b ->
                        DropdownMenuItem(text = { Text(b.title) }, onClick = {
                            builtIn = b.key; fileUriText = ""; fileName = ""; menu = false
                        })
                    }
                }
            }
            OutlinedButton({ picker.launch(arrayOf("audio/*")) }) { Text("My music file") }
        }

        Text("Length", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(15, 20, 30).forEach { s ->
                FilterChip(selected = seconds == s, onClick = { seconds = s }, label = { Text("$s sec") })
            }
        }
        Text("Say the name", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 2, 3).forEach { r ->
                FilterChip(selected = repeats == r, onClick = { repeats = r }, label = { Text(if (r == 1) "1 time" else "$r times") })
            }
        }

        Spacer(Modifier.height(4.dp))
        Button(
            enabled = !busy && name.isNotBlank(),
            onClick = {
                busy = true
                status = "Starting…"
                scope.launch {
                    try {
                        val res = BundledRingtones.all.firstOrNull { it.key == builtIn }?.res
                        val uri = if (fileUriText.isNotEmpty()) Uri.parse(fileUriText) else null
                        val made = NameRingtoneEngine.create(
                            ctx, name.trim(), message, VOICE_LANGS[lang].locale, res, uri, seconds, repeats, voiceName, pitch, rate
                        ) { status = it }
                        val label = name.trim() + " (name ringtone)"
                        Store.addCustomRing(made, label)
                        Store.setRingtone(made, label)
                        lastUri = made
                        toast(ctx, "Ringtone made and selected: $label")
                    } catch (e: Exception) {
                        toast(ctx, e.message ?: "Could not make the ringtone")
                    }
                    busy = false
                    status = ""
                }
            }
        ) { Text(if (busy) "Please wait…" else "Create ringtone") }
        if (status.isNotEmpty()) Text(status, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (lastUri.isNotEmpty()) {
            TextButton({
                if (playing) { RingPreview.stop(); playing = false }
                else { playing = true; RingPreview.playUri(ctx, Uri.parse(lastUri)) { playing = false } }
            }) { Text(if (playing) "Stop" else "Play the new ringtone") }
            OutlinedButton({ shareRingtone(ctx, lastUri) }) { Text("Share (WhatsApp, other apps)") }
            Text(
                "It is in Call ringtone > My ringtones, and already selected.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

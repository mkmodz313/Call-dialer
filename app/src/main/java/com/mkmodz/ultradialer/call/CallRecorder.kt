package com.mkmodz.ultradialer.call

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.media.MediaRecorder
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import com.mkmodz.ultradialer.util.hasPerm
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Records a call into  Music / MKMODZ Voice Record  (the folder is created automatically on first recording).
 *
 * Android only lets ordinary apps record from the microphone. It first tries the call stream, and if the phone
 * blocks that it records from the microphone: your own voice is always captured, and the other person is captured
 * when the speaker is on (phone makers decide how much of the earpiece sound the microphone can hear).
 */
object CallRecorder {
    const val FOLDER = "MKMODZ Voice Record"

    val active = MutableStateFlow(false)

    private var rec: MediaRecorder? = null
    private var pfd: ParcelFileDescriptor? = null
    private var uri: Uri? = null
    private var file: File? = null
    private var owner: Any? = null

    fun neededPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT < 29)
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        else arrayOf(Manifest.permission.RECORD_AUDIO)

    fun hasPermissions(ctx: Context) = neededPermissions().all { hasPerm(ctx, it) }

    fun isRecording(who: Any) = active.value && owner === who

    @Synchronized
    @Suppress("DEPRECATION")
    fun start(ctx: Context, who: Any, label: String): Boolean {
        if (active.value) return true
        val app = ctx.applicationContext
        if (!hasPermissions(app)) return false
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safe = label.replace(Regex("[^\\p{L}\\p{N}+]+"), "_").trim('_').take(40).ifEmpty { "Unknown" }
        val name = "${safe}_$stamp.m4a"

        for (src in intArrayOf(MediaRecorder.AudioSource.VOICE_CALL, MediaRecorder.AudioSource.MIC)) {
            var r: MediaRecorder? = null
            try {
                openTarget(app, name)
                r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(app) else MediaRecorder()
                r.setAudioSource(src)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioChannels(1)
                r.setAudioSamplingRate(44100)
                r.setAudioEncodingBitRate(96000)
                r.setOutputFile(pfd!!.fileDescriptor)
                r.prepare()
                r.start()
                rec = r
                owner = who
                active.value = true
                return true
            } catch (_: Throwable) {
                try { r?.release() } catch (_: Throwable) {}
                discardTarget(app)
            }
        }
        return false
    }

    @Synchronized
    fun stop(ctx: Context) {
        val r = rec ?: return
        val app = ctx.applicationContext
        var ok = true
        try { r.stop() } catch (_: Throwable) { ok = false }
        try { r.release() } catch (_: Throwable) {}
        rec = null
        owner = null
        active.value = false
        if (ok) finishTarget(app) else discardTarget(app)
    }

    // ---- where the file goes ----
    private fun openTarget(app: Context, name: String) {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/" + FOLDER)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val u = app.contentResolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IllegalStateException("insert failed")
            uri = u
            pfd = app.contentResolver.openFileDescriptor(u, "w") ?: throw IllegalStateException("open failed")
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), FOLDER)
            dir.mkdirs()
            val f = File(dir, name)
            file = f
            pfd = ParcelFileDescriptor.open(
                f, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE
            )
        }
    }

    private fun finishTarget(app: Context) {
        try { pfd?.close() } catch (_: Throwable) {}
        pfd = null
        val u = uri
        val f = file
        if (u != null) {
            try {
                app.contentResolver.update(u, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (_: Throwable) {}
        } else if (f != null) {
            MediaScannerConnection.scanFile(app, arrayOf(f.path), arrayOf("audio/mp4"), null)
        }
        uri = null
        file = null
    }

    private fun discardTarget(app: Context) {
        try { pfd?.close() } catch (_: Throwable) {}
        pfd = null
        try { uri?.let { app.contentResolver.delete(it, null, null) } } catch (_: Throwable) {}
        try { file?.delete() } catch (_: Throwable) {}
        uri = null
        file = null
    }
}

package com.mkmodz.ultradialer.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.mkmodz.ultradialer.util.norm
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.UUID

/** Background definition for a call screen. Stored locally as a pipe-delimited string. */
data class Bg(
    val video: Boolean,
    val path: String,
    val blur: Float = 0f,
    val bright: Float = 0.65f,
    val zoom: Float = 1f,
    val ox: Float = 0f,
    val oy: Float = 0f,
) {
    fun enc() = listOf(if (video) "v" else "i", blur, bright, zoom, ox, oy, path).joinToString("|")

    companion object {
        fun dec(s: String?): Bg? {
            if (s == null) return null
            val p = s.split("|", limit = 7)
            if (p.size < 7) return null
            return Bg(
                p[0] == "v", p[6],
                p[1].toFloatOrNull() ?: 0f, p[2].toFloatOrNull() ?: 0.65f,
                p[3].toFloatOrNull() ?: 1f, p[4].toFloatOrNull() ?: 0f, p[5].toFloatOrNull() ?: 0f,
            )
        }
    }
}

/** All persistent app data. Private SharedPreferences + app-private files; nothing leaves the device. */
object Store {
    private var sp: SharedPreferences? = null
    private lateinit var app: Context

    val blocked = MutableStateFlow<Set<String>>(emptySet())
    val favorites = MutableStateFlow<Set<String>>(emptySet())
    val theme = MutableStateFlow("dark")
    val animations = MutableStateFlow(true)
    val blockUnknown = MutableStateFlow(false)
    val defaultSim = MutableStateFlow("auto")
    val bgVersion = MutableStateFlow(0)
    /** Bumped whenever the default caller picture (the one shown on the call screen for contacts without a photo) changes. */
    val callAvatarVersion = MutableStateFlow(0)
    /** Heart ring style around the caller picture on the call screen (0 until RingStyles.count). */
    val ringStyle = MutableStateFlow(0)

    /** "" = system default ringtone, "silent" = no sound, otherwise a content:// or file:// uri. */
    val ringtone = MutableStateFlow("")
    val ringtoneName = MutableStateFlow("System default")
    val recordCalls = MutableStateFlow(false)
    /** Dial-pad key tones. Off by default: playing a tone per key press is what slows fast typing. */
    val keySounds = MutableStateFlow(false)
    val keyVibrate = MutableStateFlow(false)
    /** Screen goes dark while the phone is at the ear during a call (proximity sensor). */
    val proximityOff = MutableStateFlow(true)

    /** Ringtones the user added (own audio files, or picked from the phone's list); shown in Settings with the built-in ones. */
    data class CustomRing(val uri: String, val name: String)
    val customRings = MutableStateFlow<List<CustomRing>>(emptyList())

    @Synchronized
    fun init(c: Context) {
        if (sp != null) return
        app = c.applicationContext
        val s = app.getSharedPreferences("mkmodz", Context.MODE_PRIVATE)
        sp = s
        blocked.value = s.getStringSet("blocked", emptySet())!!.toSet()
        favorites.value = s.getStringSet("favorites", emptySet())!!.toSet()
        theme.value = s.getString("theme", "dark") ?: "dark"
        animations.value = s.getBoolean("anim", true)
        blockUnknown.value = s.getBoolean("blockUnknown", false)
        defaultSim.value = s.getString("simPref", "auto") ?: "auto"
        ringtone.value = s.getString("ringtone", "") ?: ""
        ringtoneName.value = s.getString("ringtoneName", "System default") ?: "System default"
        recordCalls.value = s.getBoolean("recordCalls", false)
        keySounds.value = s.getBoolean("keySounds", false)
        keyVibrate.value = s.getBoolean("keyVibrate", false)
        proximityOff.value = s.getBoolean("proximityOff", true)
        ringStyle.value = s.getInt("ringStyle", 0).coerceIn(0, com.mkmodz.ultradialer.ui.RingStyles.count - 1)
        customRings.value = try {
            val a = org.json.JSONArray(s.getString("customRings", "[]"))
            (0 until a.length()).map { val o = a.getJSONObject(it); CustomRing(o.getString("u"), o.getString("n")) }
        } catch (_: Exception) { emptyList() }
        // a custom file chosen in an older version is not in the list yet: add it
        val cur = ringtone.value
        if (cur.startsWith("file:") && customRings.value.none { it.uri == cur } && java.io.File(Uri.parse(cur).path ?: "").exists())
            addCustomRing(cur, ringtoneName.value)
    }

    private fun saveCustomRings() {
        val a = org.json.JSONArray()
        customRings.value.forEach { a.put(org.json.JSONObject().put("u", it.uri).put("n", it.name)) }
        p().edit().putString("customRings", a.toString()).apply()
    }

    fun addCustomRing(uri: String, name: String) {
        customRings.value = customRings.value.filter { it.uri != uri } + CustomRing(uri, name)
        saveCustomRings()
    }

    fun removeCustomRing(uri: String) {
        if (uri.startsWith("file:")) try { java.io.File(Uri.parse(uri).path ?: "").delete() } catch (_: Exception) {}
        customRings.value = customRings.value.filter { it.uri != uri }
        saveCustomRings()
        if (ringtone.value == uri) setRingtone("", "System default")
    }

    private fun p() = sp!!

    fun context(): Context? = if (sp != null) app else null

    // ---- blocking ----
    fun isBlocked(n: String): Boolean {
        val k = norm(n)
        return k.isNotEmpty() && blocked.value.any { norm(it) == k }
    }

    fun addBlocked(n: String) {
        val t = n.trim()
        if (t.isEmpty() || isBlocked(t)) return
        blocked.value = blocked.value + t
        p().edit().putStringSet("blocked", blocked.value).apply()
    }

    fun removeBlocked(n: String) {
        val k = norm(n)
        blocked.value = blocked.value.filterNot { it == n || (k.isNotEmpty() && norm(it) == k) }.toSet()
        p().edit().putStringSet("blocked", blocked.value).apply()
    }

    fun setBlockUnknown(b: Boolean) {
        blockUnknown.value = b
        p().edit().putBoolean("blockUnknown", b).apply()
    }

    // ---- favourites ----
    fun isFav(id: Long) = favorites.value.contains(id.toString())

    fun toggleFav(id: Long) {
        val s = id.toString()
        favorites.value = if (favorites.value.contains(s)) favorites.value - s else favorites.value + s
        p().edit().putStringSet("favorites", favorites.value).apply()
    }

    // ---- settings ----
    fun setTheme(t: String) { theme.value = t; p().edit().putString("theme", t).apply() }
    fun setAnimations(b: Boolean) { animations.value = b; p().edit().putBoolean("anim", b).apply() }
    fun setDefaultSim(id: String) { defaultSim.value = id; p().edit().putString("simPref", id).apply() }

    fun setRingtone(uri: String, name: String) {
        ringtone.value = uri
        ringtoneName.value = name
        p().edit().putString("ringtone", uri).putString("ringtoneName", name).apply()
    }

    fun setRingStyle(i: Int) { ringStyle.value = i; p().edit().putInt("ringStyle", i).apply() }

    fun setKeyVibrate(b: Boolean) { keyVibrate.value = b; p().edit().putBoolean("keyVibrate", b).apply() }

    fun setProximityOff(b: Boolean) { proximityOff.value = b; p().edit().putBoolean("proximityOff", b).apply() }

    fun setKeySounds(b: Boolean) { keySounds.value = b; p().edit().putBoolean("keySounds", b).apply() }

    fun setRecordCalls(b: Boolean) { recordCalls.value = b; p().edit().putBoolean("recordCalls", b).apply() }

    /** Copies a picked audio file into private storage and returns its file:// uri (old custom file is removed). */
    fun importRingtone(uri: Uri): String? {
        val dir = File(app.filesDir, "ringtone").apply { mkdirs() }
        val f = File(dir, "ring_" + System.currentTimeMillis() + ".dat")
        return try {
            val input = app.contentResolver.openInputStream(uri) ?: return null
            input.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            Uri.fromFile(f).toString()
        } catch (e: Exception) {
            f.delete()
            null
        }
    }

    // ---- backgrounds ----
    private fun key(dir: String, scope: String) = "bg_${dir}_$scope"

    /** Exact scope only (no fallback). scope = "global" or a normalised number. */
    fun getScoped(dir: String, scope: String): Bg? {
        val bg = Bg.dec(sp?.getString(key(dir, scope), null)) ?: return null
        return if (File(bg.path).exists()) bg else null
    }

    /** Background for a call: contact-specific first, then global. */
    fun getBg(dir: String, number: String?): Bg? {
        val n = number?.let { norm(it) }
        if (!n.isNullOrEmpty()) getScoped(dir, n)?.let { return it }
        getScoped(dir, "global")?.let { return it }
        // nothing set for this direction: reuse the other one so a background always shows
        val other = if (dir == "in") "out" else "in"
        return getScoped(other, "global")
    }

    fun setBg(dir: String, scope: String, bg: Bg?) {
        val s = p()
        val old = Bg.dec(s.getString(key(dir, scope), null))
        if (bg == null) s.edit().remove(key(dir, scope)).apply()
        else s.edit().putString(key(dir, scope), bg.enc()).apply()
        if (old != null && old.path != bg?.path) gc(old.path)
        bgVersion.value++
    }

    private fun gc(path: String) {
        val used = p().all.values.any { it is String && it.endsWith("|$path") }
        if (!used) File(path).delete()
    }

    fun clearAllBackgrounds() {
        val s = p()
        val e = s.edit()
        s.all.keys.filter { it.startsWith("bg_") }.forEach { e.remove(it) }
        e.apply()
        File(app.filesDir, "bg").listFiles()?.forEach { it.delete() }
        bgVersion.value++
    }

    // ---- default caller picture (call screen, contacts that have no photo) ----
    private fun callAvatarFile() = File(File(app.filesDir, "callavatar"), "default.jpg")

    /** Path of the picture the user chose, or null while the built-in one is used. */
    fun callAvatarPath(): String? {
        if (sp == null) return null
        val f = callAvatarFile()
        return if (f.exists()) f.path else null
    }

    /** Copies the picked picture (scaled down to at most 768px, rotation applied) into private storage. */
    fun setCallAvatar(uri: Uri): Boolean {
        return try {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            (app.contentResolver.openInputStream(uri) ?: return false).use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 768 && bounds.outHeight / (sample * 2) >= 768) sample *= 2
            val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = (app.contentResolver.openInputStream(uri) ?: return false).use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }
                ?: return false
            val rot = try {
                app.contentResolver.openInputStream(uri)?.use {
                    when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (_: Exception) { 0f }
            if (rot != 0f) {
                val m = android.graphics.Matrix().apply { postRotate(rot) }
                bmp = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
            val f = callAvatarFile()
            f.parentFile?.mkdirs()
            f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
            callAvatarVersion.value++
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Stores an already cropped picture (768px square) as the default call picture. */
    fun setCallAvatarBitmap(bmp: android.graphics.Bitmap): Boolean = try {
        val f = callAvatarFile()
        f.parentFile?.mkdirs()
        f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
        callAvatarVersion.value++
        true
    } catch (e: Exception) { false }

    fun clearCallAvatar() {
        try { callAvatarFile().delete() } catch (_: Exception) {}
        callAvatarVersion.value++
    }

    /** Saves an already cropped background picture into app-private storage and returns its path. */
    fun saveBgBitmap(bmp: android.graphics.Bitmap): String? {
        val dir = File(app.filesDir, "bg").apply { mkdirs() }
        val f = File(dir, UUID.randomUUID().toString() + ".jpg")
        return try {
            f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 94, it) }
            f.path
        } catch (e: Exception) { f.delete(); null }
    }

    /** Copies picked media into app-private storage so it keeps working after the picker grant ends. */
    fun importMedia(uri: Uri, video: Boolean): String? {
        val dir = File(app.filesDir, "bg").apply { mkdirs() }
        val f = File(dir, UUID.randomUUID().toString() + if (video) ".mp4" else ".jpg")
        return try {
            val input = app.contentResolver.openInputStream(uri) ?: return null
            input.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            f.path
        } catch (e: Exception) {
            f.delete()
            null
        }
    }
}

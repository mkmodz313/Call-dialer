package com.mkmodz.ultradialer.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The user's own picture frame for the call screen. The picked picture is cut out automatically: a transparent PNG is used
 * as it is, and a picture on a plain black or white background gets that background (and the opening in the middle) made
 * transparent. It is then centred on the opening and stored as one square PNG; the size of the opening is remembered so the
 * caller's photo can be fitted into it.
 */
object CustomFrame {
    val version = MutableStateFlow(0)

    private fun dir(): File? = Store.context()?.let { File(it.filesDir, "callframe") }

    fun path(): String? {
        val f = File(dir() ?: return null, "custom.png")
        return if (f.exists()) f.path else null
    }

    /** Diameter of the opening as a fraction of the frame square. */
    fun hole(): Float =
        Store.context()?.getSharedPreferences("mkmodz", Context.MODE_PRIVATE)?.getFloat("customFrameHole", 0.55f) ?: 0.55f

    fun clear() {
        try { File(dir() ?: return, "custom.png").delete() } catch (_: Exception) {}
        version.value++
    }

    fun import(uri: Uri): Boolean {
        val ctx = Store.context() ?: return false
        return try {
            val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, b) }
            var sample = 1
            while (max(b.outWidth, b.outHeight) / sample > 1100) sample *= 2
            val o = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val src = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) } ?: return false
            val w = src.width
            val h = src.height
            if (w < 16 || h < 16) return false
            val px = IntArray(w * h)
            src.getPixels(px, 0, w, 0, 0, w, h)

            fun mx(c: Int) = max((c shr 16) and 255, max((c shr 8) and 255, c and 255))
            fun mn(c: Int) = min((c shr 16) and 255, min((c shr 8) and 255, c and 255))
            val corners = intArrayOf(px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1])
            // 0 = already transparent, 1 = black background, 2 = white background, -1 = unknown (used as it is)
            val mode = when {
                corners.any { (it ushr 24) < 40 } -> 0
                corners.all { mx(it) <= 45 } -> 1
                corners.all { mn(it) >= 225 } -> 2
                else -> -1
            }
            val emptyArr = BooleanArray(w * h) {
                val c = px[it]
                when (mode) {
                    0 -> (c ushr 24) < 40
                    1 -> (c ushr 24) < 40 || mx(c) <= 30
                    2 -> (c ushr 24) < 40 || mn(c) >= 240
                    else -> false
                }
            }

            fun flood(starts: List<Int>): BooleanArray {
                val seen = BooleanArray(w * h)
                val q = IntArray(w * h)
                var qh = 0
                var qt = 0
                for (s in starts) if (emptyArr[s] && !seen[s]) { seen[s] = true; q[qt++] = s }
                while (qh < qt) {
                    val p = q[qh++]
                    val x = p % w
                    val y = p / w
                    if (x > 0 && emptyArr[p - 1] && !seen[p - 1]) { seen[p - 1] = true; q[qt++] = p - 1 }
                    if (x < w - 1 && emptyArr[p + 1] && !seen[p + 1]) { seen[p + 1] = true; q[qt++] = p + 1 }
                    if (y > 0 && emptyArr[p - w] && !seen[p - w]) { seen[p - w] = true; q[qt++] = p - w }
                    if (y < h - 1 && emptyArr[p + w] && !seen[p + w]) { seen[p + w] = true; q[qt++] = p + w }
                }
                return seen
            }

            val border = ArrayList<Int>()
            for (x in 0 until w) { border.add(x); border.add((h - 1) * w + x) }
            for (y in 0 until h) { border.add(y * w); border.add(y * w + w - 1) }
            val outer = flood(border)

            // the opening: an empty area around the middle that is not the outside
            val cx0 = w / 2
            val cy0 = h / 2
            var seed = -1
            if (emptyArr[cy0 * w + cx0]) seed = cy0 * w + cx0
            else {
                var r = 2
                while (seed < 0 && r < min(w, h) / 3) {
                    for (k in 0 until 16) {
                        val a = k * 2 * PI / 16
                        val x = (cx0 + r * cos(a)).toInt()
                        val y = (cy0 + r * sin(a)).toInt()
                        if (x in 0 until w && y in 0 until h && emptyArr[y * w + x]) { seed = y * w + x; break }
                    }
                    r += 2
                }
            }
            var hole: BooleanArray? = null
            var hcx = w / 2f
            var hcy = h / 2f
            var req = min(w, h) * 0.27f
            if (seed >= 0 && !outer[seed]) {
                hole = flood(listOf(seed))
                var n = 0
                var sx = 0.0
                var sy = 0.0
                for (i in hole.indices) if (hole[i]) { n++; sx += i % w; sy += i / w }
                if (n > 0) { hcx = (sx / n).toFloat(); hcy = (sy / n).toFloat(); req = sqrt(n / PI.toFloat()) }
            } else if (mode >= 0) {
                // the opening is not closed (for example loose butterflies): use the largest circle that fits around the middle
                var best = Float.MAX_VALUE
                for (k in 0 until 72) {
                    val a = k * 2 * PI / 72
                    var d = 1f
                    val lim = min(w, h) / 2f
                    while (d < lim) {
                        val x = (cx0 + d * cos(a)).toInt()
                        val y = (cy0 + d * sin(a)).toInt()
                        if (x !in 0 until w || y !in 0 until h || !emptyArr[y * w + x]) break
                        d += 1f
                    }
                    best = min(best, d)
                }
                if (best > 8f && best < Float.MAX_VALUE) req = best
            }

            val holeF: BooleanArray? = hole
            val out = IntArray(w * h)
            var half = 0f
            for (i in px.indices) {
                val x = i % w
                val y = i / w
                val removed = outer[i] || (holeF != null && holeF[i])
                if (removed) { out[i] = 0; continue }
                var c = px[i]
                if (mode == 1 || mode == 2) {
                    // soften the edge next to a removed area, so no dark or white fringe is left
                    val near = (x > 0 && (outer[i - 1] || (holeF != null && holeF[i - 1]))) ||
                        (x < w - 1 && (outer[i + 1] || (holeF != null && holeF[i + 1]))) ||
                        (y > 0 && (outer[i - w] || (holeF != null && holeF[i - w]))) ||
                        (y < h - 1 && (outer[i + w] || (holeF != null && holeF[i + w])))
                    if (near) {
                        val a = if (mode == 1) min(1f, mx(c) / 110f) else min(1f, (255 - mn(c)) / 110f)
                        val aa = max(a, 0.02f)
                        fun ch(v: Int) = (if (mode == 1) v / aa else (v - (1f - aa) * 255f) / aa).coerceIn(0f, 255f).toInt()
                        c = ((aa * 255).toInt() shl 24) or (ch((c shr 16) and 255) shl 16) or (ch((c shr 8) and 255) shl 8) or ch(c and 255)
                    }
                }
                out[i] = c
                if ((c ushr 24) > 30) half = max(half, max(abs(x - hcx), abs(y - hcy)))
            }
            val halfI = ceil(half).toInt() + 2
            if (halfI < 8 || req < 4f) return false

            val tmp = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
            val sq = Bitmap.createBitmap(2 * halfI, 2 * halfI, Bitmap.Config.ARGB_8888)
            Canvas(sq).drawBitmap(tmp, halfI - hcx, halfI - hcy, null)
            val side = min(768, 2 * halfI)
            val fin = if (side == sq.width) sq else Bitmap.createScaledBitmap(sq, side, side, true)

            val d = dir() ?: return false
            d.mkdirs()
            File(d, "custom.png").outputStream().use { fin.compress(Bitmap.CompressFormat.PNG, 100, it) }
            ctx.getSharedPreferences("mkmodz", Context.MODE_PRIVATE).edit()
                .putFloat("customFrameHole", (req / halfI).coerceIn(0.3f, 0.85f)).apply()
            version.value++
            true
        } catch (e: Throwable) {
            false
        }
    }
}

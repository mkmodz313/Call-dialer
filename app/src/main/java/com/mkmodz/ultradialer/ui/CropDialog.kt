package com.mkmodz.ultradialer.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

private fun decodeForCrop(ctx: Context, uri: Uri): Bitmap? = try {
    val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, b) }
    var sample = 1
    while (b.outWidth / (sample * 2) >= 1600 && b.outHeight / (sample * 2) >= 1600) sample *= 2
    var bmp = ctx.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    }
    val rot = try {
        ctx.contentResolver.openInputStream(uri)?.use {
            when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
    } catch (_: Exception) { 0f }
    if (bmp != null && rot != 0f) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot) }, true)
    bmp
} catch (_: Throwable) { null }

/**
 * Full-screen crop: drag to move, pinch to zoom. [aspect] is width / height of the result (1 = square). With [circle]
 * the area outside a circle is dimmed (caller picture); otherwise the whole frame is the result (call background).
 * The result bitmap is always [outW] pixels wide, so every picture ends up the same size on the call screen.
 */
@Composable
fun CropDialog(
    uri: Uri, onCancel: () -> Unit, onDone: (Bitmap) -> Unit,
    aspect: Float = 1f, circle: Boolean = true, outW: Int = 768, title: String = "Crop picture"
) {
    val ctx = LocalContext.current
    var src by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(uri) { mutableStateOf(false) }
    LaunchedEffect(uri) {
        val b = withContext(Dispatchers.IO) { decodeForCrop(ctx, uri) }
        if (b == null) failed = true else src = b
    }
    var zoom by remember(uri) { mutableFloatStateOf(1f) }
    var off by remember(uri) { mutableStateOf(Offset.Zero) }
    var viewW by remember { mutableFloatStateOf(0f) }
    var viewH by remember { mutableFloatStateOf(0f) }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, color = Gold, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Text("Drag to move, pinch to zoom", color = Color.White.copy(0.7f), fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val bmp = src
                if (bmp == null) {
                    Text(if (failed) "Could not read that file" else "Loading…", color = Color.White)
                } else {
                    // largest frame of the wanted shape that fits on the screen
                    val fitW = if (maxWidth / maxHeight < aspect) maxWidth else maxHeight * aspect
                    val fitH = fitW / aspect
                    val img = remember(bmp) { bmp.asImageBitmap() }
                    fun coverScale(vw: Float, vh: Float, z: Float) = maxOf(vw / bmp.width, vh / bmp.height) * z
                    fun clamp(o: Offset, z: Float, vw: Float, vh: Float): Offset {
                        val sc = coverScale(vw, vh, z)
                        val mx = ((bmp.width * sc - vw) / 2f).coerceAtLeast(0f)
                        val my = ((bmp.height * sc - vh) / 2f).coerceAtLeast(0f)
                        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
                    }
                    Canvas(
                        Modifier.size(fitW, fitH).pointerInput(bmp) {
                            detectTransformGestures { _, pan, z, _ ->
                                zoom = (zoom * z).coerceIn(1f, 6f)
                                off = clamp(off + pan, zoom, size.width.toFloat(), size.height.toFloat())
                            }
                        }
                    ) {
                        val vw = size.width
                        val vh = size.height
                        viewW = vw
                        viewH = vh
                        val sc = coverScale(vw, vh, zoom)
                        val o = clamp(off, zoom, vw, vh)
                        val dw = bmp.width * sc
                        val dh = bmp.height * sc
                        drawImage(
                            img,
                            dstOffset = IntOffset(((vw - dw) / 2f + o.x).roundToInt(), ((vh - dh) / 2f + o.y).roundToInt()),
                            dstSize = IntSize(dw.roundToInt(), dh.roundToInt())
                        )
                        if (circle) {
                            val rad = min(vw, vh) / 2f
                            val hole = Path().apply {
                                fillType = PathFillType.EvenOdd
                                addRect(Rect(0f, 0f, vw, vh))
                                addOval(Rect(Offset(vw / 2f, vh / 2f), rad))
                            }
                            drawPath(hole, Color.Black.copy(alpha = 0.62f))
                            drawCircle(Color.White.copy(alpha = 0.85f), rad, Offset(vw / 2f, vh / 2f), style = Stroke(1.5.dp.toPx()))
                        } else {
                            drawRect(Color.White.copy(alpha = 0.85f), style = Stroke(2.dp.toPx()))
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onCancel, Modifier.weight(1f)) { Text("Cancel") }
                Button(
                    onClick = {
                        val bmp = src ?: return@Button
                        val vw = viewW
                        val vh = viewH
                        if (vw <= 0f || vh <= 0f) return@Button
                        val sc = maxOf(vw / bmp.width, vh / bmp.height) * zoom
                        val mx = ((bmp.width * sc - vw) / 2f).coerceAtLeast(0f)
                        val my = ((bmp.height * sc - vh) / 2f).coerceAtLeast(0f)
                        val ox = off.x.coerceIn(-mx, mx)
                        val oy = off.y.coerceIn(-my, my)
                        // the visible frame in the picture's own pixels
                        val left = ((bmp.width * sc - vw) / 2f - ox) / sc
                        val top = ((bmp.height * sc - vh) / 2f - oy) / sc
                        val l = left.coerceIn(0f, (bmp.width - 1).toFloat()).toInt()
                        val t = top.coerceIn(0f, (bmp.height - 1).toFloat()).toInt()
                        val w = (vw / sc).toInt().coerceIn(1, bmp.width - l)
                        val h = (vh / sc).toInt().coerceIn(1, bmp.height - t)
                        val cut = Bitmap.createBitmap(bmp, l, t, w, h)
                        val outH = (outW / aspect).roundToInt()
                        onDone(if (w == outW && h == outH) cut else Bitmap.createScaledBitmap(cut, outW, outH, true))
                    },
                    modifier = Modifier.weight(1f),
                    enabled = src != null
                ) { Text("Use picture") }
            }
        }
    }
}

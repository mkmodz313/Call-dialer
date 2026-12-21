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
 * Full-screen crop for the caller picture: drag to move, pinch to zoom, and the circle shows exactly what the call
 * screen will show. The result is always a 768px square, so every picture ends up the same size on the call screen.
 */
@Composable
fun CropDialog(uri: Uri, onCancel: () -> Unit, onDone: (Bitmap) -> Unit) {
    val ctx = LocalContext.current
    var src by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(uri) { mutableStateOf(false) }
    LaunchedEffect(uri) {
        val b = withContext(Dispatchers.IO) { decodeForCrop(ctx, uri) }
        if (b == null) failed = true else src = b
    }
    var zoom by remember(uri) { mutableFloatStateOf(1f) }
    var off by remember(uri) { mutableStateOf(Offset.Zero) }
    var viewPx by remember { mutableFloatStateOf(0f) }
    val cropFrac = 0.92f

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Crop picture", color = Gold, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Text("Drag to move, pinch to zoom", color = Color.White.copy(0.7f), fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val side = if (maxWidth < maxHeight) maxWidth else maxHeight
                val bmp = src
                if (bmp == null) {
                    Text(if (failed) "Could not read that file" else "Loading…", color = Color.White)
                } else {
                    val img = remember(bmp) { bmp.asImageBitmap() }
                    fun clamp(o: Offset, z: Float, v: Float): Offset {
                        val s = v / min(bmp.width, bmp.height) * z
                        val mx = ((bmp.width * s - v) / 2f).coerceAtLeast(0f)
                        val my = ((bmp.height * s - v) / 2f).coerceAtLeast(0f)
                        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
                    }
                    Canvas(
                        Modifier.size(side).pointerInput(bmp) {
                            detectTransformGestures { _, pan, z, _ ->
                                val v = size.width.toFloat()
                                zoom = (zoom * z).coerceIn(1f, 6f)
                                off = clamp(off + pan, zoom, v)
                            }
                        }
                    ) {
                        val v = size.width
                        viewPx = v
                        val s = v / min(bmp.width, bmp.height) * zoom
                        val o = clamp(off, zoom, v)
                        val dw = bmp.width * s
                        val dh = bmp.height * s
                        drawImage(
                            img,
                            dstOffset = IntOffset(((v - dw) / 2f + o.x).roundToInt(), ((v - dh) / 2f + o.y).roundToInt()),
                            dstSize = IntSize(dw.roundToInt(), dh.roundToInt())
                        )
                        val rad = v / 2f * cropFrac
                        val hole = Path().apply {
                            fillType = PathFillType.EvenOdd
                            addRect(Rect(0f, 0f, v, v))
                            addOval(Rect(Offset(v / 2f, v / 2f), rad))
                        }
                        drawPath(hole, Color.Black.copy(alpha = 0.62f))
                        drawCircle(Color.White.copy(alpha = 0.85f), rad, Offset(v / 2f, v / 2f), style = Stroke(1.5.dp.toPx()))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onCancel, Modifier.weight(1f)) { Text("Cancel") }
                Button(
                    onClick = {
                        val bmp = src ?: return@Button
                        val v = viewPx
                        if (v <= 0f) return@Button
                        val s = v / min(bmp.width, bmp.height) * zoom
                        val sx = bmp.width * s
                        val sy = bmp.height * s
                        val mx = ((sx - v) / 2f).coerceAtLeast(0f)
                        val my = ((sy - v) / 2f).coerceAtLeast(0f)
                        val ox = off.x.coerceIn(-mx, mx)
                        val oy = off.y.coerceIn(-my, my)
                        val c = v * cropFrac
                        // the crop square in the picture's own pixels
                        val left = ((v - c) / 2f - ((v - sx) / 2f + ox)) / s
                        val top = ((v - c) / 2f - ((v - sy) / 2f + oy)) / s
                        val sideSrc = c / s
                        val l = left.coerceIn(0f, (bmp.width - 1).toFloat()).toInt()
                        val t = top.coerceIn(0f, (bmp.height - 1).toFloat()).toInt()
                        val w = min(sideSrc.toInt().coerceAtLeast(1), min(bmp.width - l, bmp.height - t))
                        val cut = Bitmap.createBitmap(bmp, l, t, w, w)
                        onDone(if (w == 768) cut else Bitmap.createScaledBitmap(cut, 768, 768, true))
                    },
                    modifier = Modifier.weight(1f),
                    enabled = src != null
                ) { Text("Use picture") }
            }
        }
    }
}

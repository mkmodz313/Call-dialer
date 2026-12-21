package com.mkmodz.ultradialer.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.mkmodz.ultradialer.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalDensity
import com.mkmodz.ultradialer.data.Bg
import com.mkmodz.ultradialer.data.Contact
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.util.Dialer
import com.mkmodz.ultradialer.util.hasPerm
import com.mkmodz.ultradialer.util.toast
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun Backdrop(content: @Composable BoxScope.() -> Unit) {
    val dark = isDark()
    val homeCtx = LocalContext.current
    val homeBg = remember { HomeBgCache.get(homeCtx) }
    // Without this, text has no content colour and shows BLACK on the dark background.
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Home background picture (res/drawable-nodpi/bg_home.jpg) with a scrim so text stays readable.
            Image(
                bitmap = homeBg,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        if (dark) Brush.verticalGradient(
                            listOf(Color.Black.copy(0.50f), Color.Black.copy(0.34f), Color.Black.copy(0.58f))
                        ) else Brush.verticalGradient(
                            listOf(Color.White.copy(0.88f), Color.White.copy(0.84f), Color.White.copy(0.90f))
                        )
                    )
            )
            content()
        }
    }
}

private val AvatarBrush = Brush.linearGradient(listOf(Gold, Color(0xFF8A6D12)))

/** The bundled default picture, decoded once at a small size (list rows were re-decoding a 512px JPEG each). */
object AvatarCache {
    @Volatile private var bmp: ImageBitmap? = null

    fun get(ctx: android.content.Context): ImageBitmap = bmp ?: synchronized(this) {
        bmp ?: run {
            val o = android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }
            val b = android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.avatar_default, o)
            b.asImageBitmap().also { bmp = it }
        }
    }
}

/** The user's own default caller picture for the call screen (see Call Background Studio); null = use the built-in one. */
object CallAvatarCache {
    private var ver = -1
    private var bmp: ImageBitmap? = null

    @Synchronized
    fun get(version: Int): ImageBitmap? {
        if (ver != version) {
            ver = version
            bmp = try {
                Store.callAvatarPath()?.let { android.graphics.BitmapFactory.decodeFile(it)?.asImageBitmap() }
            } catch (_: Throwable) { null }
        }
        return bmp
    }
}

/** The big home / call picture, decoded once for the whole app (every Backdrop used to decode it again on the main thread). */
object HomeBgCache {
    @Volatile private var bmp: ImageBitmap? = null

    fun get(ctx: android.content.Context): ImageBitmap = bmp ?: synchronized(this) {
        bmp ?: android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.bg_home)
            .asImageBitmap().also { bmp = it }
    }
}

@Composable
fun Avatar(name: String, photo: String?, size: Dp, modifier: Modifier = Modifier, callDefault: Boolean = false) {
    // On the call screen a contact without a photo shows the picture the user chose (if any) instead of the built-in one.
    val avVer = if (callDefault) Store.callAvatarVersion.collectAsState().value else 0
    val custom = if (callDefault) remember(avVer) { CallAvatarCache.get(avVer) } else null
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(AvatarBrush)
            .border(1.5.dp, Gold.copy(0.6f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (photo != null) {
            // Fixed size: the picture is decoded at exactly the size it is shown, and starts loading at once
            // instead of waiting for layout, so photos do not pop in late while scrolling.
            val photoCtx = LocalContext.current
            val px = with(LocalDensity.current) { size.roundToPx() }
            val req = remember(photo, px) {
                ImageRequest.Builder(photoCtx).data(photo).size(px).crossfade(false).build()
            }
            // While the photo loads, the default picture is shown (no gold flash / pop-in when scrolling).
            val ph = remember(custom) { BitmapPainter(custom ?: AvatarCache.get(photoCtx)) }
            AsyncImage(
                model = req, contentDescription = name,
                placeholder = ph, error = ph, fallback = ph,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        } else {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val bmp = remember(custom) { custom ?: AvatarCache.get(ctx) }
            Image(
                bitmap = bmp, contentDescription = name,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun GlowButton(icon: ImageVector, color: Color, size: Dp = 72.dp, desc: String, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.92f else 1f, tween(120), label = "glow")
    val top = androidx.compose.ui.graphics.lerp(color, Color.White, 0.28f)
    Box(
        Modifier
            .size(size)
            .scale(sc)
            .raised3d(top, color, CircleShape, pressed)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(size * 0.45f))
    }
}

@Composable
fun PermissionCard(title: String, why: String, button: String, onGrant: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(20.dp)
            .glass()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = Gold)
        Spacer(Modifier.height(8.dp))
        Text(why, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(14.dp))
        androidx.compose.material3.Button(onClick = onGrant) { Text(button) }
    }
}

/** Kept for compatibility; per-item entrance animations were removed because they caused lag. */
@Composable
fun Appear(content: @Composable () -> Unit) {
    content()
}

@Composable
fun ScreenTitle(text: String, sub: String? = null) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(text, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = Cyan)
    }
}

@Composable
fun OverlayHeader(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back", tint = Gold) }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        actions()
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Filled.Search, null, tint = Gold) },
        trailingIcon = {
            if (value.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Filled.Clear, "Clear") }
        },
        shape = RoundedCornerShape(20.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Gold, unfocusedBorderColor = Gold.copy(0.3f),
            focusedContainerColor = Color.White.copy(0.05f), unfocusedContainerColor = Color.White.copy(0.05f),
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    )
}

@Composable
fun ContactPickerDialog(contacts: List<Contact>, onPick: (Contact) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val list = remember(q, contacts) {
        contacts.filter { it.name.contains(q, true) || it.numbers.any { n -> n.contains(q) } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose contact") },
        text = {
            Column {
                SearchField(q, { q = it }, "Search")
                LazyColumn(Modifier.height(320.dp)) {
                    items(list, key = { it.id }) { c ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPick(c) }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(c.name, c.photo, 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(c.name, fontWeight = FontWeight.Medium)
                                Text(
                                    c.numbers.firstOrNull() ?: "", fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } }
    )
}

/** Returns a function that places a call, handling permission and SIM choice. */
@Composable
fun rememberCallStarter(): (String) -> Unit {
    val ctx = LocalContext.current
    var pending by remember { mutableStateOf<String?>(null) }
    var choose by remember { mutableStateOf<String?>(null) }

    fun start(n: String) {
        val pref = Store.defaultSim.value
        // "ask" is the only mode that shows a SIM chooser; everything else calls straight away.
        if (pref == "ask" && Dialer.accounts(ctx).size > 1) {
            choose = n
            return
        }
        Dialer.call(ctx, n, Dialer.resolveAccount(ctx, pref))
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val n = pending
        pending = null
        if (n != null) {
            if (hasPerm(ctx, android.Manifest.permission.CALL_PHONE)) start(n)
            else toast(ctx, "Calling permission is needed to place calls")
        }
    }

    choose?.let { n ->
        val acc = Dialer.accounts(ctx)
        AlertDialog(
            onDismissRequest = { choose = null },
            title = { Text("Call with") },
            text = {
                Column {
                    acc.forEachIndexed { i, h ->
                        TextButton(onClick = { choose = null; Dialer.call(ctx, n, h) }) {
                            Text(Dialer.label(ctx, h, i))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ choose = null }) { Text("Cancel") } }
        )
    }

    return { n ->
        if (n.isNotBlank()) {
            if (hasPerm(ctx, android.Manifest.permission.CALL_PHONE)) start(n)
            else {
                pending = n
                launcher.launch(
                    arrayOf(android.Manifest.permission.CALL_PHONE, android.Manifest.permission.READ_PHONE_STATE)
                )
            }
        }
    }
}

/** Photo Picker (no storage permission needed). Callback gets the picked uri and whether it is a video. */
@Composable
fun rememberMediaPicker(onPicked: (Uri, Boolean) -> Unit): (Boolean) -> Unit {
    var video by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(uri, video)
    }
    return { v ->
        video = v
        launcher.launch(
            PickVisualMediaRequest(
                if (v) ActivityResultContracts.PickVisualMedia.VideoOnly
                else ActivityResultContracts.PickVisualMedia.ImageOnly
            )
        )
    }
}

/** Renders a call background (image or looping muted video) with blur, brightness, zoom and offset. */
@Composable
fun CallBackground(bg: Bg?, modifier: Modifier = Modifier) {
    Box(
        modifier
            .background(Brush.verticalGradient(listOf(Ink, Color(0xFF1B1E26), Ink)))
            .clipToBounds()
    ) {
        if (bg != null) {
            val base = Modifier.fillMaxSize()
            // Blur is GPU-heavy on a full-screen image, so it is applied only when set above zero.
            val fx = (if (bg.blur > 0f) base.blur(bg.blur.dp, BlurredEdgeTreatment.Unbounded) else base)
                .graphicsLayer {
                    scaleX = bg.zoom
                    scaleY = bg.zoom
                    translationX = bg.ox * size.width * 0.25f
                    translationY = bg.oy * size.height * 0.25f
                }
            if (bg.video) VideoBg(bg.path, fx)
            else AsyncImage(
                model = File(bg.path), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = fx
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (1f - bg.bright).coerceIn(0f, 0.9f))))
        } else {
            // No per-contact background set: show the app's own picture.
            val fallbackCtx = LocalContext.current
            Image(
                bitmap = remember { HomeBgCache.get(fallbackCtx) }, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(0.35f)))
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun VideoBg(path: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val player = remember(path) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, player) {
        val o = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) player.pause()
            else if (e == Lifecycle.Event.ON_RESUME) player.play()
        }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    AndroidView(
        factory = {
            (android.view.LayoutInflater.from(it).inflate(R.layout.video_bg_texture, null, false) as PlayerView).apply {
                this.player = player
            }
        },
        modifier = modifier
    )
}

/**
 * Slim premium spectrum: thin glass capsules in a gold - rose - cyan gradient, tallest in the middle, each with a glow,
 * a bright cap and a soft mirrored reflection underneath. Small and centred; all drawing happens in the draw phase.
 */
@Composable
fun WaveBars(modifier: Modifier = Modifier, bars: Int = 25, animate: Boolean = true) {
    val phase: androidx.compose.runtime.State<Float> = if (animate) {
        val inf = rememberInfiniteTransition(label = "wave")
        inf.animateFloat(
            0f, (2 * Math.PI).toFloat(),
            infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "p"
        )
    } else {
        remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    }
    val gold = Color(0xFFFFC857)
    val pink = Color(0xFFFF5FA2)
    val aqua = Color(0xFF22D3EE)
    Canvas(modifier.width(176.dp).height(44.dp)) {
        val p = phase.value
        val slot = size.width / bars
        val bw = slot * 0.42f
        val baseY = size.height * 0.64f          // bars stand on this line, the reflection hangs below it
        val maxH = size.height * 0.60f
        for (i in 0 until bars) {
            val t = i.toFloat() / (bars - 1)
            val env = 0.35f + 0.65f * sin(Math.PI.toFloat() * t)           // taller in the middle
            val wv = 0.5f + 0.5f * sin(p + i * 0.55f)
            val wv2 = 0.5f + 0.5f * sin(p * 1.6f + i * 1.1f + 1.3f)
            val h = (0.14f + 0.86f * (0.6f * wv + 0.4f * wv2)) * env * maxH
            val x = i * slot + (slot - bw) / 2f
            val top = baseY - h
            val c = if (t < 0.5f) androidx.compose.ui.graphics.lerp(gold, pink, t * 2f) else androidx.compose.ui.graphics.lerp(pink, aqua, (t - 0.5f) * 2f)
            val hi = androidx.compose.ui.graphics.lerp(c, Color.White, 0.6f)
            val cr = CornerRadius(bw / 2f)
            // glow
            drawRoundRect(c.copy(0.16f), androidx.compose.ui.geometry.Offset(x - bw * 0.5f, top - bw * 0.4f), androidx.compose.ui.geometry.Size(bw * 2f, h + bw * 0.8f), CornerRadius(bw))
            // body
            drawRoundRect(
                Brush.verticalGradient(listOf(hi, c, c.copy(0.55f)), startY = top, endY = baseY),
                androidx.compose.ui.geometry.Offset(x, top), androidx.compose.ui.geometry.Size(bw, h), cr
            )
            // glossy streak
            drawRoundRect(Color.White.copy(0.45f), androidx.compose.ui.geometry.Offset(x + bw * 0.18f, top + h * 0.08f), androidx.compose.ui.geometry.Size(bw * 0.2f, h * 0.45f), CornerRadius(bw))
            // reflection
            val rh = h * 0.45f
            drawRoundRect(
                Brush.verticalGradient(listOf(c.copy(0.28f), Color.Transparent), startY = baseY + 2f, endY = baseY + 2f + rh),
                androidx.compose.ui.geometry.Offset(x, baseY + 2f), androidx.compose.ui.geometry.Size(bw, rh), cr
            )
        }
    }
}

/** The three-dot menu shown next to every number. */
@Composable
fun NumberMenu(
    number: String,
    contact: Contact?,
    onCall: (String) -> Unit,
    onDetails: (() -> Unit)? = null,
    onDeleteLog: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open) DropdownMenu(expanded = true, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Call") }, onClick = { open = false; onCall(number) })
            DropdownMenuItem(text = { Text("Send message") }, onClick = { open = false; safeStart(ctx, smsIntent(number)) })
            if (onDetails != null) {
                DropdownMenuItem(text = { Text("Details") }, onClick = { open = false; onDetails() })
            }
            DropdownMenuItem(text = { Text("Copy number") }, onClick = {
                open = false
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("number", number))
                toast(ctx, "Copied")
            })
            if (contact != null) {
                DropdownMenuItem(
                    text = { Text(if (Store.isFav(contact.id)) "Remove from favorites" else "Add to favorites") },
                    onClick = { open = false; Store.toggleFav(contact.id) }
                )
                DropdownMenuItem(text = { Text("Edit contact") }, onClick = {
                    open = false
                    safeStart(ctx, Intent(Intent.ACTION_EDIT, ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contact.id)))
                })
            } else {
                DropdownMenuItem(text = { Text("Save to contacts") }, onClick = { open = false; safeStart(ctx, saveContactIntent(number)) })
            }
            if (number.isNotBlank()) {
                if (Store.isBlocked(number)) {
                    DropdownMenuItem(text = { Text("Unblock") }, onClick = { open = false; Store.removeBlocked(number); toast(ctx, "Number unblocked") })
                } else {
                    DropdownMenuItem(text = { Text("Block number") }, onClick = { open = false; Store.addBlocked(number); toast(ctx, "Number blocked") })
                }
            }
            if (onDeleteLog != null) {
                DropdownMenuItem(text = { Text("Delete from history") }, onClick = { open = false; onDeleteLog() })
            }
        }
    }
}

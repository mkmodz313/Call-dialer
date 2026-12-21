package com.mkmodz.ultradialer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.foundation.shape.CircleShape
import com.mkmodz.ultradialer.data.CustomFrame
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mkmodz.ultradialer.data.Bg
import com.mkmodz.ultradialer.data.Contact
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.util.norm
import com.mkmodz.ultradialer.util.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(state: AppState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val ver by Store.bgVersion.collectAsState()
    var dir by remember { mutableStateOf("in") }
    var target by remember { mutableStateOf<Contact?>(null) }
    var picker by remember { mutableStateOf(false) }

    fun scopeKeys(): List<String> = target?.numbers?.map { norm(it) } ?: listOf("global")
    fun dirs(): List<String> = if (dir == "both") listOf("in", "out") else listOf(dir)

    var draft by remember { mutableStateOf<Bg?>(null) }
    LaunchedEffect(dir, target, ver) { draft = Store.getScoped(dirs().first(), scopeKeys().first()) }
    val saved = remember(dir, target, ver) { Store.getScoped(dirs().first(), scopeKeys().first()) }

    val pick = rememberMediaPicker { uri, video ->
        scope.launch {
            val path = withContext(Dispatchers.IO) { Store.importMedia(uri, video) }
            if (path == null) toast(ctx, "Could not read that file")
            else {
                val d = draft
                draft = (d ?: Bg(video, path)).copy(video = video, path = path)
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        ScreenTitle("Call Background Studio", "IMAGE & VIDEO CALL SCREENS")
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(dir == "in", { dir = "in" }, { Text("Incoming") })
            FilterChip(dir == "out", { dir = "out" }, { Text("Outgoing") })
            FilterChip(dir == "both", { dir = "both" }, { Text("Both") })
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(target == null, { target = null }, { Text("Global") })
            FilterChip(target != null, {
                if (state.contactsOk) picker = true else toast(ctx, "Allow contacts access in the Contacts tab first")
            }, { Text(target?.name ?: "Pick contact…", maxLines = 1) })
        }

        // live preview of the real call screen layout
        Box(
            Modifier
                .padding(16.dp)
                .align(Alignment.CenterHorizontally)
                .height(400.dp)
                .aspectRatio(9f / 16f)
                .glass(RoundedCornerShape(28.dp))
        ) {
            CallBackground(draft, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(.5f), Color.Transparent, Color.Black.copy(.75f)))))
            Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (dir != "out") "Incoming call" else "Calling…", color = Color.White.copy(.8f), fontSize = 12.sp)
                Spacer(Modifier.weight(0.4f))
                val pvFrame by Store.callFrame.collectAsState()
                if (!CallFrames.active(pvFrame)) Avatar(target?.name ?: "Preview", target?.photo, 80.dp, callDefault = true)
                else FramedAvatar(pvFrame, 130.dp, false) { d -> Avatar(target?.name ?: "Preview", target?.photo, d, callDefault = true) }
                Spacer(Modifier.height(8.dp))
                Text(target?.name ?: "Caller name", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Text("Preview", color = Gold, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                WaveBars(bars = 14, animate = false)
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                    if (dir != "out") {
                        GlowButton(Icons.Filled.CallEnd, CallRed, 48.dp, "Decline") {}
                        GlowButton(Icons.Filled.Call, CallGreen, 48.dp, "Answer") {}
                    } else GlowButton(Icons.Filled.CallEnd, CallRed, 48.dp, "End") {}
                }
            }
        }

        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ pick(false) }) { Text("Choose image") }
            OutlinedButton({ pick(true) }) { Text("Choose video") }
        }

        val d = draft
        if (d != null) {
            Column(Modifier.padding(16.dp)) {
                Text("Effects", color = Gold, fontWeight = FontWeight.SemiBold)
                FxSlider("Blur (Android 12+)", d.blur, 0f..25f) { draft = d.copy(blur = it) }
                FxSlider("Brightness", d.bright, 0.2f..1f) { draft = d.copy(bright = it) }
                FxSlider("Zoom", d.zoom, 1f..3f) { draft = d.copy(zoom = it) }
                FxSlider("Reposition horizontally", d.ox, -1f..1f) { draft = d.copy(ox = it) }
                FxSlider("Reposition vertically", d.oy, -1f..1f) { draft = d.copy(oy = it) }
                if (d.video) Text(
                    "Video is muted and loops; it pauses automatically when the screen is not visible to save battery.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val dd = draft
                    if (dd != null) {
                        dirs().forEach { dr -> scopeKeys().forEach { Store.setBg(dr, it, dd) } }
                        toast(ctx, "Applied")
                    }
                },
                enabled = draft != null && draft != saved
            ) { Text("Apply") }
            TextButton(
                onClick = {
                    dirs().forEach { dr -> scopeKeys().forEach { Store.setBg(dr, it, null) } }
                    draft = null
                },
                enabled = draft != null || saved != null
            ) { Text("Remove / reset") }
        }
        // default picture for callers without a profile photo
        val avVer by Store.callAvatarVersion.collectAsState()
        val hasOwnAvatar = remember(avVer) { Store.callAvatarPath() != null }
        val pickAvatar = rememberMediaPicker { uri, _ ->
            scope.launch {
                val ok = withContext(Dispatchers.IO) { Store.setCallAvatar(uri) }
                toast(ctx, if (ok) "Default call picture updated" else "Could not read that file")
            }
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().glass(RoundedCornerShape(20.dp)).padding(16.dp)) {
            Text("Default call picture", color = Gold, fontWeight = FontWeight.SemiBold)
            Text(
                "Shown on the call screen when the caller has no profile photo.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar("Default", null, 64.dp, callDefault = true)
                OutlinedButton({ pickAvatar(false) }) { Text("Choose image") }
                if (hasOwnAvatar) TextButton({ Store.clearCallAvatar(); toast(ctx, "Back to the built-in picture") }) { Text("Reset") }
            }
        }

        // frame around the caller picture on the call screen
        val frameSel by Store.callFrame.collectAsState()
        val cver by CustomFrame.version.collectAsState()
        val cpath = remember(cver) { CustomFrame.path() }
        val pickFrame = rememberMediaPicker { uri, _ ->
            scope.launch {
                val ok = withContext(Dispatchers.IO) { CustomFrame.import(uri) }
                if (ok) { Store.setCallFrame(CallFrames.CUSTOM); toast(ctx, "Your frame is set") }
                else toast(ctx, "Could not read that file")
            }
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().glass(RoundedCornerShape(20.dp)).padding(16.dp)) {
            Text("Call picture frame", color = Gold, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // first: the built-in heart ring, second: the user's own frame, then the 12 picture frames
                for (idx in listOf(0, CallFrames.CUSTOM) + (1..CallFrames.res.size)) {
                    val sel = frameSel == idx
                    Box(
                        Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF14161B))
                            .border(if (sel) 2.dp else 1.dp, if (sel) Gold else Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                            .clickable {
                                if (idx == CallFrames.CUSTOM && cpath == null) pickFrame(false) else Store.setCallFrame(idx)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val tctx = LocalContext.current
                        val tpx = with(androidx.compose.ui.platform.LocalDensity.current) { 76.dp.roundToPx() }
                        when {
                            idx == 0 -> Icon(Icons.Filled.Favorite, "Heart ring", tint = Color(0xFFFF4F8F), modifier = Modifier.size(32.dp))
                            idx == CallFrames.CUSTOM && cpath == null ->
                                Icon(Icons.Filled.AddPhotoAlternate, "Add your own frame", tint = Gold, modifier = Modifier.size(32.dp))
                            idx == CallFrames.CUSTOM -> {
                                val creq = remember(cver, tpx) {
                                    ImageRequest.Builder(tctx).data(java.io.File(cpath!!)).size(tpx).memoryCacheKey("customframe_$cver").build()
                                }
                                AsyncImage(model = creq, contentDescription = "Your frame", modifier = Modifier.fillMaxSize().padding(4.dp))
                                Box(
                                    Modifier.align(Alignment.TopEnd).padding(3.dp).size(22.dp).clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.6f)).clickable { pickFrame(false) },
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Filled.Edit, "Change", tint = Color.White, modifier = Modifier.size(13.dp)) }
                                Box(
                                    Modifier.align(Alignment.TopStart).padding(3.dp).size(22.dp).clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.6f))
                                        .clickable {
                                            if (Store.callFrame.value == CallFrames.CUSTOM) Store.setCallFrame(0)
                                            CustomFrame.clear()
                                        },
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Filled.Close, "Remove", tint = Color.White, modifier = Modifier.size(13.dp)) }
                            }
                            else -> {
                                val treq = remember(idx, tpx) { ImageRequest.Builder(tctx).data(CallFrames.res[idx - 1]).size(tpx).build() }
                                AsyncImage(model = treq, contentDescription = "Frame $idx", modifier = Modifier.fillMaxSize().padding(4.dp))
                            }
                        }
                    }
                }
            }
        }

        Text(
            "Contact-specific backgrounds override the global one. These screens are shown when MKMODZ is your default Phone app; otherwise your phone's own call screen is used.",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp)
        )
    }

    if (picker) ContactPickerDialog(state.contacts, onPick = { target = it; picker = false }, onDismiss = { picker = false })
}

@Composable
private fun FxSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Slider(
        value.coerceIn(range.start, range.endInclusive), onChange, valueRange = range,
        colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Gold)
    )
}

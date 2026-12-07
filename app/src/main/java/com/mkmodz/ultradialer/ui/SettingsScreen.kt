package com.mkmodz.ultradialer.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.mkmodz.ultradialer.call.CallRecorder
import com.mkmodz.ultradialer.data.BundledRingtones
import com.mkmodz.ultradialer.data.RingPreview
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.util.Dialer
import com.mkmodz.ultradialer.util.Roles
import com.mkmodz.ultradialer.util.hasPerm
import com.mkmodz.ultradialer.util.toast

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
        Text(title, color = Gold, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun PermRow(label: String, why: String, granted: Boolean, onGrant: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Medium)
            Text(why, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (granted) Text("Granted", color = CallGreen, fontSize = 12.sp)
        else OutlinedButton(onGrant) { Text("Grant") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: AppState, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val theme by Store.theme.collectAsState()
    val anim by Store.animations.collectAsState()
    val sim by Store.defaultSim.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ringName by Store.ringtoneName.collectAsState()
    val ringPref by Store.ringtone.collectAsState()
    val myRings by Store.customRings.collectAsState()
    var previewing by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { RingPreview.stop() } }
    val recording by Store.recordCalls.collectAsState()
    val keySounds by Store.keySounds.collectAsState()
    val keyVibrate by Store.keyVibrate.collectAsState()
    val proximityOff by Store.proximityOff.collectAsState()

    // Ringtone picked from the phone's own ringtone list
    val ringPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val u: Uri? = r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            if (u == null) Store.setRingtone("silent", "Silent")
            else {
                val title = try { RingtoneManager.getRingtone(ctx, u)?.getTitle(ctx) } catch (_: Exception) { null }
                val nm = title ?: "Selected ringtone"
                Store.addCustomRing(u.toString(), nm)
                Store.setRingtone(u.toString(), nm)
            }
        }
    }
    // ...or any audio file from the phone
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch {
            val saved = withContext(Dispatchers.IO) { Store.importRingtone(u) }
            if (saved == null) toast(ctx, "Could not use that file")
            else {
                val nm = withContext(Dispatchers.IO) {
                    try {
                        ctx.contentResolver.query(u, null, null, null, null)?.use { c ->
                            if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
                        }
                    } catch (_: Exception) { null }
                }
                val shown = nm ?: "Custom audio file"
                Store.addCustomRing(saved, shown)
                Store.setRingtone(saved, shown)
                toast(ctx, "Added to My ringtones: $shown")
            }
        }
    }
    // Recording switch: only turns on once the microphone permission is granted
    val recPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (CallRecorder.hasPermissions(ctx)) Store.setRecordCalls(true)
        else toast(ctx, "Microphone permission is needed to record calls")
        tick++
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { tick++ }
    val refreshKey = tick // re-read permissions/roles whenever a grant result arrives

    val isDefault = remember(refreshKey) { Roles.isDefaultDialer(ctx) }
    val screening = remember(refreshKey) { Roles.isScreening(ctx) }
    val accounts = remember(refreshKey) { Dialer.accounts(ctx) }

    Column(Modifier.fillMaxSize()) {
        OverlayHeader("Settings", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Section("DEFAULT PHONE APP") {
                Text(
                    if (isDefault) "MKMODZ is your default Phone app. Custom incoming and outgoing call screens are active."
                    else "MKMODZ is not your default Phone app. Calls still work, but your phone's own call screen is shown until you set MKMODZ as default.",
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(8.dp))
                if (!isDefault) Button({ roleLauncher.launch(Roles.dialerIntent(ctx)) }) { Text("Set as default Phone app") }
                if (!isDefault) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "If Android says \"App was denied access\": open App info, tap the 3-dot menu, choose \"Allow restricted settings\", then try again.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton({ openAppInfo(ctx) }) { Text("Open app info") }
                }
            }
            Section("PERMISSIONS") {
                PermRow("Contacts", "Show, add, edit and delete your contacts", hasPerm(ctx, Manifest.permission.READ_CONTACTS) && hasPerm(ctx, Manifest.permission.WRITE_CONTACTS)) {
                    permLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS))
                }
                PermRow("Call log", "Show and delete call history", hasPerm(ctx, Manifest.permission.READ_CALL_LOG) && hasPerm(ctx, Manifest.permission.WRITE_CALL_LOG)) {
                    permLauncher.launch(arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG))
                }
                PermRow("Phone", "Place calls and detect SIM cards", hasPerm(ctx, Manifest.permission.CALL_PHONE) && hasPerm(ctx, Manifest.permission.READ_PHONE_STATE)) {
                    permLauncher.launch(arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS))
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    PermRow("Notifications", "Show the full-screen incoming call alert", hasPerm(ctx, Manifest.permission.POST_NOTIFICATIONS)) {
                        permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                    }
                }
                Roles.screeningIntent(ctx)?.let { i ->
                    PermRow("Call screening role", "Required to block numbers", screening || isDefault) { roleLauncher.launch(i) }
                }
                Text(
                    "Gallery & video: no permission needed. MKMODZ uses the system Photo Picker and copies only the files you choose into its private storage.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)
                )
            }
            Section("DEFAULT SIM") {
                if (accounts.size < 2) Text(
                    if (hasPerm(ctx, Manifest.permission.READ_PHONE_STATE)) "Only one calling account detected."
                    else "Grant the Phone permission to detect SIM cards.",
                    fontSize = 13.sp
                ) else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(sim == "auto", { Store.setDefaultSim("auto") }); Text("Automatic (no popup)")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(sim == "ask", { Store.setDefaultSim("ask") }); Text("Always ask")
                    }
                    accounts.forEachIndexed { i, h ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(sim == h.id, { Store.setDefaultSim(h.id) }); Text(Dialer.label(ctx, h, i))
                        }
                    }
                }
            }
            Section("APPEARANCE") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("dark" to "Dark", "light" to "Light", "system" to "System").forEach { (k, l) ->
                        FilterChip(theme == k, { Store.setTheme(k) }, { Text(l) })
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Animations", Modifier.weight(1f))
                    Switch(anim, { Store.setAnimations(it) })
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Keypad sounds")
                        Text(
                            "Off keeps typing fastest and smoothest.",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(keySounds, { Store.setKeySounds(it) })
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Keypad vibration")
                        Text(
                            "Off keeps typing fastest and smoothest.",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(keyVibrate, { Store.setKeyVibrate(it) })
                }
            }
            Section("CALL RINGTONE") {
                Text("Ringtone for incoming calls", fontSize = 13.sp)
                Text(ringName, color = Cyan, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                if (myRings.isNotEmpty()) {
                    Text("My ringtones (added by you)", fontSize = 12.sp, color = Gold, fontWeight = FontWeight.SemiBold)
                    myRings.forEach { r ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(ringPref == r.uri, { Store.setRingtone(r.uri, r.name) })
                            Text(r.name, Modifier.weight(1f), maxLines = 1)
                            TextButton({
                                if (previewing == r.uri) { RingPreview.stop(); previewing = null }
                                else {
                                    previewing = r.uri
                                    RingPreview.playUri(ctx, Uri.parse(r.uri)) { previewing = null }
                                }
                            }) { Text(if (previewing == r.uri) "Stop" else "Play") }
                            TextButton({
                                if (previewing == r.uri) { RingPreview.stop(); previewing = null }
                                Store.removeCustomRing(r.uri)
                            }) { Text("Remove", color = CallRed) }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Text("MKMODZ ringtones (work offline)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BundledRingtones.all.forEach { b ->
                    val id = "raw:" + b.key
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(ringPref == id, { Store.setRingtone(id, b.title) })
                        Text(b.title, Modifier.weight(1f))
                        TextButton({
                            if (previewing == b.key) { RingPreview.stop(); previewing = null }
                            else {
                                previewing = b.key
                                RingPreview.play(ctx, b.res) { previewing = null }
                            }
                        }) { Text(if (previewing == b.key) "Stop" else "Play") }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({
                        val cur = Store.ringtone.value
                        ringPicker.launch(
                            Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Call ringtone")
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                                if (cur.isNotBlank() && cur != "silent" && !cur.startsWith("raw:"))
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(cur))
                            }
                        )
                    }) { Text("Choose ringtone") }
                    OutlinedButton({ fileLauncher.launch(arrayOf("audio/*")) }) { Text("From files") }
                }
                if (Store.ringtone.value.isNotBlank()) {
                    TextButton({ Store.setRingtone("", "System default") }) { Text("Use system default") }
                }
                if (!isDefault) Text(
                    "Your ringtone plays once MKMODZ is set as the default Phone app.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Section("NAME RINGTONE MAKER") { NameRingtoneMaker() }
            Section("DURING A CALL") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Screen off near ear", fontWeight = FontWeight.Medium)
                        Text(
                            "Dark screen and locked touch while the phone is at your ear, so your cheek can never hang up or mute the call. The screen comes back as soon as you move the phone away. Applies from the next call.",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(proximityOff, { Store.setProximityOff(it) })
                }
            }
            Section("CALL RECORDING") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Record calls", fontWeight = FontWeight.Medium)
                        Text(
                            "Every call is saved automatically in the folder \"MKMODZ Voice Record\" (inside Music) on this phone.",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(recording, { on ->
                        if (!on) Store.setRecordCalls(false)
                        else if (CallRecorder.hasPermissions(ctx)) Store.setRecordCalls(true)
                        else recPermLauncher.launch(CallRecorder.neededPermissions())
                    })
                }
                Text(
                    "Tip: to capture the other person clearly, turn on the speaker during the call. A red REC mark shows on the call screen while recording. Please tell the other person you are recording; call-recording rules differ by country.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)
                )
            }
            Section("HELP & SUPPORT") {
                Text("Questions, ideas or a problem? Message us on WhatsApp.", fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Button({
                    val text = Uri.encode("Hello MKMODZ, I need help with Ultra Dialer Pro")
                    safeStart(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/923307499677?text=$text")))
                }) { Text("Chat on WhatsApp") }
            }
            Section("BACKGROUNDS & PRIVACY") {
                Text(
                    "All contacts, call history, blocked numbers, favorites and custom backgrounds stay on this device. MKMODZ has no internet permission and sends nothing anywhere.",
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton({ confirmClear = true }) { Text("Delete all custom backgrounds") }
            }
            Section("ABOUT MKMODZ") {
                Text("MKMODZ Ultra Dialer Pro", fontWeight = FontWeight.SemiBold)
                Text("Version v3.38", fontSize = 13.sp, color = Cyan)
                Text(
                    "A native Android dialer built on InCallService, TelecomManager, RoleManager, ContactsContract, CallLog and Media3 ExoPlayer.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Delete all custom backgrounds?") },
        text = { Text("Global and contact-specific image and video backgrounds will be removed.") },
        confirmButton = { TextButton({ Store.clearAllBackgrounds(); confirmClear = false }) { Text("Delete", color = CallRed) } },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } }
    )
}

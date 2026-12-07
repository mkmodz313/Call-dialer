package com.mkmodz.ultradialer.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.util.Roles
import com.mkmodz.ultradialer.util.formatNumber
import com.mkmodz.ultradialer.util.hasPerm
import com.mkmodz.ultradialer.util.toast

@Composable
fun BlockedScreen(state: AppState, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val call = rememberCallStarter()
    val blocked by Store.blocked.collectAsState()
    val blockUnknown by Store.blockUnknown.collectAsState()
    var q by remember { mutableStateOf("") }
    var manual by remember { mutableStateOf("") }
    var pickContact by remember { mutableStateOf(false) }
    var unblock by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { tick++ }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    val roleOk = remember(tick) { Roles.isScreening(ctx) || Roles.isDefaultDialer(ctx) }
    val list = remember(q, blocked) { blocked.filter { q.isBlank() || it.contains(q) || (state.nameFor(it) ?: "").contains(q, true) }.sorted() }

    Column(Modifier.fillMaxSize()) {
        OverlayHeader("Blocked numbers", onBack)
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            if (!roleOk) item {
                PermissionCard(
                    "Enable call blocking",
                    "Android only lets an app reject calls when it is the Call screening app or the default Phone app. Grant one of these roles for blocking to work. Without it, numbers are listed here but calls will NOT be blocked.",
                    if (Roles.screeningIntent(ctx) != null) "Set as call screening app" else "Set as default phone app"
                ) { roleLauncher.launch(Roles.screeningIntent(ctx) ?: Roles.dialerIntent(ctx)) }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).glass(RoundedCornerShape(20.dp)).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Block unknown callers", fontWeight = FontWeight.SemiBold)
                        Text("Rejects numbers not saved in your contacts (needs contacts permission)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(blockUnknown, { on ->
                        if (on && !hasPerm(ctx, android.Manifest.permission.READ_CONTACTS)) {
                            permLauncher.launch(android.Manifest.permission.READ_CONTACTS)
                            toast(ctx, "Contacts permission is needed to tell known from unknown callers")
                        }
                        Store.setBlockUnknown(on)
                    })
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        manual, { manual = it.filter { c -> c.isDigit() || c == '+' || c == '*' || c == '#' } },
                        placeholder = { Text("Add number to block") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp)
                    )
                    IconButton({
                        if (manual.length >= 3) { Store.addBlocked(manual); manual = "" } else toast(ctx, "Enter a valid number")
                    }) { Icon(Icons.Filled.Add, "Block number", tint = Gold) }
                    IconButton({
                        if (state.contactsOk) pickContact = true else toast(ctx, "Allow contacts access in the Contacts tab first")
                    }) { Icon(Icons.Filled.PersonAdd, "Block from contacts", tint = Cyan) }
                }
            }
            item { SearchField(q, { q = it }, "Search blocked") }
            if (list.isEmpty()) item {
                Text(
                    "No blocked numbers", Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(list, key = { it }) { n ->
                val c = state.contactFor(n)
                Appear {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).glass(RoundedCornerShape(20.dp)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(c?.name ?: "#", c?.photo, 48.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c?.name ?: formatNumber(n), fontWeight = FontWeight.SemiBold, maxLines = 1)
                            if (c != null) Text(formatNumber(n), fontSize = 12.sp, color = Cyan)
                        }
                        IconButton({ unblock = n }) { Icon(Icons.Filled.LockOpen, "Unblock", tint = CallGreen) }
                        NumberMenu(n, c, call)
                    }
                }
            }
            item {
                Text(
                    "Limitations: blocking works on Android 7+ only while MKMODZ holds the default Phone or Call screening role. Some manufacturers (e.g. Xiaomi, Huawei, Samsung with Smart Call) may run their own screening first or restrict background services; allow auto-start/unrestricted battery for MKMODZ if blocking seems inconsistent. Hidden-number detection depends on the carrier.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp)
                )
            }
        }
    }

    if (pickContact) {
        ContactPickerDialog(state.contacts, onPick = { c ->
            c.numbers.forEach { Store.addBlocked(it) }
            pickContact = false
        }, onDismiss = { pickContact = false })
    }
    unblock?.let { n ->
        AlertDialog(
            onDismissRequest = { unblock = null },
            title = { Text("Unblock?") },
            text = { Text("${state.nameFor(n) ?: formatNumber(n)} will be able to call you again.") },
            confirmButton = { TextButton({ Store.removeBlocked(n); unblock = null }) { Text("Unblock") } },
            dismissButton = { TextButton({ unblock = null }) { Text("Cancel") } }
        )
    }
}

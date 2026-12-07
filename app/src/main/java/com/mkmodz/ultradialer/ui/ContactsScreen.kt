package com.mkmodz.ultradialer.ui

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mkmodz.ultradialer.data.Bg
import com.mkmodz.ultradialer.data.Contact
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.util.formatNumber
import com.mkmodz.ultradialer.util.norm
import com.mkmodz.ultradialer.util.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Contacts for one search text, grouped by first letter. Built off the main thread while the user types. */
private class ContactGroups(val groups: List<Pair<Char, List<Contact>>>, val empty: Boolean)

@Volatile private var blankMemo: Pair<List<Contact>, ContactGroups>? = null

private fun buildGroups(all: List<Contact>, q: String): ContactGroups {
    if (q.isBlank()) blankMemo?.let { if (it.first === all) return it.second }
    val nq = norm(q).ifEmpty { "\u0000" }
    val list = if (q.isBlank()) all else all.filter { c ->
        c.name.contains(q, true) || c.numbers.any { it.contains(q) || norm(it).contains(nq) }
    }
    val grouped = list.groupBy { c -> c.name.trim().firstOrNull()?.takeIf { it.isLetter() }?.uppercaseChar() ?: '#' }
        .toSortedMap().toList()
    val result = ContactGroups(grouped, list.isEmpty())
    if (q.isBlank()) blankMemo = Pair(all, result)
    return result
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContactsScreen(state: AppState, onOpen: (Long) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    val call = rememberCallStarter()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        scope.launch { state.reload() }
    }

    if (!state.contactsOk) {
        PermissionCard(
            "Contacts access",
            "MKMODZ reads the contacts saved on this device to show names, photos and numbers, and to let you add, edit and delete them. Nothing is uploaded.",
            "Allow contacts"
        ) { launcher.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)) }
        return
    }

    // First frame is built right away; every later search runs on a background thread (debounced), so typing in the
    // search box and scrolling never wait for the filtering.
    val contacts = state.contacts
    var shown by remember(contacts) { mutableStateOf(buildGroups(contacts, q)) }
    var builtFor by remember(contacts) { mutableStateOf(q) }
    LaunchedEffect(q, contacts) {
        if (q == builtFor) return@LaunchedEffect
        if (q.isNotEmpty()) delay(120)
        val r = withContext(Dispatchers.Default) { buildGroups(contacts, q) }
        shown = r
        builtFor = q
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenTitle("Contacts", "${state.contacts.size} ON THIS DEVICE")
            SearchField(q, { q = it }, "Search name or number")
            if (state.loaded && shown.empty) {
                Text(
                    if (state.contacts.isEmpty()) "No contacts saved on this device yet. Tap + to add one." else "No matches",
                    modifier = Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 90.dp)) {
                shown.groups.forEach { (letter, group) ->
                    stickyHeader(key = "h$letter") {
                        Text(
                            letter.toString(), color = Gold, fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.background.copy(0.92f))
                                .padding(horizontal = 24.dp, vertical = 4.dp)
                        )
                    }
                    items(group, key = { it.id }) { c ->
                        Appear {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 5.dp)
                                    .glass(RoundedCornerShape(20.dp))
                                    .clickable { onOpen(c.id) }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Avatar(c.name, c.photo, 48.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(c.name, fontWeight = FontWeight.SemiBold, maxLines = 1, color = textPrimary())
                                    Text(
                                        remember(c) { c.numbers.joinToString("  •  ") { formatNumber(it) } },
                                        fontSize = 12.sp, maxLines = 1, color = Cyan
                                    )
                                }
                                IconButton({ call(c.numbers.first()) }) {
                                    Icon(Icons.Filled.Call, "Call", tint = CallGreen)
                                }
                                NumberMenu(c.numbers.first(), c, call, onDetails = { onOpen(c.id) })
                            }
                        }
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = {
                safeStart(ctx, Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI))
            },
            containerColor = Gold, contentColor = Color.Black,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
        ) { Icon(Icons.Filled.Add, "Add contact") }
    }
}

@Composable
fun ContactDetailScreen(state: AppState, id: Long, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val call = rememberCallStarter()
    val favs by Store.favorites.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    val c = state.contacts.firstOrNull { it.id == id }

    Column(Modifier.fillMaxSize()) {
        OverlayHeader("Contact", onBack)
        if (c == null) {
            Text("Contact not found.", Modifier.padding(24.dp))
            return@Column
        }
        val fav = favs.contains(c.id.toString())
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Appear {
                Column(
                    Modifier.fillMaxWidth().glass().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Avatar(c.name, c.photoBig ?: c.photo, 140.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(c.name, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(4.dp))
                    Text(if (fav) "★ Favorite" else "Not a favorite", color = if (fav) Gold else MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconButton({ Store.toggleFav(c.id) }) {
                            Icon(if (fav) Icons.Filled.Star else Icons.Filled.StarBorder, "Favorite", tint = Gold)
                        }
                        IconButton({
                            safeStart(ctx, Intent(Intent.ACTION_EDIT, ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, c.id)))
                        }) { Icon(Icons.Filled.Edit, "Edit", tint = Cyan) }
                        IconButton({ confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete", tint = CallRed) }
                    }
                }
            }
            c.numbers.forEach { n ->
                Row(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp)).clickable { call(n) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(formatNumber(n), Modifier.weight(1f), fontSize = 18.sp)
                    IconButton({ safeStart(ctx, smsIntent(n)) }) { Icon(Icons.Filled.Message, "Message", tint = Cyan) }
                    IconButton({ call(n) }) { Icon(Icons.Filled.Call, "Call", tint = CallGreen) }
                    IconButton({ Store.addBlocked(n); toast(ctx, "Number blocked") }) {
                        Icon(Icons.Filled.Block, "Block", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text("Custom call screens", color = Gold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.Start))
            BgRow("Incoming call", "in", c.numbers)
            BgRow("Outgoing call", "out", c.numbers)
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDelete && c != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete contact?") },
            text = { Text("${c.name} will be permanently removed from this device.") },
            confirmButton = {
                TextButton({
                    confirmDelete = false
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { com.mkmodz.ultradialer.data.ContactsRepo.delete(ctx, c.id) }
                        if (ok) { state.reload(); onBack() } else toast(ctx, "Could not delete (permission needed)")
                    }
                }) { Text("Delete", color = CallRed) }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun BgRow(title: String, dir: String, numbers: List<String>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val ver by Store.bgVersion.collectAsState()
    val cur = remember(ver, numbers) { numbers.firstNotNullOfOrNull { Store.getScoped(dir, norm(it)) } }
    val pick = rememberMediaPicker { uri, video ->
        scope.launch {
            val path = withContext(Dispatchers.IO) { Store.importMedia(uri, video) }
            if (path == null) toast(ctx, "Could not read that file")
            else numbers.forEach { Store.setBg(dir, norm(it), Bg(video, path)) }
        }
    }
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp)).padding(16.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(
            when {
                cur == null -> "Using global background"
                cur.video -> "Custom video set"
                else -> "Custom image set"
            },
            fontSize = 12.sp, color = Cyan
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ pick(false) }) { Text("Image") }
            OutlinedButton({ pick(true) }) { Text("Video") }
            if (cur != null) TextButton({ numbers.forEach { Store.setBg(dir, norm(it), null) } }) { Text("Remove") }
        }
    }
}

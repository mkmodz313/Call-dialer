package com.mkmodz.ultradialer.ui

import android.Manifest
import android.provider.CallLog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallMade
import androidx.compose.material.icons.filled.CallMissed
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneDisabled
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mkmodz.ultradialer.data.CallLogRepo
import com.mkmodz.ultradialer.data.Contact
import com.mkmodz.ultradialer.data.LogEntry
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.util.formatDuration
import com.mkmodz.ultradialer.util.formatNumber
import com.mkmodz.ultradialer.util.hasPerm
import com.mkmodz.ultradialer.util.norm
import com.mkmodz.ultradialer.util.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class TypeInfo(val label: String, val icon: ImageVector, val color: Color)

private fun typeInfo(t: Int): TypeInfo = when (t) {
    CallLog.Calls.INCOMING_TYPE -> TypeInfo("Incoming", Icons.Filled.CallReceived, CallGreen)
    CallLog.Calls.OUTGOING_TYPE -> TypeInfo("Outgoing", Icons.Filled.CallMade, Cyan)
    CallLog.Calls.MISSED_TYPE -> TypeInfo("Missed", Icons.Filled.CallMissed, CallRed)
    CallLog.Calls.VOICEMAIL_TYPE -> TypeInfo("Voicemail", Icons.Filled.Voicemail, Gold)
    CallLog.Calls.REJECTED_TYPE -> TypeInfo("Rejected", Icons.Filled.PhoneDisabled, CallRed)
    CallLog.Calls.BLOCKED_TYPE -> TypeInfo("Blocked", Icons.Filled.Block, CallRed)
    else -> TypeInfo("Call", Icons.Filled.Call, Gold)
}

private fun talkToday(log: List<LogEntry>): String {
    val c = java.util.Calendar.getInstance()
    c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0)
    val start = c.timeInMillis
    val sec = log.filter { it.date >= start }.sumOf { it.duration }
    return com.mkmodz.ultradialer.util.formatDuration(sec)
}

private val recentsFmt = SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.getDefault())
private fun fmtDate(ms: Long): String = recentsFmt.format(Date(ms))

private val FILTERS = listOf(
    "All" to -1,
    "Incoming" to CallLog.Calls.INCOMING_TYPE,
    "Outgoing" to CallLog.Calls.OUTGOING_TYPE,
    "Missed" to CallLog.Calls.MISSED_TYPE,
    "Rejected" to CallLog.Calls.REJECTED_TYPE,
    "Blocked" to CallLog.Calls.BLOCKED_TYPE,
)

/** One call-log row, fully prepared (contact, name, date text) so the list itself does no work while scrolling. */
private class RRow(val e: LogEntry, val contact: Contact?, val name: String?, val whenText: String)

@Volatile private var allMemo: Triple<List<LogEntry>, List<Contact>, List<RRow>>? = null

private fun buildRecents(state: AppState, log: List<LogEntry>, filter: Int, q: String): List<RRow> {
    val cs = state.contacts
    val plain = filter == -1 && q.isBlank()
    if (plain) allMemo?.let { if (it.first === log && it.second === cs) return it.third }
    // SimpleDateFormat is not thread-safe, so every pass uses its own copy
    val df = SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.getDefault())
    val out = ArrayList<RRow>(log.size)
    for (e in log) {
        if (filter != -1 && e.type != filter) continue
        val contact = state.contactFor(e.number)
        val name = e.name?.takeIf { it.isNotBlank() } ?: contact?.name?.takeIf { it.isNotBlank() }
        if (q.isNotBlank() && !(e.number.contains(q) || (name ?: "").contains(q, true))) continue
        val whenText = df.format(Date(e.date)) + if (e.duration > 0) " • " + formatDuration(e.duration) else ""
        out.add(RRow(e, contact, name, whenText))
    }
    if (plain) allMemo = Triple(log, cs, out)
    return out
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentsScreen(state: AppState, onOpen: (LogEntry) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val call = rememberCallStarter()
    var q by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(-1) }
    var confirmClear by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        scope.launch { state.reload() }
    }

    if (!state.logOk) {
        PermissionCard(
            "Call log access",
            "MKMODZ reads your device call log to show incoming, outgoing, missed and rejected calls, and lets you delete entries. It never leaves your phone.",
            "Allow call log"
        ) { launcher.launch(arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG)) }
        return
    }

    val deleteLog: (LogEntry) -> Unit = { e ->
        if (!hasPerm(ctx, Manifest.permission.WRITE_CALL_LOG)) {
            launcher.launch(arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG))
        } else {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { CallLogRepo.delete(ctx, e.id) }
                if (!ok) toast(ctx, "Could not delete record")
                state.reload()
            }
        }
    }

    // First frame is built right away; later searches / filter taps run on a background thread (typing is debounced),
    // so the search box and the list stay smooth.
    val logNow = state.log
    val contactsNow = state.contacts
    val viewKey = "$filter|$q"
    var rows by remember(logNow, contactsNow) { mutableStateOf(buildRecents(state, logNow, filter, q)) }
    var builtFor by remember(logNow, contactsNow) { mutableStateOf(viewKey) }
    LaunchedEffect(viewKey, logNow, contactsNow) {
        if (viewKey == builtFor) return@LaunchedEffect
        if (q.isNotEmpty()) delay(120)
        val r = withContext(Dispatchers.Default) { buildRecents(state, logNow, filter, q) }
        rows = r
        builtFor = viewKey
    }
    val talk = remember(logNow) { talkToday(logNow) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { ScreenTitle("Recent Calls", "${state.log.size} ENTRIES  •  TALK TIME TODAY $talk") }
            IconButton({ confirmClear = true }) { Icon(Icons.Filled.DeleteSweep, "Clear history", tint = Gold) }
        }
        SearchField(q, { q = it }, "Search calls")
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(FILTERS) { (label, t) ->
                FilterChip(selected = filter == t, onClick = { filter = t }, label = { Text(label) })
            }
        }
        if (state.loaded && rows.isEmpty()) {
            Text(
                "No calls to show", Modifier.fillMaxWidth().padding(32.dp),
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp), modifier = Modifier.fillMaxSize()) {
            items(rows, key = { it.e.id }) { r ->
                val e = r.e
                val contact = r.contact
                val name = r.name
                val ti = typeInfo(e.type)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 3.dp)
                        .glass(RoundedCornerShape(18.dp))
                        .clickable { call(e.number) }
                        .padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(ti.icon, ti.label, tint = ti.color)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            name ?: if (e.number.isBlank()) "Unknown" else formatNumber(e.number),
                            fontWeight = FontWeight.SemiBold, maxLines = 1,
                            color = if (e.type == CallLog.Calls.MISSED_TYPE) CallRed else textPrimary()
                        )
                        Text(
                            r.whenText,
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    NumberMenu(e.number, contact, call, onDetails = { onOpen(e) }, onDeleteLog = { deleteLog(e) })
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear call history?") },
            text = { Text("All entries in the device call log will be deleted.") },
            confirmButton = {
                TextButton({
                    confirmClear = false
                    if (!hasPerm(ctx, Manifest.permission.WRITE_CALL_LOG)) {
                        launcher.launch(arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG))
                    } else scope.launch {
                        val ok = withContext(Dispatchers.IO) { CallLogRepo.clear(ctx) }
                        if (!ok) toast(ctx, "Could not clear history")
                        state.reload()
                    }
                }) { Text("Clear", color = CallRed) }
            },
            dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun LogDetailScreen(state: AppState, e: LogEntry, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val call = rememberCallStarter()
    val contact = state.contactFor(e.number)
    val name = e.name?.takeIf { it.isNotBlank() } ?: contact?.name?.takeIf { it.isNotBlank() }
    val ti = typeInfo(e.type)
    var confirm by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    Column(Modifier.fillMaxSize()) {
        OverlayHeader("Call details", onBack)
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().glass().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Avatar(name ?: "#", contact?.photoBig ?: contact?.photo, 110.dp)
                Spacer(Modifier.height(10.dp))
                Text(name ?: "Unknown caller", style = MaterialTheme.typography.headlineMedium)
                Text(formatNumber(e.number), color = Cyan)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(ti.icon, ti.label, tint = ti.color)
                    Spacer(Modifier.width(8.dp))
                    Text(ti.label)
                }
                Text(fmtDate(e.date), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Duration: " + formatDuration(e.duration), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                GlowButton(Icons.Filled.Call, CallGreen, 64.dp, "Call back") { call(e.number) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ safeStart(ctx, smsIntent(e.number)) }) {
                    Icon(Icons.Filled.Message, null); Spacer(Modifier.width(6.dp)); Text("Message")
                }
                if (contact == null) OutlinedButton({ safeStart(ctx, saveContactIntent(e.number)) }) {
                    Icon(Icons.Filled.PersonAdd, null); Spacer(Modifier.width(6.dp)); Text("Save")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ Store.addBlocked(e.number); toast(ctx, "Number blocked") }) {
                    Icon(Icons.Filled.Block, null); Spacer(Modifier.width(6.dp)); Text("Block")
                }
                OutlinedButton({ confirm = true }) {
                    Icon(Icons.Filled.Delete, null, tint = CallRed); Spacer(Modifier.width(6.dp)); Text("Delete")
                }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Delete this call record?") },
            confirmButton = {
                TextButton({
                    confirm = false
                    if (!hasPerm(ctx, Manifest.permission.WRITE_CALL_LOG)) {
                        launcher.launch(arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG))
                    } else scope.launch {
                        val ok = withContext(Dispatchers.IO) { CallLogRepo.delete(ctx, e.id) }
                        if (ok) { state.reload(); onBack() } else toast(ctx, "Could not delete record")
                    }
                }) { Text("Delete", color = CallRed) }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } }
        )
    }
}

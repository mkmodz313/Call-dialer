package com.mkmodz.ultradialer.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallMade
import androidx.compose.material.icons.filled.CallMissed
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneDisabled
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mkmodz.ultradialer.data.Contact
import com.mkmodz.ultradialer.data.LogEntry
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.util.KeyTone
import com.mkmodz.ultradialer.util.formatNumber
import com.mkmodz.ultradialer.util.norm
import com.mkmodz.ultradialer.util.toast
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val KEYS = listOf(
    listOf("1" to "", "2" to "ABC", "3" to "DEF"),
    listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
    listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
    listOf("*" to "", "0" to "+", "#" to ""),
)

private fun t9(name: String): String = name.lowercase().map {
    when (it) {
        in 'a'..'c' -> '2'
        in 'd'..'f' -> '3'
        in 'g'..'i' -> '4'
        in 'j'..'l' -> '5'
        in 'm'..'o' -> '6'
        in 'p'..'s' -> '7'
        in 't'..'v' -> '8'
        in 'w'..'z' -> '9'
        else -> ' '
    }
}.joinToString("")

fun smsIntent(number: String) = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number"))

fun saveContactIntent(number: String) = Intent(Intent.ACTION_INSERT_OR_EDIT).apply {
    type = ContactsContract.Contacts.CONTENT_ITEM_TYPE
    putExtra(ContactsContract.Intents.Insert.PHONE, number)
}

fun openAppInfo(ctx: Context) = safeStart(
    ctx,
    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
)

fun safeStart(ctx: Context, i: Intent) {
    try { ctx.startActivity(i) } catch (e: Exception) { toast(ctx, "No app available for this action") }
}

/** One row of the list that sits above the keypad. */
private sealed interface DItem {
    data class Header(val title: String) : DItem
    data class Log(val e: LogEntry, val contact: Contact?, val title: String?, val whenText: String) : DItem
    data class Person(val c: Contact) : DItem
}


private fun logIcon(t: Int): ImageVector = when (t) {
    CallLog.Calls.INCOMING_TYPE -> Icons.Filled.CallReceived
    CallLog.Calls.OUTGOING_TYPE -> Icons.Filled.CallMade
    CallLog.Calls.MISSED_TYPE -> Icons.Filled.CallMissed
    CallLog.Calls.REJECTED_TYPE -> Icons.Filled.PhoneDisabled
    CallLog.Calls.BLOCKED_TYPE -> Icons.Filled.Block
    else -> Icons.Filled.Call
}

private fun logColor(t: Int): Color = when (t) {
    CallLog.Calls.INCOMING_TYPE -> CallGreen
    CallLog.Calls.OUTGOING_TYPE -> Cyan
    CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE, CallLog.Calls.BLOCKED_TYPE -> CallRed
    else -> Gold
}

/** One row, fully resolved off the main thread (name/contact lookups are done before it reaches the UI). */
private class Built(val rows: List<DItem>, val empty: Boolean)

private class SearchIndex(val contacts: List<Contact>, val digits: Array<String>, val t9s: Array<String>)

// Remembered across tab switches: coming back to the Dialer tab no longer rebuilds the search index / list on the main thread.
@Volatile private var idxMemo: SearchIndex? = null
@Volatile private var rowsMemo: Triple<SearchIndex, List<LogEntry>, List<DItem>>? = null

private fun indexFor(contacts: List<Contact>): SearchIndex {
    val m = idxMemo
    if (m != null && m.contacts === contacts) return m
    return buildIndex(contacts).also { idxMemo = it }
}

private fun firstRows(d: String, idx: SearchIndex, log: List<LogEntry>, lookup: (String) -> Contact?): List<DItem> {
    if (d.isEmpty()) {
        val m = rowsMemo
        if (m != null && m.first === idx && m.second === log) return m.third
    }
    val r = buildRows(d, idx, log, lookup)
    if (d.isEmpty()) rowsMemo = Triple(idx, log, r)
    return r
}

private fun buildIndex(contacts: List<Contact>): SearchIndex {
    val d = Array(contacts.size) { i -> contacts[i].numbers.joinToString("|") { n -> n.filter { it.isDigit() } } }
    val t = Array(contacts.size) { i -> t9(contacts[i].name) }
    return SearchIndex(contacts, d, t)
}

/** Heavy part of the screen: runs on a background thread, never on the key-press path. */
private fun buildRows(d: String, idx: SearchIndex, log: List<LogEntry>, lookup: (String) -> Contact?): List<DItem> {
    val out = ArrayList<DItem>()
    // SimpleDateFormat is not thread-safe, so this background pass owns its own copy.
    val df = SimpleDateFormat("dd MMM, h:mm a", Locale.getDefault())
    fun logRow(e: LogEntry): DItem.Log {
        val c = lookup(e.number)
        val title = e.name?.takeIf { it.isNotBlank() } ?: c?.name?.takeIf { it.isNotBlank() }
        return DItem.Log(e, c, title, df.format(Date(e.date)))
    }
    fun person(c: Contact) = DItem.Person(c)
    if (d.isEmpty()) {
        if (log.isNotEmpty()) {
            out.add(DItem.Header("Recent calls"))
            for (e in log.take(150)) out.add(logRow(e))
        }
        var last = ' '
        for (c in idx.contacts) {
            val ch = c.name.trim().firstOrNull()?.takeIf { it.isLetter() }?.uppercaseChar() ?: '#'
            if (ch != last) {
                last = ch
                out.add(DItem.Header(ch.toString()))
            }
            out.add(person(c))
        }
    } else {
        var n = 0
        val people = ArrayList<Contact>()
        for (i in idx.contacts.indices) {
            if (idx.digits[i].contains(d) || idx.t9s[i].contains(d)) {
                people.add(idx.contacts[i])
                if (++n >= 30) break
            }
        }
        if (people.isNotEmpty()) {
            out.add(DItem.Header("Contacts"))
            for (c in people) out.add(person(c))
        }
        val seen = HashSet<String>()
        val logs = ArrayList<LogEntry>()
        for (e in log) {
            if (e.number.filter { it.isDigit() }.contains(d) && seen.add(norm(e.number))) {
                logs.add(e)
                if (logs.size >= 20) break
            }
        }
        if (logs.isNotEmpty()) {
            out.add(DItem.Header("Recent calls"))
            for (e in logs) out.add(logRow(e))
        }
    }
    return out
}

@Composable
fun DialerScreen(state: AppState, numberProvider: () -> String, onNumber: ((String) -> String) -> Unit) {
    // IMPORTANT: this function must NOT read the number. Only the tiny composables below do,
    // so a key press never recomposes the keypad or the list.
    val ctx = LocalContext.current
    val view = LocalView.current
    val callRaw = rememberCallStarter()
    val call by rememberUpdatedState(callRaw)
    val setNumber by rememberUpdatedState(onNumber)
    val getNumber by rememberUpdatedState(numberProvider)
    val st by rememberUpdatedState(state)
    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) {
            if (Store.keySounds.value) KeyTone.warm()
            formatNumber("03001234567") // loads the number-formatting data once, so the first key is not slow
        }
    }

    val onKey: (String) -> Unit = remember {
        { k ->
            if (Store.keyVibrate.value) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            if (Store.keySounds.value) KeyTone.play(k[0])
            setNumber { it + k }
        }
    }
    val onPlus: () -> Unit = remember { { setNumber { if (it.endsWith("0")) it.dropLast(1) + "+" else it + "+" } } }
    val onBackspace: () -> Unit = remember { { setNumber { it.dropLast(1) } } }
    val onCallClick: () -> Unit = remember {
        {
            val n = getNumber()
            if (n.isEmpty()) {
                // like a real dialer: empty + call = redial the last number
                val last = st.log.firstOrNull { it.type == CallLog.Calls.OUTGOING_TYPE }
                if (last != null) setNumber { last.number }
            } else call(n)
        }
    }
    val onSave: () -> Unit = remember { { val n = getNumber(); if (n.isNotEmpty()) safeStart(ctx, saveContactIntent(n)) } }
    val onRowCall: (String) -> Unit = remember { { n -> call(n) } }

    Column(Modifier.fillMaxSize()) {
        ResultsList(state, numberProvider, onRowCall, Modifier.weight(1f).fillMaxWidth())

        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            NumberDisplay(state, numberProvider)

            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KEYS.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        row.forEach { (k, sub) ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                DialKey(k, sub, onKey, if (k == "0") onPlus else null)
                            }
                        }
                    }
                }
            }

            // Bottom row: save contact | call | delete, each centred under a key column
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp, start = 18.dp, end = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable { onSave() },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.PersonAdd, "Save contact", tint = Cyan, modifier = Modifier.size(22.dp)) }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(Brush.verticalGradient(listOf(Color(0xFF4ADE80), Color(0xFF16A34A))), CircleShape)
                            .border(1.dp, Color.White.copy(0.30f), CircleShape)
                            .clickable { onCallClick() },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.Call, "Call", tint = Color.White, modifier = Modifier.size(26.dp)) }
                }
                BackspaceKey(Modifier.weight(1f), numberProvider, onBackspace)
            }
        }
    }
}

@Composable
private fun BackspaceKey(modifier: Modifier, numberProvider: () -> String, onBackspace: () -> Unit) {
    val empty = numberProvider().isEmpty()
    val tap by rememberUpdatedState(onBackspace)
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        // delete fires on touch-down and repeats while held, like the stock dialer
                        tap()
                        coroutineScope {
                            val rep = launch {
                                delay(400)
                                while (true) { tap(); delay(60) }
                            }
                            tryAwaitRelease()
                            rep.cancel()
                        }
                    })
                },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Filled.Backspace, "Delete", tint = if (empty) Gold.copy(0.3f) else Gold, modifier = Modifier.size(22.dp)) }
    }
}

/** Number line above the keys. Only this small piece recomposes on every key press. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NumberDisplay(state: AppState, numberProvider: () -> String) {
    val ctx = LocalContext.current
    val favs by Store.favorites.collectAsState()
    val number = numberProvider()
    var menu by remember { mutableStateOf(false) }
    val white = textPrimary()
    val shown = remember(number) { formatNumber(number) }
    val matched: Contact? = remember(number, state.contacts) {
        if (number.length >= 3) state.contactFor(number) else null
    }
    Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
        if (number.isNotEmpty()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    shown,
                    fontSize = if (number.length > 14) 20.sp else 26.sp,
                    color = white, textAlign = TextAlign.Center, maxLines = 1,
                    modifier = Modifier.combinedClickable(onClick = {}, onLongClick = { menu = true })
                )
                if (matched != null) Text(matched.name, color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
        if (menu) DropdownMenu(true, { menu = false }) {
            DropdownMenuItem(text = { Text("Copy") }, onClick = {
                menu = false
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("number", number))
                toast(ctx, "Copied")
            })
            DropdownMenuItem(text = { Text("Save to contacts") }, onClick = {
                menu = false; safeStart(ctx, saveContactIntent(number))
            })
            DropdownMenuItem(
                text = {
                    Text(
                        when {
                            matched == null -> "Add to favorites (save contact first)"
                            favs.contains(matched.id.toString()) -> "Remove from favorites"
                            else -> "Add to favorites"
                        }
                    )
                },
                enabled = matched != null,
                onClick = { menu = false; matched?.let { Store.toggleFav(it.id) } }
            )
            DropdownMenuItem(text = { Text("Send message") }, onClick = {
                menu = false; safeStart(ctx, smsIntent(number))
            })
            DropdownMenuItem(text = { Text("Block number") }, onClick = {
                menu = false; Store.addBlocked(number); toast(ctx, "Number blocked")
            })
        }
    }
}

/** History / contacts list. Filtering happens on a background thread and is debounced while typing. */
@Composable
private fun ResultsList(
    state: AppState,
    numberProvider: () -> String,
    onCall: (String) -> Unit,
    modifier: Modifier
) {
    val white = textPrimary()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val log = state.log
    val contacts = state.contacts

    // Everything for the first frame is built right here (cheap), so cached data shows with zero waiting.
    val idx = remember(contacts) { indexFor(contacts) }
    val startDigits = remember(idx, log) {
        // read without subscribing: this screen part must not recompose on every key press
        androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { numberProvider() }.filter { it.isDigit() }
    }
    var built by remember(idx, log) {
        mutableStateOf(Built(firstRows(startDigits, idx, log) { n -> state.contactFor(n) }, false))
    }
    var hasNumber by remember(idx, log) { mutableStateOf(startDigits.isNotEmpty()) }

    LaunchedEffect(idx, log) {
        var shown = startDigits
        snapshotFlow { numberProvider().filter { it.isDigit() } }
            .distinctUntilChanged()
            .collectLatest { d ->
                if (d == shown) return@collectLatest
                // Typing fast cancels the previous search; only the last digit's result is built.
                if (d.isNotEmpty()) delay(200)
                val rows = withContext(Dispatchers.Default) { buildRows(d, idx, log) { n -> state.contactFor(n) } }
                shown = d
                hasNumber = d.isNotEmpty()
                built = Built(rows, rows.isEmpty())
            }
    }
    val rows = built.rows

    Box(modifier) {
        if (rows.isEmpty()) {
            if (state.loaded) {
                Text(
                    if (!state.logOk && !state.contactsOk) "Allow Contacts and Call log permission to see your history here."
                    else if (!hasNumber) "No calls or contacts yet" else "No matches",
                    Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center, color = muted
                )
            }
        } else {
            val listState = rememberLazyListState()
            // jump back to the top whenever the search changes
            LaunchedEffect(hasNumber) { listState.scrollToItem(0) }
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(top = 4.dp, bottom = 4.dp)) {
                items(rows, key = { r ->
                    when (r) {
                        is DItem.Header -> "h:" + r.title
                        is DItem.Log -> "l:" + r.e.id
                        is DItem.Person -> "p:" + r.c.id
                    }
                }, contentType = { r -> r::class }) { it0 ->
                    when (it0) {
                        is DItem.Header -> Text(
                            it0.title, color = Gold, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
                        )
                        is DItem.Log -> {
                            val e = it0.e
                            Row(
                                Modifier.fillMaxWidth().clickable { onCall(e.number) }
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val title = it0.title ?: remember(e.number) { if (e.number.isBlank()) "Unknown" else formatNumber(e.number) }
                                RingAvatar(title, it0.contact?.photo, 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        title,
                                        color = if (e.type == CallLog.Calls.MISSED_TYPE) CallRed else white,
                                        fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(logIcon(e.type), null, tint = logColor(e.type), modifier = Modifier.size(13.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(it0.whenText, color = muted, fontSize = 12.sp, maxLines = 1)
                                    }
                                }
                                Icon(Icons.Filled.Call, "Call", tint = CallGreen, modifier = Modifier.size(20.dp))
                            }
                        }
                        is DItem.Person -> {
                            val c = it0.c
                            Row(
                                Modifier.fillMaxWidth().clickable { onCall(c.numbers.first()) }
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RingAvatar(c.name, c.photo, 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(c.name, color = white, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
                                    Text(remember(c) { formatNumber(c.numbers.first()) }, color = Cyan, fontSize = 12.sp, maxLines = 1)
                                }
                                Icon(Icons.Filled.Call, "Call", tint = CallGreen, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialKey(label: String, sub: String, onKey: (String) -> Unit, onLong: (() -> Unit)? = null) {
    var pressed by remember { mutableStateOf(false) }
    val key by rememberUpdatedState(onKey)
    val long by rememberUpdatedState(onLong)
    val base = textPrimary()
    val dark = isDark()
    val shape = CircleShape
    // Frosted glass disc; lights up pink while the finger is on it.
    val fill = remember(pressed, dark) {
        when {
            pressed -> Brush.verticalGradient(listOf(Color(0xFFFF8CC0).copy(0.55f), Color(0xFFC2185B).copy(0.55f)))
            dark -> Brush.verticalGradient(listOf(Color.White.copy(0.13f), Color.White.copy(0.05f)))
            else -> Brush.verticalGradient(listOf(Color.Black.copy(0.07f), Color.Black.copy(0.03f)))
        }
    }
    val rim = if (pressed) Color(0xFFFF8CC0).copy(0.9f) else if (dark) Color.White.copy(0.16f) else Color.Black.copy(0.10f)
    Box(
        Modifier
            .size(58.dp)
            .clip(shape)
            .background(fill, shape)
            .border(1.dp, rim, shape)
            .pointerInput(Unit) {
                // Every key (including 0) fires the instant the finger touches down; no waiting for release.
                // A long press on 0 then turns that 0 into "+", like the stock dialer.
                detectTapGestures(
                    onPress = {
                        pressed = true
                        key(label)
                        tryAwaitRelease()
                        pressed = false
                    },
                    onLongPress = if (onLong != null) ({ long?.invoke() }) else null
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 24.sp, fontWeight = FontWeight.Light, color = base, lineHeight = 26.sp)
            if (sub.isNotEmpty()) Text(
                sub, fontSize = 8.sp, letterSpacing = 1.5.sp, lineHeight = 9.sp,
                color = base.copy(0.6f)
            ) else Spacer(Modifier.height(9.dp))
        }
    }
}

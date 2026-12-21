package com.mkmodz.ultradialer.ui

import android.Manifest
import android.content.Context
import android.os.Build
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mkmodz.ultradialer.call.CallManager
import com.mkmodz.ultradialer.data.CallLogRepo
import com.mkmodz.ultradialer.data.Contact
import com.mkmodz.ultradialer.data.ContactsRepo
import com.mkmodz.ultradialer.data.DiskCache
import com.mkmodz.ultradialer.data.LogEntry
import com.mkmodz.ultradialer.util.Roles
import com.mkmodz.ultradialer.util.hasPerm
import com.mkmodz.ultradialer.util.formatDuration
import com.mkmodz.ultradialer.util.norm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Holds real device data (contacts + call log). One instance for the whole process: it is loaded when the app
 * process starts (before any screen opens) and kept fresh by content observers, so tabs open instantly.
 */
class AppState private constructor(val ctx: Context) {
    var contacts by mutableStateOf<List<Contact>>(emptyList())
    var log by mutableStateOf<List<LogEntry>>(emptyList())
    var contactsOk by mutableStateOf(hasPerm(ctx, Manifest.permission.READ_CONTACTS))
    var logOk by mutableStateOf(hasPerm(ctx, Manifest.permission.READ_CALL_LOG))

    /** False until the first load has finished, so screens never flash an empty/permission state while loading. */
    var loaded by mutableStateOf(false)

    // number -> contact lookup, so call-log rows resolve names instantly
    private var index: Map<String, Contact> = emptyMap()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()
    private var pendingReload: Job? = null
    private var watchingContacts = false
    private var watchingLog = false

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scheduleReload()
        }
    }

    private fun scheduleReload() {
        pendingReload?.cancel()
        pendingReload = scope.launch {
            delay(300)
            reload()
        }
    }

    private fun watch() {
        try {
            if (contactsOk && !watchingContacts) {
                ctx.contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer)
                watchingContacts = true
            }
            if (logOk && !watchingLog) {
                ctx.contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, observer)
                watchingLog = true
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Called from Application.onCreate. Puts the remembered contacts/history in place straight away (a few ms),
     * so the very first frame already shows everything, then refreshes from the phone in the background.
     */
    fun preload() {
        if (!loaded) {
            val c = DiskCache.loadContacts(ctx)
            val l = DiskCache.loadLog(ctx)
            if (c != null || l != null) {
                val cc = c ?: emptyList()
                index = buildIndex(cc)
                contacts = cc
                log = l ?: emptyList()
                loaded = true
            }
        }
        scope.launch { reload() }
    }

    private fun buildIndex(c: List<Contact>): Map<String, Contact> {
        val idx = HashMap<String, Contact>()
        for (ct in c) for (n in ct.numbers) {
            val k = norm(n)
            if (k.isNotEmpty() && !idx.containsKey(k)) idx[k] = ct
        }
        return idx
    }

    suspend fun ensureLoaded() {
        if (!loaded) reload()
    }

    suspend fun reload() {
        lock.withLock {
            contactsOk = hasPerm(ctx, Manifest.permission.READ_CONTACTS)
            logOk = hasPerm(ctx, Manifest.permission.READ_CALL_LOG)
            val okC = contactsOk
            val okL = logOk
            val result = coroutineScope {
                val cd = async(Dispatchers.IO) {
                    if (okC) runCatching { ContactsRepo.load(ctx) }.getOrDefault(emptyList<Contact>())
                    else emptyList<Contact>()
                }
                val ld = async(Dispatchers.IO) {
                    if (okL) runCatching { CallLogRepo.load(ctx) }.getOrDefault(emptyList<LogEntry>())
                    else emptyList<LogEntry>()
                }
                Pair(cd.await(), ld.await())
            }
            val c = result.first
            val l = result.second
            // Only touch the screen when something really changed, so a background refresh never flickers.
            val contactsChanged = c != contacts
            val logChanged = l != log
            if (contactsChanged) {
                index = buildIndex(c)
                contacts = c
            }
            if (logChanged) log = l
            loaded = true
            watch()
            if (contactsChanged || logChanged) {
                withContext(Dispatchers.IO) {
                    if (contactsChanged) DiskCache.saveContacts(ctx, c)
                    if (logChanged) DiskCache.saveLog(ctx, l)
                }
            }
        }
    }

    fun contactFor(number: String): Contact? {
        val k = norm(number)
        return if (k.isEmpty()) null else index[k]
    }

    fun nameFor(number: String): String? = contactFor(number)?.name

    companion object {
        @Volatile
        private var inst: AppState? = null

        fun get(c: Context): AppState = inst ?: synchronized(this) {
            inst ?: AppState(c.applicationContext).also { inst = it }
        }
    }
}

sealed interface Overlay {
    object None : Overlay
    object Blocked : Overlay
    object Settings : Overlay
    data class Detail(val id: Long) : Overlay
    data class Log(val entry: LogEntry) : Overlay
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Dialer("Dialer", Icons.Filled.Dialpad),
    Recents("Recents", Icons.Filled.History),
    Contacts("Contacts", Icons.Filled.Contacts),
    Favorites("Favorites", Icons.Filled.Star),
    Studio("Studio", Icons.Filled.Palette),
}

private fun requiredPerms(): List<String> {
    val l = mutableListOf(
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.WRITE_CALL_LOG,
        Manifest.permission.CALL_PHONE,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.ANSWER_PHONE_CALLS,
    )
    if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
    return l
}

@Composable
fun MainApp(prefill: String?, onPrefillUsed: () -> Unit) {
    val ctx = LocalContext.current
    val state = remember { AppState.get(ctx) }
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var dialNumber by rememberSaveable { mutableStateOf("") }
    var overlay by remember { mutableStateOf<Overlay>(Overlay.None) }
    var isDefault by remember { mutableStateOf(Roles.isDefaultDialer(ctx)) }
    var askRole by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = Roles.isDefaultDialer(ctx)
        askRole = false
        if (!isDefault) showHelp = true
        scope.launch { state.reload() }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        scope.launch { state.reload() }
        isDefault = Roles.isDefaultDialer(ctx)
        askRole = !isDefault
    }

    // First launch: ask for every permission, then ask to become the default phone app.
    LaunchedEffect(Unit) {
        state.ensureLoaded()
        val missing = requiredPerms().filter { !hasPerm(ctx, it) }
        if (missing.isNotEmpty()) permLauncher.launch(missing.toTypedArray())
        else askRole = !Roles.isDefaultDialer(ctx)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isDefault = Roles.isDefaultDialer(ctx)
        // Data is kept fresh by content observers; only reload here if a permission was granted/revoked meanwhile.
        if (state.contactsOk != hasPerm(ctx, Manifest.permission.READ_CONTACTS) ||
            state.logOk != hasPerm(ctx, Manifest.permission.READ_CALL_LOG)
        ) scope.launch { state.reload() }
    }
    LaunchedEffect(prefill) {
        if (prefill != null) {
            dialNumber = prefill
            tab = 0
            onPrefillUsed()
        }
    }
    BackHandler(overlay != Overlay.None) { overlay = Overlay.None }

    Backdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            contentWindowInsets = WindowInsets(0),
            topBar = {
                Column {
                    TopBar(onBlocked = { overlay = Overlay.Blocked }, onSettings = { overlay = Overlay.Settings })
                    ReturnToCallBar()
                    if (!isDefault) DefaultBanner { roleLauncher.launch(Roles.dialerIntent(ctx)) }
                }
            },
            bottomBar = { NavBar(tab) { tab = it } },
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (tab) {
                    0 -> DialerScreen(state, { dialNumber }) { f -> dialNumber = f(dialNumber) }
                    1 -> RecentsScreen(state) { overlay = Overlay.Log(it) }
                    2 -> ContactsScreen(state) { overlay = Overlay.Detail(it) }
                    3 -> FavoritesScreen(state) { overlay = Overlay.Detail(it) }
                    else -> StudioScreen(state)
                }
            }
        }

        if (overlay != Overlay.None) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                Backdrop {
                    when (val o = overlay) {
                        is Overlay.Blocked -> BlockedScreen(state) { overlay = Overlay.None }
                        is Overlay.Settings -> SettingsScreen(state) { overlay = Overlay.None }
                        is Overlay.Detail -> ContactDetailScreen(state, o.id) { overlay = Overlay.None }
                        is Overlay.Log -> LogDetailScreen(state, o.entry) { overlay = Overlay.None }
                        else -> {}
                    }
                }
            }
        }

        if (showHelp && !isDefault) {
            AlertDialog(
                onDismissRequest = { showHelp = false },
                title = { Text("Android blocked the request") },
                text = {
                    Text(
                        "If you saw \"App was denied access to be default Phone app\", Android is blocking apps " +
                            "installed outside the Play Store.\n\n" +
                            "1. Tap \"Open app info\".\n" +
                            "2. Tap the 3-dot menu (top right) and choose \"Allow restricted settings\".\n" +
                            "3. Come back here and tap the gold banner to set MKMODZ as default.\n\n" +
                            "Until then, calls use your phone's normal call screen, so custom backgrounds cannot show."
                    )
                },
                confirmButton = { TextButton({ showHelp = false; openAppInfo(ctx) }) { Text("Open app info") } },
                dismissButton = { TextButton({ showHelp = false }) { Text("Close") } }
            )
        }

        if (askRole && !isDefault) {
            AlertDialog(
                onDismissRequest = { askRole = false },
                title = { Text("Set MKMODZ as default phone app") },
                text = {
                    Text(
                        "Choose MKMODZ as your default Phone app so every incoming and outgoing call opens here " +
                            "with your custom call screens and blocking. Your phone's old dialer will stop handling calls."
                    )
                },
                confirmButton = {
                    TextButton({ roleLauncher.launch(Roles.dialerIntent(ctx)) }) { Text("Set as default") }
                },
                dismissButton = { TextButton({ askRole = false }) { Text("Later") } }
            )
        }
    }
}

/** Green bar shown while a call is going on: live timer, tap to go back to the call screen. */
@Composable
private fun ReturnToCallBar() {
    val ctx = LocalContext.current
    val calls by CallManager.calls.collectAsState()
    val c = calls.firstOrNull { it.state != android.telecom.Call.STATE_DISCONNECTED } ?: return
    var now by remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    val active = c.state == android.telecom.Call.STATE_ACTIVE && c.connectMs > 0
    LaunchedEffect(active, c.connectMs) {
        while (active) {
            val t = System.currentTimeMillis()
            now = t
            delay(1000L - (t - c.connectMs).coerceAtLeast(0L) % 1000L + 15L)
        }
    }
    val label = when {
        c.state == android.telecom.Call.STATE_RINGING -> "Incoming call"
        active -> formatDuration(((now - c.connectMs) / 1000).coerceAtLeast(0))
        c.state == android.telecom.Call.STATE_HOLDING -> "On hold"
        else -> "Calling…"
    }
    val who = c.name ?: if (c.number.isBlank()) "Unknown" else com.mkmodz.ultradialer.util.formatNumber(c.number)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(50))
            .background(CallGreen.copy(0.9f))
            .clickable { safeStart(ctx, android.content.Intent(ctx, com.mkmodz.ultradialer.call.InCallActivity::class.java)) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Dialpad, null, tint = Color.White, modifier = Modifier.padding(end = 8.dp))
        Text(who, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f))
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun DefaultBanner(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Gold.copy(0.18f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Not your default phone app. Tap to set MKMODZ as default.",
            color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun TopBar(onBlocked: () -> Unit, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(com.mkmodz.ultradialer.R.drawable.logo_mkmodz),
                contentDescription = "MKMODZ",
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                alignment = Alignment.CenterStart,
                modifier = Modifier.height(40.dp).aspectRatio(1200f / 320f)
            )
            Text(
                "ULTRA DIALER PRO",
                style = androidx.compose.ui.text.TextStyle(
                    brush = androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFFFFE9A8), Color(0xFFFFB347), Color(0xFFFF7EB6))),
                    fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp
                ),
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        IconButton(onBlocked) { Icon(Icons.Filled.Block, "Blocked numbers", tint = MaterialTheme.colorScheme.onBackground) }
        IconButton(onSettings) { Icon(Icons.Filled.Settings, "Settings", tint = MaterialTheme.colorScheme.onBackground) }
    }
}

@Composable
private fun NavBar(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.97f))
            .navigationBarsPadding()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        Tab.values().forEachIndexed { i, t ->
            val col = if (i == selected) Gold else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                Modifier
                    .weight(1f)
                    .clickable { onSelect(i) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(t.icon, t.label, tint = col)
                Text(t.label, fontSize = 10.sp, color = col)
            }
        }
    }
}

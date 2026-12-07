package com.mkmodz.ultradialer.call

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile
import com.mkmodz.ultradialer.data.ContactsRepo
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.util.hasPerm
import kotlinx.coroutines.flow.MutableStateFlow

data class CallUi(
    val call: Call,
    val state: Int,
    val number: String,
    val name: String?,
    val photo: String?,
    val incoming: Boolean,
    val connectMs: Long,
    val canHold: Boolean,
)

/** Bridges the Telecom framework's Call objects to Compose-observable state. */
@Suppress("DEPRECATION")
object CallManager {
    var service: InCallService? = null
    val calls = MutableStateFlow<List<CallUi>>(emptyList())
    val audio = MutableStateFlow<CallAudioState?>(null)

    private val raw = mutableListOf<Call>()
    private val incomingSet = mutableSetOf<Call>()
    // number -> (name, photo); NONE = looked up, not a saved contact. Filled without ever blocking the main thread.
    private val nameCache = java.util.concurrent.ConcurrentHashMap<String, Any>()
    private val NONE = Any()
    private val pendingLookups = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val lookupThread = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    // Some phones report connectTimeMillis = 0 for a connected call; then the timer is counted from when we saw it connect.
    private val activeAt = HashMap<Call, Long>()

    private val cb = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) = refresh()
        override fun onDetailsChanged(call: Call, details: Call.Details) = refresh()
    }

    fun add(call: Call) {
        raw.add(call)
        if (call.state == Call.STATE_RINGING) incomingSet.add(call)
        call.registerCallback(cb)
        refresh()
    }

    fun remove(call: Call) {
        call.unregisterCallback(cb)
        raw.remove(call)
        incomingSet.remove(call)
        activeAt.remove(call)
        refresh()
    }

    fun refresh() {
        calls.value = raw.map { toUi(it) }
        try { (service as? MkInCallService)?.refreshNotification() } catch (_: Throwable) {}
    }

    /**
     * Name + photo for a number. Answers at once from the contact list that is already in memory; only a number that
     * is not in that list is looked up in the phone's contact database, on a background thread (the old version did
     * that query on the main thread for every call update, which froze the call screen).
     */
    @Suppress("UNCHECKED_CAST")
    private fun contactInfo(ctx: android.content.Context, number: String): Pair<String, String?>? {
        val hit = nameCache[number]
        if (hit != null) return if (hit === NONE) null else hit as Pair<String, String?>
        val known = try { com.mkmodz.ultradialer.ui.AppState.get(ctx).contactFor(number) } catch (_: Throwable) { null }
        if (known != null) {
            val p = Pair(known.name, known.photoBig ?: known.photo)
            nameCache[number] = p
            return p
        }
        if (pendingLookups.add(number)) {
            lookupThread.execute {
                val found = try { ContactsRepo.lookup(ctx, number) } catch (_: Throwable) { null }
                nameCache[number] = found ?: NONE
                pendingLookups.remove(number)
                mainHandler.post { refresh() }
            }
        }
        return null
    }

    /**
     * Wall-clock moment the call was answered. Telecom's own value is used only when it looks sane; some phones report
     * 0, a time in the future or a nonsense number, which left the timer stuck or blank. Then the moment this app
     * first saw the call connected is used instead.
     */
    private fun connectedAt(c: Call): Long {
        val now = System.currentTimeMillis()
        val t = c.details?.connectTimeMillis ?: 0L
        if (t in 1L..(now + 5_000L) && now - t < 24L * 3600_000L) return t
        return if (c.state == Call.STATE_ACTIVE || c.state == Call.STATE_HOLDING) activeAt.getOrPut(c) { now } else 0L
    }

    private fun toUi(c: Call): CallUi {
        val number = c.details?.handle?.schemeSpecificPart ?: ""
        val ctx = Store.context()
        var info: Pair<String, String?>? = null
        if (number.isNotEmpty() && ctx != null && hasPerm(ctx, android.Manifest.permission.READ_CONTACTS)) {
            info = contactInfo(ctx, number)
        }
        val incoming = incomingSet.contains(c) ||
            (Build.VERSION.SDK_INT >= 29 && c.details?.callDirection == Call.Details.DIRECTION_INCOMING)
        return CallUi(
            call = c,
            state = c.state,
            number = number,
            name = info?.first,
            photo = info?.second,
            incoming = incoming,
            connectMs = connectedAt(c),
            canHold = c.details?.can(Call.Details.CAPABILITY_HOLD) == true,
        )
    }

    fun answer(c: Call) = c.answer(VideoProfile.STATE_AUDIO_ONLY)
    fun reject(c: Call) {
        if (c.state == Call.STATE_RINGING) c.reject(false, null) else c.disconnect()
    }

    fun end(c: Call) = c.disconnect()
    fun hold(c: Call, hold: Boolean) = if (hold) c.hold() else c.unhold()
    fun mute(m: Boolean) { service?.setMuted(m) }
    fun route(r: Int) { service?.setAudioRoute(r) }
    fun dtmf(c: Call, ch: Char, start: Boolean) = if (start) c.playDtmfTone(ch) else c.stopDtmfTone()
}

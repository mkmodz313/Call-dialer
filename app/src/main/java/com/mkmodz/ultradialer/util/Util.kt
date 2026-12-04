package com.mkmodz.ultradialer.util

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.util.Locale

fun hasPerm(ctx: Context, p: String) =
    ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

/** Normalised key for comparing phone numbers (digits only, last 10). */
fun norm(n: String): String {
    val d = n.filter { it.isDigit() }
    return if (d.length > 10) d.takeLast(10) else d
}

private val fmtCache = java.util.concurrent.ConcurrentHashMap<String, String>()

/** Phone-number formatting is slow, so every result is remembered: scrolling a list never formats twice. */
fun formatNumber(n: String): String {
    if (n.isEmpty() || n.any { it == '*' || it == '#' }) return n
    fmtCache[n]?.let { return it }
    val out = try {
        PhoneNumberUtils.formatNumber(n, Locale.getDefault().country) ?: n
    } catch (e: Exception) {
        n
    }
    if (fmtCache.size > 5000) fmtCache.clear()
    fmtCache[n] = out
    return out
}

/** Always plain 0-9 digits (Locale.US), whatever language the phone is set to, so the timer can never come out blank. */
fun formatDuration(sec: Long): String =
    if (sec >= 3600) String.format(Locale.US, "%d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60)
    else String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)

object Roles {
    fun isDefaultDialer(ctx: Context): Boolean = try {
        ctx.getSystemService(TelecomManager::class.java).defaultDialerPackage == ctx.packageName
    } catch (e: Exception) {
        false
    }

    fun isScreening(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
            } catch (e: Exception) {
                false
            }
        } else false

    fun dialerIntent(ctx: Context): Intent =
        if (Build.VERSION.SDK_INT >= 29) {
            ctx.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_DIALER)
        } else {
            Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, ctx.packageName)
        }

    fun screeningIntent(ctx: Context): Intent? =
        if (Build.VERSION.SDK_INT >= 29)
            ctx.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
        else null
}

object Dialer {
    fun accounts(ctx: Context): List<PhoneAccountHandle> = try {
        if (hasPerm(ctx, Manifest.permission.READ_PHONE_STATE))
            ctx.getSystemService(TelecomManager::class.java).callCapablePhoneAccounts
        else emptyList()
    } catch (e: SecurityException) {
        emptyList()
    }

    /** SIM to use without asking: chosen SIM, else the system default, else the first one. */
    fun resolveAccount(ctx: Context, pref: String): PhoneAccountHandle? {
        val acc = accounts(ctx)
        if (pref != "auto" && pref != "ask") {
            val chosen = acc.firstOrNull { it.id == pref }
            if (chosen != null) return chosen
        }
        val def: PhoneAccountHandle? = try {
            if (hasPerm(ctx, Manifest.permission.READ_PHONE_STATE))
                ctx.getSystemService(TelecomManager::class.java).getDefaultOutgoingPhoneAccount("tel")
            else null
        } catch (e: Exception) {
            null
        }
        return def ?: acc.firstOrNull()
    }

    fun label(ctx: Context, h: PhoneAccountHandle, index: Int): String = try {
        ctx.getSystemService(TelecomManager::class.java).getPhoneAccount(h)?.label?.toString()
            ?: "SIM ${index + 1}"
    } catch (e: Exception) {
        "SIM ${index + 1}"
    }

    @Volatile private var lastCallAt = 0L

    fun call(ctx: Context, number: String, handle: PhoneAccountHandle?) {
        // A second tap (or a double tap) must never start a second call: the network can drop the first one.
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastCallAt < 3000) return
        lastCallAt = now
        val tm = ctx.getSystemService(TelecomManager::class.java)
        val extras = Bundle()
        if (handle != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
        try {
            tm.placeCall(Uri.fromParts("tel", number, null), extras)
        } catch (e: SecurityException) {
            toast(ctx, "Calling permission is required")
        } catch (e: Exception) {
            toast(ctx, "Unable to place call: ${e.message}")
        }
    }
}

/** Dial-pad key tones like a real phone dialer. */
object KeyTone {
    @Volatile private var gen: ToneGenerator? = null

    /** Builds the tone generator ahead of time, so the first key press does not stall. */
    fun warm() {
        try {
            if (gen == null) gen = ToneGenerator(AudioManager.STREAM_DTMF, 70)
        } catch (e: Exception) {
        }
    }

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()

    fun play(ch: Char) {
        worker.execute { playNow(ch) }
    }

    private fun playNow(ch: Char) {
        try {
            if (gen == null) gen = ToneGenerator(AudioManager.STREAM_DTMF, 70)
            val t = when (ch) {
                '0' -> ToneGenerator.TONE_DTMF_0
                '1' -> ToneGenerator.TONE_DTMF_1
                '2' -> ToneGenerator.TONE_DTMF_2
                '3' -> ToneGenerator.TONE_DTMF_3
                '4' -> ToneGenerator.TONE_DTMF_4
                '5' -> ToneGenerator.TONE_DTMF_5
                '6' -> ToneGenerator.TONE_DTMF_6
                '7' -> ToneGenerator.TONE_DTMF_7
                '8' -> ToneGenerator.TONE_DTMF_8
                '9' -> ToneGenerator.TONE_DTMF_9
                '*' -> ToneGenerator.TONE_DTMF_S
                '#' -> ToneGenerator.TONE_DTMF_P
                else -> return
            }
            gen?.startTone(t, 110)
        } catch (e: Exception) {
        }
    }
}

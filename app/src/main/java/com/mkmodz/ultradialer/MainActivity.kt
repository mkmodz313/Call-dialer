package com.mkmodz.ultradialer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.mkmodz.ultradialer.call.CallManager
import com.mkmodz.ultradialer.call.InCallActivity
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.ui.MainApp
import com.mkmodz.ultradialer.ui.MkTheme

class MainActivity : ComponentActivity() {
    private val pending = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        handle(intent)
        if (savedInstanceState == null) openCallIfActive()
        setContent {
            val t by Store.theme.collectAsState()
            val dark = when (t) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            DisposableEffect(dark) {
                val clear = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            MkTheme(dark) { MainApp(pending.value) { pending.value = null } }
        }
    }

    /** A call is still going on: show the call screen again (e.g. the app was closed and opened during a call). */
    private fun openCallIfActive() {
        if (CallManager.calls.value.isEmpty() || InCallActivity.alive) return
        // user just pressed Back on the call screen on purpose: do not pull them straight back in
        if (android.os.SystemClock.elapsedRealtime() - InCallActivity.closedAt < 2500) return
        try {
            startActivity(Intent(this, InCallActivity::class.java))
        } catch (_: Exception) {
        }
    }

    override fun onRestart() {
        super.onRestart()
        openCallIfActive()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        val d = i?.data
        if (d != null && d.scheme == "tel") pending.value = d.schemeSpecificPart
    }
}

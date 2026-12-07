package com.mkmodz.ultradialer.call

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.mkmodz.ultradialer.data.Store
import com.mkmodz.ultradialer.ui.InCallScreen
import com.mkmodz.ultradialer.ui.MkTheme

class InCallActivity : ComponentActivity() {
    companion object {
        @Volatile var alive = false
        @Volatile var closedAt = 0L
    }

    override fun onDestroy() {
        alive = false
        closedAt = android.os.SystemClock.elapsedRealtime()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        alive = true
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MkTheme(dark = true) {
                InCallScreen(onFinish = { finishAndRemoveTask() })
            }
        }
    }
}

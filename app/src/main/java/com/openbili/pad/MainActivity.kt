@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.openbili.pad

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openbili.pad.ui.AppRoot
import com.openbili.pad.ui.theme.BiliTheme

class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 听小窗：离开 App 且正在播放 → 自动弹出；回到 App → 自动收起（对齐原生）
        lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onStop(owner: androidx.lifecycle.LifecycleOwner) {
                val enabled = com.openbili.pad.playback.ListenWindowPrefs.isEnabled()
                val playing = com.openbili.pad.playback.PlaybackController.isActive()
                val canDraw = com.openbili.pad.playback.ListenWindowService.canDraw(this@MainActivity)
                android.util.Log.i(
                    "ListenWindow",
                    "onStop enabled=$enabled playing=$playing canDraw=$canDraw",
                )
                if (enabled && playing) {
                    com.openbili.pad.playback.ListenWindowService.start(this@MainActivity)
                }
            }

            override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                com.openbili.pad.playback.ListenWindowService.stop(this@MainActivity)
            }
        })
        // 后台播放需要通知（Android 13+）；拒绝也不影响音频继续
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val granted = checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) {
                runCatching {
                    notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        enableEdgeToEdge()
        com.openbili.pad.ui.theme.AppearancePrefs.init(this)
        setContent {
            val appearance by com.openbili.pad.ui.theme.AppearancePrefs.mode
                .collectAsStateWithLifecycle()
            BiliTheme(mode = appearance) {
                AppRoot()
            }
        }
    }

}

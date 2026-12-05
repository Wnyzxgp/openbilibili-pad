@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.openbili.pad.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast

/**
 * 「听小窗」入口：有悬浮窗权限就直接开，没有就引导去系统设置授权。
 * 授权回来后用户再点一次即可。
 */
fun launchListenWindow(context: Context) {
    android.util.Log.i("ListenWindow", "tap, canDraw=${ListenWindowService.canDraw(context)}")
    if (ListenWindowService.canDraw(context)) {
        val ok = ListenWindowService.start(context)
        Toast.makeText(
            context,
            if (ok) "已开启悬浮窗：切出 App 也会继续播放" else "悬浮窗开启失败",
            Toast.LENGTH_SHORT,
        ).show()
        return
    }
    Toast.makeText(context, "请先允许「显示在其他应用上层」，再点一次「悬浮窗」", Toast.LENGTH_LONG).show()
    runCatching {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

package com.openbili.pad.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * 仅包在 debug 源集，因此 release APK 里不存在这个组件。
 *
 * 用法（必须带 -p com.openbili.pad）：
 *   adb shell am broadcast -a com.openbili.pad.DEBUG -p com.openbili.pad \
 *     --es host api.bilibili.com --es path /x/player/wbi/playurl --es param "qn=80" \
 *     --el delayMs 5000 --ez fail true --ei hits 1
 *   --es param 可写单条 key=value（多个用逗号分隔），或用 --esa param "qn=80","foo=1" 传数组。
 *   --es match 仍保留 URL 子串匹配。
 *   adb shell am broadcast -a com.openbili.pad.DEBUG -p com.openbili.pad --ez clear true
 */
class DebugControlReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getBooleanExtra("clear", false)) {
            DebugHooks.clear()
            Log.i("DebugHooks", "rules cleared")
            return
        }
        val host = intent.getStringExtra("host").orEmpty()
        val path = intent.getStringExtra("path").orEmpty()
        val match = intent.getStringExtra("match").orEmpty()
        if (host.isEmpty() && path.isEmpty() && match.isEmpty()) return

        // 兼容 --es（String）、--esa（String[]）；类型不符时拒绝规则，避免静默放宽匹配条件
        val rawParam = intent.extras?.get("param")
        val rawParams: List<String> = when (rawParam) {
            null -> emptyList()
            is String -> listOf(rawParam)
            is Array<*> -> rawParam.filterIsInstance<String>()
            else -> {
                Log.w("DebugHooks", "param extra has unsupported type: ${rawParam.javaClass.name}")
                return
            }
        }
        val params = DebugParamParser.parse(rawParams)
        if (rawParams.isNotEmpty() && params.isEmpty()) {
            Log.w("DebugHooks", "invalid param extra (expect key=value): $rawParams")
            return
        }
        val rule = DebugRule(
            match = match,
            host = host,
            path = path,
            params = params,
            delayMs = intent.getLongExtra("delayMs", 0L),
            fail = intent.getBooleanExtra("fail", false),
            hits = intent.getIntExtra("hits", 0).coerceAtLeast(0),
        )
        DebugHooks.addRule(rule)
        Log.i("DebugHooks", "add rule host=$host path=$path match=$match params=$params " +
            "delayMs=${rule.delayMs} fail=${rule.fail} hits=${rule.hits}")
    }
}

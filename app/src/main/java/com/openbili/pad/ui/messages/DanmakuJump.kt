package com.openbili.pad.ui.messages

internal data class DanmakuJump(val bvid: String, val startMs: Long, val page: Int)

private fun queryParam(query: String, name: String): String? =
    query.split('&')
        .firstOrNull { it.substringBefore('=') == name }
        ?.substringAfter('=', "")
        ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }

/**
 * 解析点赞消息里的弹幕定位：uri 形如
 * `https://www.bilibili.com/video/BV.../?dm_progress=<毫秒>&p=<分P>`。
 * 返回提前 3 秒的起播位置，保证弹幕能在播放几秒内出现。
 */
internal fun parseDanmakuJump(uri: String): DanmakuJump? {
    val bvid = Regex("video/(BV[0-9A-Za-z]+)").find(uri)?.groupValues?.getOrNull(1) ?: return null
    val query = uri.substringAfter('?', "")
    val danmakuMs = queryParam(query, "dm_progress")?.toLongOrNull() ?: 0L
    if (danmakuMs <= 0L) return null
    val page = (queryParam(query, "p")?.toIntOrNull() ?: 1).coerceAtLeast(1)
    return DanmakuJump(bvid, (danmakuMs - 3_000L).coerceAtLeast(0L), page)
}

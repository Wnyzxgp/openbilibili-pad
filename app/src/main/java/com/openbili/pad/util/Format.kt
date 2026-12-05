package com.openbili.pad.util

import java.util.Locale

/** 播放量/弹幕数：12345 -> 1.2万，123456789 -> 1.2亿 */
fun formatCount(count: Long): String = when {
    count >= 100_000_000L -> String.format(Locale.CHINA, "%.1f亿", count / 100_000_000.0)
    count >= 10_000L -> String.format(Locale.CHINA, "%.1f万", count / 10_000.0)
    else -> count.toString()
}

/** 时长：1140 -> 19:00 */
fun formatDuration(seconds: Int): String {
    if (seconds <= 0) return ""
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) String.format(Locale.CHINA, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.CHINA, "%d:%02d", m, s)
}

/** 评论时间：刚刚 / x分钟前 / x小时前 / x天前 / 具体日期 */
fun formatRelativeTime(epochSeconds: Long): String {
    if (epochSeconds <= 0) return ""
    val diff = System.currentTimeMillis() / 1000 - epochSeconds
    return when {
        diff < 60 -> "刚刚"
        diff < 3600 -> "${diff / 60}分钟前"
        diff < 86_400 -> "${diff / 3600}小时前"
        diff < 30L * 86_400 -> "${diff / 86_400}天前"
        else -> {
            val date = java.util.Date(epochSeconds * 1000)
            java.text.SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(date)
        }
    }
}

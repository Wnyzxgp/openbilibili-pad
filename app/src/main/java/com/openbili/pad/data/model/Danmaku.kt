package com.openbili.pad.data.model

/** 一条弹幕 */
data class DanmakuItem(
    val timeMs: Long,
    /** 1-3 滚动，4 底部，5 顶部 */
    val mode: Int,
    val color: Int,
    val text: String,
) {
    val isScroll: Boolean get() = mode in 1..3
}

/** 字幕轨道（来自 x/player/v2 的 subtitle.subtitles） */
data class SubtitleTrack(
    val lan: String,
    val label: String,
    val url: String,
)

/** 单条字幕 */
data class SubtitleCue(
    val from: Double,
    val to: Double,
    val text: String,
)
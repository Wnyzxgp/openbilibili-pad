package com.openbili.pad.ui.video

/**
 * 选择进入视频页时播放哪个分 P：
 * 显式指定（下载列表进入）> 云端观看历史 > 本地记录 > 当前状态 > 首页。
 *
 * 抽成纯函数便于单测覆盖优先级与「指定 cid 不存在」等边界。
 */
object PlaybackCidSelector {

    fun select(
        initialCid: Long,
        cloudCid: Long?,
        localCid: Long,
        currentCid: Long,
        pageCids: List<Long>,
    ): Long {
        val preferred = when {
            initialCid > 0L -> initialCid
            cloudCid != null && cloudCid > 0L -> cloudCid
            localCid > 0L -> localCid
            else -> 0L
        }
        return pageCids.firstOrNull { it == preferred }
            ?: pageCids.firstOrNull { it == currentCid }
            ?: pageCids.firstOrNull()
            ?: 0L
    }

    /** 被赞弹幕消息里的 `p` 是 1 起的分P序号；越界返回 0，交给常规选择。 */
    fun cidAtPage(initialPage: Int, pageCids: List<Long>): Long =
        pageCids.getOrNull(initialPage - 1)?.takeIf { initialPage > 0 } ?: 0L
}
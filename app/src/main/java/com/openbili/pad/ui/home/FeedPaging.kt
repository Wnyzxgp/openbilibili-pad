package com.openbili.pad.ui.home

import com.openbili.pad.data.model.VideoCard

internal data class FeedPageMerge(
    val items: List<VideoCard>,
    val added: Int,
    val endReached: Boolean,
)

/**
 * 合并下一页时以「当前有效列表」为基准：
 * - 过滤本次会话内已成功负反馈的 bvid，避免旧快照把卡片重新带回来；
 * - 过滤重复 bvid；
 * - 没有任何新增时视为到底，避免对全隐藏/空页无限请求。
 */
internal fun mergeFeedPage(
    live: List<VideoCard>,
    hiddenBvids: Set<String>,
    more: List<VideoCard>,
): FeedPageMerge {
    val existing = live.mapTo(HashSet(live.size)) { it.bvid }
    val fresh = more.filter { card ->
        card.bvid.isNotBlank() && card.bvid !in hiddenBvids && card.bvid !in existing
    }
    return FeedPageMerge(
        items = live + fresh,
        added = fresh.size,
        endReached = more.isEmpty() || fresh.isEmpty(),
    )
}

/** 菜单操作结果只允许回写到发起它的那一次菜单会话。 */
internal fun menuSessionMatches(current: FeedMenuState, session: Int): Boolean =
    session > 0 && current.session == session

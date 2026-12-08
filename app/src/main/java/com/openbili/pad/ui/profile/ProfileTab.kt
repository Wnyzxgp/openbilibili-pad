package com.openbili.pad.ui.profile

/** 个人主页 Tab；顺序即显示顺序（B 站空间 Tab 在前，历史/稍后再看在其后） */
enum class ProfileTab(val label: String) {
    Posts("投稿"),
    Favorite("收藏夹"),
    Bangumi("追番"),
    History("历史记录"),
    WatchLater("稍后再看"),
    ;

    companion object {
        fun fromIndex(index: Int): ProfileTab = entries.getOrElse(index) { Posts }
    }
}

/** 投稿 Tab 的排序；[api] 是 B 站空间投稿接口的 order 参数 */
enum class ProfilePostOrder(val label: String, val api: String) {
    Latest("最新", "pubdate"),
    MostPlayed("最多播放", "click"),
    MostFavorited("最多收藏", "stow"),
}

/** 投稿网格是否应自动加载下一页：出错后不自动重试，只能点「重试」 */
fun shouldAutoLoadMorePosts(
    nearEnd: Boolean,
    end: Boolean,
    loading: Boolean,
    error: String?,
): Boolean = nearEnd && !end && !loading && error == null

package com.openbili.pad.data.model

/** 动态流条目（简化版：只保留展示需要的字段） */
data class DynamicItem(
    val id: String,
    val type: String,
    /** 作者 mid；解析不到时为 0（头像/名称不可点跳空间） */
    val authorMid: Long = 0L,
    val authorName: String,
    val authorFace: String,
    val pubTime: String,
    /** 展示用正文：desc.text，空时退到 opus 摘要 / 标题（列表与详情统一用这一个字段） */
    val text: String,
    val videoBvid: String = "",
    val videoTitle: String = "",
    val videoCover: String = "",
    val imageCover: String = "",
    /** 全部图片（详情页用） */
    val imageUrls: List<String> = emptyList(),
    /** 专栏 / 直播 / 番剧 / 合集 / 通用卡片的标题与封面（R14-13） */
    val link: DynamicLink = DynamicLink(),
    /** 被转发的原动态（网页 orig / 原生 MdlDynForward.item） */
    val orig: DynamicOrig? = null,
    val commentCount: Int = 0,
    val likeCount: Int = 0,
    /** 当前账号是否已点赞（来自 module_stat.like.status） */
    val liked: Boolean = false,
    val forwardCount: Int = 0,
    /** 评论区参数（来自 basic：视频动态是视频评论、图文动态是 opus 评论） */
    val commentType: Int = 0,
    val commentId: String = "",
) {
    val isForward: Boolean get() = orig != null
}

/**
 * 非视频、非图片的主体（专栏 / 直播推荐 / 番剧 / 合集 / 通用分享卡片）。
 * 标题和封面都为空时表示没有，卡片不渲染这一块。
 */
data class DynamicLink(
    val title: String = "",
    val cover: String = "",
    /** 番剧 season_id；其余为 0 */
    val seasonId: Long = 0L,
    /** 直播推荐的 room_id；其余为 0 */
    val roomId: Long = 0L,
) {
    val isEmpty: Boolean get() = title.isBlank() && cover.isBlank()
}

/** 被转发的原动态（网页 orig / 原生 MdlDynForward.item） */
data class DynamicOrig(
    /** 原动态 id_str；番剧等类型可能没有，为空时卡片不能进入动态详情 */
    val id: String = "",
    /** DYNAMIC_TYPE_*，用于决定跳转目标与展示样式 */
    val type: String = "",
    val authorMid: Long = 0L,
    val authorName: String = "",
    val authorFace: String = "",
    val text: String = "",
    val imageUrls: List<String> = emptyList(),
    val videoBvid: String = "",
    val videoTitle: String = "",
    val videoCover: String = "",
    /** 专栏 / 番剧 / 直播 / 合集等非视频主体的标题与封面 */
    val title: String = "",
    val cover: String = "",
    /** 番剧：season_id；直播：room_id；其余为 0 */
    val seasonId: Long = 0L,
    val roomId: Long = 0L,
    /** 原动态已删除或不可见 */
    val unavailable: Boolean = false,
    /** 不可见时服务端给的说明，例如「源动态已被作者删除」 */
    val unavailableTips: String = "",
)

/** 空间动态一页；offset 为下一页游标，空串表示没有更多 */
data class DynamicPage(
    val items: List<DynamicItem> = emptyList(),
    val offset: String = "",
    val hasMore: Boolean = false,
)

/** 消息中心条目（回复 / 点赞） */
data class FeedMessage(
    val id: Long,
    val userName: String,
    val userFace: String,
    val business: String,
    val content: String,
    val sourceTitle: String,
    val uri: String,
    val time: Long,
)
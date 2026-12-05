package com.openbili.pad.data.model

/** 动态流条目（简化版：只保留展示需要的字段） */
data class DynamicItem(
    val id: String,
    val type: String,
    val authorName: String,
    val authorFace: String,
    val pubTime: String,
    val text: String,
    val videoBvid: String = "",
    val videoTitle: String = "",
    val videoCover: String = "",
    val imageCover: String = "",
    /** 全部图片（详情页用） */
    val imageUrls: List<String> = emptyList(),
    /** 转发原文 */
    val origAuthorName: String = "",
    val origText: String = "",
    val origImageUrls: List<String> = emptyList(),
    val commentCount: Int = 0,
    val likeCount: Int = 0,
    /** 当前账号是否已点赞（来自 module_stat.like.status） */
    val liked: Boolean = false,
    val forwardCount: Int = 0,
    /** 评论区参数（来自 basic：视频动态是视频评论、图文动态是 opus 评论） */
    val commentType: Int = 0,
    val commentId: String = "",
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
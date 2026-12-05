package com.openbili.pad.data.model

/** 私信会话（会话列表里的一行） */
data class ImSession(
    val talkerId: Long,
    /** 对方昵称 */
    val name: String,
    val face: String,
    val unread: Int,
    val lastText: String,
    val lastTs: Long,
)

/** 私信消息 */
data class ImMessage(
    val key: Long,
    val senderUid: Long,
    val timestamp: Long,
    /** 1 文本 / 2 图片 / 7 视频卡片 / 10 系统 */
    val type: Int,
    val text: String,
    val mine: Boolean,
    /** 分享卡片：标题/封面/目标 id/作者/source（7=视频分享） */
    val cardTitle: String = "",
    val cardCover: String = "",
    val cardId: Long = 0L,
    val cardAuthor: String = "",
    val cardSource: Int = 0,
)

/**
 * 私信接口的 timestamp 大多数是毫秒，但消息体（尤其分享卡）偶尔给秒。
 * 模型统一用毫秒：小于 1e10 的值按秒处理，避免显示成 1970。
 */
internal fun imTimestampToMillis(raw: Long): Long =
    if (raw in 1L until 10_000_000_000L) raw * 1000L else raw

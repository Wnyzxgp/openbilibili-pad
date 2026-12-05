package com.openbili.pad.data.model

/** 评论表情面板里的一张表情（text 即发送时写入的 `[xxx]` 原文） */
data class EmojiItem(
    val text: String,
    val url: String,
)

/** 表情包（一组表情，如「小黄脸」「tv_小电视」） */
data class EmojiPack(
    val id: Long,
    val name: String,
    val emotes: List<EmojiItem>,
)

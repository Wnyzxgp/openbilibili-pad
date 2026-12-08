package com.openbili.pad.data.model

/** UP 主主页信息 */
data class SpaceUser(
    val mid: Long = 0,
    val name: String = "",
    val face: String = "",
    val sign: String = "",
    val follower: Long = 0,
    val following: Long = 0,
    val archiveCount: Int = 0,
)

/** UP 主的投稿视频 */
data class SpaceVideo(
    val bvid: String,
    val title: String,
    val cover: String,
    val duration: String,
    val play: Long,
    val created: Long,
)

/** 投稿分页：total 用于判断是否到底 */
data class SpaceVideoPage(
    val items: List<SpaceVideo> = emptyList(),
    val total: Int = 0,
)
/** UP 主的合集 */
data class SpaceSeason(
    val seasonId: Long,
    val name: String,
    val cover: String,
    val count: Int,
)
/** UP 主的系列（合集之外的另一种分类） */
data class SpaceSeries(
    val seriesId: Long,
    val name: String,
    val count: Int,
)
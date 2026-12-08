package com.openbili.pad.data.model

/** 关注 / 粉丝列表里的一个用户 */
data class RelationUser(
    val mid: Long = 0,
    val name: String = "",
    val face: String = "",
    val sign: String = "",
    /** 0 未关注，2 已关注，6 互粉 */
    val attribute: Int = 0,
    /** 特别关注 */
    val special: Boolean = false,
    /** 所在自定义分组 id；空列表表示只在默认分组；null 表示接口没给（粉丝列表） */
    val tagIds: List<Long>? = null,
    val followTime: Long = 0,
    /** 认证说明；空串表示没有认证 */
    val official: String = "",
    val vip: Boolean = false,
)

/** 关注分组；-10 是特别关注，0 是默认分组 */
data class RelationGroup(
    val tagId: Long,
    val name: String,
    val count: Int,
)

/** 一页关注 / 粉丝 / 搜索结果 */
data class RelationPage(
    val items: List<RelationUser> = emptyList(),
    val total: Long = 0,
    /** 粉丝接口返回的不透明游标，暂时只记录，不作为分页依据 */
    val nextOffset: String? = null,
)

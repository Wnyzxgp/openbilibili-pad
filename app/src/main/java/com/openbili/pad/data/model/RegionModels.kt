package com.openbili.pad.data.model

/** 分区动态（x/web-interface/dynamic/region） */
data class RegionData(
    val archives: List<FeedItem>? = null,
    val page: Int = 0,
    val pages: Int = 0,
)

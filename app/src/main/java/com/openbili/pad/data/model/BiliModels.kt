package com.openbili.pad.data.model

import com.google.gson.annotations.SerializedName

/** B 站统一响应外壳 */
data class BiliResponse<T>(
    val code: Int = -1,
    val message: String? = null,
    val data: T? = null,
)

/** 列表接口：热门/排行榜用 data.list，推荐流用 data.item */
data class FeedData(
    val list: List<FeedItem>? = null,
    val item: List<FeedItem>? = null,
) {
    val entries: List<FeedItem> get() = list ?: item.orEmpty()
}

data class FeedItem(
    val aid: Long = 0,
    val bvid: String? = null,
    val title: String? = null,
    val pic: String? = null,
    val duration: Int = 0,
    val owner: Owner? = null,
    val stat: Stat? = null,
    /** 推荐流里视频 id 在 `id` 字段，不在 aid */
    val id: Long = 0,
    val goto: String? = null,
    @SerializedName("track_id") val trackId: String? = null,
    @SerializedName("dislike_switch") val dislikeSwitch: Int = 0,
)

data class Owner(
    val mid: Long = 0,
    val name: String? = null,
    val face: String? = null,
)

data class Stat(
    val view: Long = 0,
    val danmaku: Long = 0,
    val like: Long = 0,
    val coin: Long = 0,
    val favorite: Long = 0,
    val share: Long = 0,
    val reply: Long = 0,
)

/** 界面使用的视频卡片模型 */
data class VideoCard(
    val bvid: String,
    val title: String,
    val cover: String,
    val durationSec: Int,
    val upName: String,
    val upFace: String,
    val viewCount: Long,
    val danmakuCount: Long,
    val aid: Long = 0,
    val upMid: Long = 0,
    val goto: String = "av",
    val trackId: String = "",
    /** 服务端 dislike_switch=1 时才允许长按负反馈 */
    val dislikeEnabled: Boolean = false,
)

/** 视频 tag（负反馈「不感兴趣：类型」用第一个 tag 名） */
data class VideoTag(
    @SerializedName("tag_id") val id: Long = 0,
    @SerializedName("tag_name") val name: String = "",
)

fun FeedItem.toVideoCard(): VideoCard = VideoCard(
    bvid = bvid.orEmpty(),
    title = title.orEmpty(),
    cover = httpsify(pic.orEmpty()),
    durationSec = duration,
    upName = owner?.name.orEmpty(),
    upFace = httpsify(owner?.face.orEmpty()),
    viewCount = stat?.view ?: 0,
    danmakuCount = stat?.danmaku ?: 0,
    aid = if (aid != 0L) aid else id,
    upMid = owner?.mid ?: 0,
    goto = goto ?: "av",
    trackId = trackId.orEmpty(),
    dislikeEnabled = dislikeSwitch == 1,
)

/** B 站部分封面仍是 http，统一升级成 https 以通过明文流量限制 */
fun httpsify(url: String): String = when {
    url.startsWith("//") -> "https:$url"
    url.startsWith("http://") -> "https://" + url.removePrefix("http://")
    else -> url
}

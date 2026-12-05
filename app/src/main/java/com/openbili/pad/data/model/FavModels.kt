package com.openbili.pad.data.model

/** 收藏夹内容（x/v3/fav/resource/list） */
data class FavMediaData(
    val info: FavInfo? = null,
    val medias: List<FavMediaDto>? = null,
    val has_more: Boolean = false,
)

data class FavInfo(
    val id: Long = 0,
    val title: String = "",
    val media_count: Int = 0,
)

data class FavMediaDto(
    val id: Long = 0,
    val bvid: String = "",
    val title: String = "",
    val cover: String = "",
    val duration: Int = 0,
    val upper: FavUpper? = null,
    val cnt_info: FavCount? = null,
)

data class FavUpper(
    val mid: Long = 0,
    val name: String = "",
    val face: String = "",
)

data class FavCount(
    val play: Long = 0,
    val danmaku: Long = 0,
    val collect: Long = 0,
)

fun FavMediaDto.toVideoCard(): VideoCard? {
    if (bvid.isBlank() || cover.isBlank()) return null
    return VideoCard(
        bvid = bvid,
        title = title,
        cover = httpsify(cover),
        durationSec = duration,
        upName = upper?.name.orEmpty(),
        upFace = httpsify(upper?.face.orEmpty()),
        viewCount = cnt_info?.play ?: 0,
        danmakuCount = cnt_info?.danmaku ?: 0,
    )
}

/** 收藏夹的一页数据：条目 + 是否还有更多 + 该收藏夹总数 */
data class FavPage(
    val items: List<VideoCard>,
    val hasMore: Boolean,
    val total: Int,
)

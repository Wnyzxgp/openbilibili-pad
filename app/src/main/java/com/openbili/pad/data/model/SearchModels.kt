package com.openbili.pad.data.model

/** 搜索接口（wbi/search/type） */
data class SearchData(
    val result: List<SearchItem>? = null,
    val numResults: Int = 0,
    val pages: Int = 0,
)

data class SearchItem(
    val bvid: String = "",
    val aid: Long = 0,
    val title: String = "",
    val description: String = "",
    val pic: String = "",
    val author: String = "",
    val play: Long = 0,
    val video_review: Long = 0,
    val duration: String = "",
    val pubdate: Long = 0,
)

fun SearchItem.toVideoCard(): VideoCard = VideoCard(
    bvid = bvid,
    title = title.replace(Regex("<[^>]+>"), ""),
    cover = httpsify(pic),
    durationSec = parseDuration(duration),
    upName = author,
    upFace = "",
    viewCount = play,
    danmakuCount = video_review,
)

/** 番剧搜索（search_type=media_ft） */
data class SearchMediaItem(
    val season_id: Long = 0,
    val title: String = "",
    val cover: String = "",
    val index_show: String = "",
    val badge: String = "",
    val media_score: SearchMediaScore? = null,
)

data class SearchMediaScore(val score: Double = 0.0)

/** 用户搜索（search_type=bili_user） */
data class SearchUserItem(
    val mid: Long = 0,
    val uname: String = "",
    val upic: String = "",
    val fans: Long = 0,
    val videos: Int = 0,
    val usign: String = "",
)

data class SearchMediaData(val result: List<SearchMediaItem>? = null, val numResults: Int = 0)
data class SearchUserData(val result: List<SearchUserItem>? = null, val numResults: Int = 0)

/** 界面用：番剧搜索结果 */
data class SearchMediaCard(
    val seasonId: Long,
    val title: String,
    val cover: String,
    val info: String,
    val score: Double,
    val badge: String,
)

/** 界面用：用户搜索结果 */
data class SearchUserCard(
    val mid: Long,
    val name: String,
    val face: String,
    val fans: Long,
    val videos: Int,
    val sign: String,
)

fun SearchMediaItem.toCard(): SearchMediaCard = SearchMediaCard(
    seasonId = season_id,
    title = title.replace(Regex("<[^>]+>"), ""),
    cover = httpsify(cover),
    info = index_show,
    score = media_score?.score ?: 0.0,
    badge = badge,
)

fun SearchUserItem.toCard(): SearchUserCard = SearchUserCard(
    mid = mid,
    name = uname.replace(Regex("<[^>]+>"), ""),
    face = httpsify(upic),
    fans = fans,
    videos = videos,
    sign = usign,
)

/** "12:34" / "1:02:03" -> 秒 */
fun parseDuration(text: String): Int {
    if (text.isBlank()) return 0
    val parts = text.split(':').mapNotNull { it.toIntOrNull() }
    return when (parts.size) {
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        2 -> parts[0] * 60 + parts[1]
        1 -> parts[0]
        else -> 0
    }
}

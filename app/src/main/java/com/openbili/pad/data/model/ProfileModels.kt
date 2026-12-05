package com.openbili.pad.data.model

/** 关注/粉丝数 */
data class RelationStatData(
    val mid: Long = 0,
    val following: Long = 0,
    val follower: Long = 0,
)

/** 观看历史 */
data class HistoryData(val list: List<HistoryItemDto>? = null)

data class HistoryItemDto(
    val title: String = "",
    val cover: String = "",
    val covers: List<String>? = null,
    val uri: String = "",
    val bvid: String = "",
    val author_name: String = "",
    val duration: Int = 0,
    val progress: Int = 0,
    val view_at: Long = 0,
    val history: HistoryRef? = null,
)

data class HistoryRef(
    val oid: Long = 0,
    val bvid: String = "",
    val page: Int = 0,
)

/** 收藏夹 */
data class FavFolderData(val list: List<FavFolder>? = null)

data class FavFolder(
    val id: Long = 0,
    val title: String = "",
    val media_count: Int = 0,
)

/** 追番 */
data class BangumiData(val list: List<BangumiItemDto>? = null)

data class BangumiItemDto(
    val season_id: Long = 0,
    val title: String = "",
    val cover: String = "",
    val new_ep: BangumiNewEp? = null,
    val badge: String = "",
    val season_type_name: String = "",
)

data class BangumiNewEp(val index_show: String = "")

// ---------------------------------------------------------------- 界面模型

data class HistoryEntry(
    /** 删除单条历史需要 aid */
    val aid: Long = 0,
    val bvid: String,
    val title: String,
    val cover: String,
    val upName: String,
    val progressText: String,
    val durationSec: Int,
    /** 已看到的位置（秒），用于画进度条 */
    val progressSec: Int = 0,
)

data class BangumiEntry(
    val seasonId: Long,
    val title: String,
    val cover: String,
    val newEp: String,
)

fun HistoryItemDto.toEntry(): HistoryEntry {
    val realBvid = bvid.ifBlank { history?.bvid.orEmpty() }
    val progressText = when {
        duration <= 0 -> ""
        progress <= 0 -> "未看"
        progress >= duration - 5 -> "已看完"
        else -> "看到 ${progress / 60} 分"
    }
    return HistoryEntry(
        bvid = realBvid,
        title = title,
        cover = httpsify(cover.ifBlank { covers?.firstOrNull().orEmpty() }),
        upName = author_name,
        progressText = progressText,
        durationSec = duration,
    )
}

fun BangumiItemDto.toEntry(): BangumiEntry = BangumiEntry(
    seasonId = season_id,
    title = title,
    cover = httpsify(cover),
    newEp = new_ep?.index_show.orEmpty(),
)

/** 稍后再看 */
data class WatchLaterEntry(
    val aid: Long,
    val bvid: String,
    val title: String,
    val cover: String,
    val durationSec: Int,
    val progressSec: Int,
    val upName: String,
)
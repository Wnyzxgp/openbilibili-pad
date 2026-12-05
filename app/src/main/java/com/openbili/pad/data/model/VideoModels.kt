package com.openbili.pad.data.model

/** 视频详情（x/web-interface/view） */
/** 视频合集（ugc_season） */
data class UgcSeasonDto(
    val id: Long = 0,
    val title: String = "",
    val cover: String = "",
    val sections: List<UgcSectionDto>? = null,
)

data class UgcSectionDto(val episodes: List<UgcEpisodeDto>? = null)

data class UgcEpisodeDto(
    val aid: Long = 0,
    val bvid: String = "",
    val cid: Long = 0,
    val title: String = "",
    val arc: UgcArcDto? = null,
)

data class UgcArcDto(
    val aid: Long = 0,
    val bvid: String = "",
    val title: String = "",
    val pic: String = "",
    val duration: Int = 0,
)

data class ViewData(
    val bvid: String = "",
    val aid: Long = 0,
    val cid: Long = 0,
    val title: String = "",
    val desc: String = "",
    val pic: String = "",
    val duration: Int = 0,
    val pubdate: Long = 0,
    val owner: Owner? = null,
    val stat: Stat? = null,
    val pages: List<PageInfo>? = null,
    val ugc_season: UgcSeasonDto? = null,
)

data class PageInfo(
    val cid: Long = 0,
    val page: Int = 0,
    val part: String = "",
    val duration: Int = 0,
)

/** playurl 返回的 DASH 清单 */
data class PlayUrlData(
    val quality: Int = 0,
    val accept_quality: List<Int>? = null,
    val accept_description: List<String>? = null,
    val dash: DashData? = null,
    val durl: List<Durl>? = null,
)

data class Durl(val url: String = "", val length: Long = 0)

data class DashData(
    val duration: Int = 0,
    val video: List<DashStream>? = null,
    val audio: List<DashStream>? = null,
)

data class DashStream(
    val id: Int = 0,
    val baseUrl: String = "",
    val base_url: String = "",
    val backupUrl: List<String>? = null,
    val backup_url: List<String>? = null,
    val bandwidth: Long = 0,
    val codecs: String = "",
    val width: Int = 0,
    val height: Int = 0,
) {
    val url: String get() = baseUrl.ifBlank { base_url }
}

/** 界面用：视频详情 */
data class VideoDetail(
    val bvid: String,
    val aid: Long,
    val title: String,
    val cover: String,
    val desc: String,
    val durationSec: Int,
    val pubdate: Long,
    val upName: String,
    val upFace: String,
    val upMid: Long,
    val viewCount: Long,
    val danmakuCount: Long,
    val likeCount: Long,
    val coinCount: Long,
    val favoriteCount: Long,
    val pages: List<PageInfo>,
    /** 合集（仅当视频属于某个合集时非空） */
    val ugcSeason: UgcSeason? = null,
)

/** 界面用：合集 */
data class UgcSeason(
    val id: Long,
    val title: String,
    val cover: String,
    val episodes: List<UgcEpisode>,
)

/** 界面用：合集里的一集 */
data class UgcEpisode(
    val index: Int,
    val bvid: String,
    val title: String,
    val cover: String,
    val durationSec: Int,
)

fun ViewData.toDetail(): VideoDetail = VideoDetail(
    bvid = bvid,
    aid = aid,
    title = title,
    cover = httpsify(pic),
    desc = desc,
    durationSec = duration,
    pubdate = pubdate,
    upName = owner?.name.orEmpty(),
    upFace = httpsify(owner?.face.orEmpty()),
    upMid = owner?.mid ?: 0,
    viewCount = stat?.view ?: 0,
    danmakuCount = stat?.danmaku ?: 0,
    likeCount = stat?.like ?: 0,
    coinCount = stat?.coin ?: 0,
    favoriteCount = stat?.favorite ?: 0,
    pages = pages.orEmpty(),
    ugcSeason = ugc_season?.let { season ->
        val episodes = season.sections.orEmpty()
            .flatMap { it.episodes.orEmpty() }
            .mapNotNull { ep ->
                val arc = ep.arc
                val bvidValue = arc?.bvid?.ifBlank { ep.bvid } ?: ep.bvid
                if (bvidValue.isBlank()) return@mapNotNull null
                Triple(bvidValue, arc?.title?.ifBlank { ep.title } ?: ep.title, arc)
            }
            .mapIndexed { index, (bvidValue, titleValue, arc) ->
                UgcEpisode(
                    index = index + 1,
                    bvid = bvidValue,
                    title = titleValue,
                    cover = httpsify(arc?.pic.orEmpty()),
                    durationSec = arc?.duration ?: 0,
                )
            }
        if (episodes.isEmpty()) {
            null
        } else {
            UgcSeason(
                id = season.id,
                title = season.title,
                cover = httpsify(season.cover),
                episodes = episodes,
            )
        }
    },
)

/** 界面用：某一路清晰度的播放信息 */
data class PlayInfo(
    val videoUrl: String,
    val audioUrl: String,
    val qualityLabel: String,
    val qualities: List<QualityOption>,
    /** 这条流实际对应的 cid；切 P 时用它绑定进度，避免旧播放器位置写到新 cid */
    val cid: Long = 0L,
)

data class QualityOption(
    val qn: Int,
    val label: String,
)

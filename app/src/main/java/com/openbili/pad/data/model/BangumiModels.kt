package com.openbili.pad.data.model

/** 番剧索引接口返回 */
data class BangumiIndexEnvelope(
    val code: Int = -1,
    val message: String = "",
    val data: BangumiIndexData? = null,
)

data class BangumiIndexData(
    val list: List<BangumiCardDto>? = null,
    val total: Int = 0,
    val has_next: Int = 0,
)

data class BangumiCardDto(
    val season_id: Long = 0,
    val title: String = "",
    val cover: String = "",
    val index_show: String = "",
    val order: String = "",
    val badge: String = "",
    val season_type_name: String = "",
)

/** 番剧详情接口是 {code, message, result} 信封 */
data class BangumiSeasonEnvelope(
    val code: Int = -1,
    val message: String = "",
    val result: BangumiSeasonDto? = null,
)

data class BangumiSeasonDto(
    val season_id: Long = 0,
    val title: String = "",
    val cover: String = "",
    val evaluate: String = "",
    val total: Int = 0,
    val status: Int = 0,
    val rating: BangumiRating? = null,
    /** 不同番剧返回的结构不一样：有时是 [{"name": "日本"}]，有时是 ["日本"] */
    val areas: com.google.gson.JsonElement? = null,
    val styles: com.google.gson.JsonElement? = null,
    val episodes: List<BangumiEpisodeDto>? = null,
    val publish: BangumiPublish? = null,
    /** 相关番剧推荐（同系列/同类型） */
    val seasons: List<BangumiCardDto>? = null,
)

data class BangumiRating(val score: Double = 0.0)

data class BangumiTag(val name: String = "")

data class BangumiPublish(val pub_time: String = "", val pub_time_show: String = "")

data class BangumiEpisodeDto(
    val id: Long = 0,
    val aid: Long = 0,
    val cid: Long = 0,
    val bvid: String = "",
    val title: String = "",
    val long_title: String = "",
    val cover: String = "",
    val badge: String = "",
    val duration: Int = 0,
)

/** 界面用：索引卡片 */
data class BangumiCard(
    val seasonId: Long,
    val title: String,
    val cover: String,
    val info: String,
    val badge: String,
)

/** 界面用：剧集 */
data class BangumiEpisode(
    val epId: Long,
    val aid: Long,
    val cid: Long,
    val bvid: String,
    val index: String,
    val title: String,
    val cover: String,
    val badge: String,
    val durationSec: Int,
)

/** 界面用：番剧详情 */
data class BangumiDetail(
    val seasonId: Long,
    val title: String,
    val cover: String,
    val evaluate: String,
    val score: Double,
    val areas: String,
    val styles: String,
    val total: Int,
    val episodes: List<BangumiEpisode>,
    /** 番剧推荐 */
    val related: List<BangumiCard> = emptyList(),
)

/** 兼容 [{"name":"日本"}] 和 ["日本"] 两种写法 */
private fun com.google.gson.JsonElement?.tagNames(): String {
    val array = this?.takeIf { it.isJsonArray }?.asJsonArray ?: return ""
    return array.mapNotNull { element ->
        when {
            element.isJsonNull -> null
            element.isJsonObject -> element.asJsonObject.get("name")?.asString
            element.isJsonPrimitive -> element.asString
            else -> null
        }?.takeIf { it.isNotBlank() }
    }.joinToString(" / ")
}

fun BangumiCardDto.toCard(): BangumiCard = BangumiCard(
    seasonId = season_id,
    title = title,
    cover = httpsify(cover),
    info = index_show.ifBlank { order },
    badge = badge,
)

fun BangumiSeasonDto.toDetail(): BangumiDetail = BangumiDetail(
    seasonId = season_id,
    title = title,
    cover = httpsify(cover),
    evaluate = evaluate,
    score = rating?.score ?: 0.0,
    areas = areas.tagNames(),
    styles = styles.tagNames(),
    total = total,
    related = seasons.orEmpty().map { it.toCard() },
    episodes = episodes.orEmpty().map { episode ->
        BangumiEpisode(
            epId = episode.id,
            aid = episode.aid,
            cid = episode.cid,
            bvid = episode.bvid,
            index = episode.title,
            title = episode.long_title.ifBlank { "第 ${episode.title} 话" },
            cover = httpsify(episode.cover),
            badge = episode.badge,
            durationSec = episode.duration / 1000,
        )
    },
)

/** 筛选项：field 是请求参数名（year/style_id/season_month/...），options 是可选值 */
data class BangumiFilterGroup(
    val field: String,
    val name: String,
    val options: List<BangumiFilterOption>,
)

data class BangumiFilterOption(
    val keyword: String,
    val name: String,
)
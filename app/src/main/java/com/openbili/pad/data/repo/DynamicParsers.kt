package com.openbili.pad.data.repo

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.openbili.pad.data.model.DynamicItem
import com.openbili.pad.data.model.DynamicLink
import com.openbili.pad.data.model.DynamicOrig
import com.openbili.pad.data.model.DynamicPage
import com.openbili.pad.data.model.httpsify

/**
 * 动态流解析（feed/all、feed/space、detail 共用）。
 *
 * 独立于 [BiliRepository]，便于 JVM 单测直接调用；JSON 字段容错规则与原实现一致。
 */
internal object DynamicParsers {

    /** 解析动态数组；缺 id 的条目直接跳过 */
    fun items(items: JsonArray): List<DynamicItem> = items.mapNotNull { element ->
        val item = element as? JsonObject ?: return@mapNotNull null
        val id = item.strOrEmpty("id_str")
        if (id.isBlank()) return@mapNotNull null
        val modules = item.objOrNull("modules") ?: return@mapNotNull null
        val author = modules.objOrNull("module_author")
        val dynamic = modules.objOrNull("module_dynamic")
        val stat = modules.objOrNull("module_stat")

        val major = dynamic?.objOrNull("major")
        val archive = major?.objOrNull("archive")

        val body = dynamic?.dynamicBodyText().orEmpty()
        val imageUrls = major.majorImages()
        val link = major.majorLink()

        // 注意：接口里 count/status 有时是布尔（如 false），直接 asInt 会抛
        // NumberFormatException("For input string: \"false\"")，必须先判 isNumber
        fun statCount(name: String): Int {
            val value = stat?.objOrNull(name)?.get("count") ?: return 0
            return if (value.isJsonPrimitive && value.asJsonPrimitive.isNumber) value.asInt else 0
        }

        fun statStatus(name: String): Boolean {
            val value = stat?.objOrNull(name)?.get("status") ?: return false
            return value.isJsonPrimitive && value.asJsonPrimitive.isNumber && value.asInt == 1
        }

        val basic = item.objOrNull("basic")
        val commentType = basic?.get("comment_type")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
        val commentId = basic?.strOrEmpty("comment_id_str").orEmpty().ifBlank { id }
        val orig = parseOrig(item.objOrNull("orig"))

        DynamicItem(
            id = id,
            type = item.strOrEmpty("type"),
            authorMid = runCatching { author?.get("mid")?.asLong ?: 0L }.getOrDefault(0L),
            authorName = author?.strOrEmpty("name").orEmpty(),
            authorFace = httpsify(author?.strOrEmpty("face").orEmpty()),
            pubTime = author?.strOrEmpty("pub_time").orEmpty(),
            text = body,
            videoBvid = archive?.strOrEmpty("bvid").orEmpty(),
            videoTitle = archive?.strOrEmpty("title").orEmpty(),
            videoCover = httpsify(archive?.strOrEmpty("cover").orEmpty()),
            imageCover = imageUrls.firstOrNull().orEmpty(),
            imageUrls = imageUrls,
            link = link,
            orig = orig,
            commentCount = statCount("comment"),
            likeCount = statCount("like"),
            liked = statStatus("like"),
            forwardCount = statCount("forward"),
            commentType = commentType,
            commentId = commentId,
        )
    }

    /** module_dynamic → 正文；desc 为空时退到 opus.summary.text / opus.title */
    internal fun JsonObject.dynamicBodyText(): String {
        val desc = objOrNull("desc")?.strOrEmpty("text").orEmpty()
        if (desc.isNotBlank()) return desc
        val opus = objOrNull("major")?.objOrNull("opus") ?: return ""
        return opus.objOrNull("summary")?.strOrEmpty("text").orEmpty()
            .ifBlank { opus.strOrEmpty("title") }
    }

    /** major → 图片列表（draw.items[].src / opus.pics[].url） */
    internal fun JsonObject?.majorImages(): List<String> {
        if (this == null) return emptyList()
        return when (strOrEmpty("type")) {
            "MAJOR_TYPE_DRAW" -> objOrNull("draw")?.arrOrNull("items")?.mapNotNull {
                if (it.isJsonObject) httpsify(it.asJsonObject.strOrEmpty("src")).takeIf { u -> u.isNotBlank() } else null
            }.orEmpty()

            "MAJOR_TYPE_OPUS" -> objOrNull("opus")?.arrOrNull("pics")?.mapNotNull {
                if (it.isJsonObject) httpsify(it.asJsonObject.strOrEmpty("url")).takeIf { u -> u.isNotBlank() } else null
            }.orEmpty()

            else -> emptyList()
        }
    }

    /**
     * major → 链接卡（专栏 article / 番剧 pgc / 合集 ugc_season / 通用 common / 直播推荐 live_rcmd）。
     * live_rcmd.content 是 JSON 字符串，需要再解析一次，取其中的 live_play_info。
     * MAJOR_TYPE_LIVE（major.live）这次实测没有采到样本，暂不处理。
     */
    internal fun JsonObject?.majorLink(): DynamicLink {
        if (this == null) return DynamicLink()
        val article = objOrNull("article")
        val pgc = objOrNull("pgc")
        val ugcSeason = objOrNull("ugc_season")
        val common = objOrNull("common")
        val live = objOrNull("live_rcmd")?.strOrEmpty("content")
            ?.let { runCatching { JsonParser.parseString(it).asJsonObject }.getOrNull() }
            ?.objOrNull("live_play_info")
        val sources = listOfNotNull(article, pgc, ugcSeason, common, live)
        val title = sources.firstNotNullOfOrNull { it.strOrEmpty("title").ifBlank { null } }.orEmpty()
        val cover = article?.arrOrNull("covers")?.firstOrNull()
            ?.takeIf { it.isJsonPrimitive }?.asString?.ifBlank { null }
            ?: sources.firstNotNullOfOrNull { it.strOrEmpty("cover").ifBlank { null } }
            ?: ""
        return DynamicLink(
            title = title,
            cover = httpsify(cover),
            seasonId = pgc?.longOrZero("season_id") ?: 0L,
            roomId = live?.longOrZero("room_id") ?: 0L,
        )
    }

    /** 解析被转发的原动态；不转发返回 null */
    internal fun parseOrig(orig: JsonObject?): DynamicOrig? {
        if (orig == null) return null
        val type = orig.strOrEmpty("type")
        val modules = orig.objOrNull("modules")
        val author = modules?.objOrNull("module_author")
        val dyn = modules?.objOrNull("module_dynamic")
        val major = dyn?.objOrNull("major")
        val majorType = major?.strOrEmpty("type").orEmpty()
        if (type == "DYNAMIC_TYPE_NONE" || majorType == "MAJOR_TYPE_NONE") {
            return DynamicOrig(
                id = orig.strOrEmpty("id_str"),
                type = type,
                unavailable = true,
                unavailableTips = major?.objOrNull("none")?.strOrEmpty("tips").orEmpty()
                    .ifBlank { "源动态已被删除" },
            )
        }
        val archive = major?.objOrNull("archive")
        val link = major.majorLink()
        return DynamicOrig(
            id = orig.strOrEmpty("id_str"),
            type = type,
            authorMid = author?.longOrZero("mid") ?: 0L,
            authorName = author?.strOrEmpty("name").orEmpty(),
            authorFace = httpsify(author?.strOrEmpty("face").orEmpty()),
            text = dyn?.dynamicBodyText().orEmpty(),
            imageUrls = major.majorImages(),
            videoBvid = archive?.strOrEmpty("bvid").orEmpty(),
            videoTitle = archive?.strOrEmpty("title").orEmpty(),
            videoCover = httpsify(archive?.strOrEmpty("cover").orEmpty()),
            title = link.title,
            cover = link.cover,
            seasonId = link.seasonId,
            roomId = link.roomId,
        )
    }
}

/** 按 offset 合并动态页并去重；hasMore=false 或 offset 为空视为到底 */
internal fun mergeDynamicPage(old: List<DynamicItem>, page: DynamicPage): List<DynamicItem> =
    (old + page.items).distinctBy { it.id }

/** 把第一页「插到最前」并去重：新动态排在前面，已翻过的旧页保留；同 id 时以新页的数据为准（计数更新） */
internal fun prependDynamicPage(old: List<DynamicItem>, page: DynamicPage): List<DynamicItem> =
    (page.items + old).distinctBy { it.id }

private fun JsonObject.strOrEmpty(key: String): String =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

private fun JsonObject.objOrNull(key: String): JsonObject? =
    get(key)?.takeIf { it.isJsonObject }?.asJsonObject

private fun JsonObject.arrOrNull(key: String): JsonArray? =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray

/** mid / season_id / room_id 可能是数字或数字字符串 */
private fun JsonObject.longOrZero(key: String): Long {
    val element = get(key) ?: return 0L
    if (!element.isJsonPrimitive) return 0L
    return runCatching {
        if (element.asJsonPrimitive.isNumber) element.asLong else element.asString.toLong()
    }.getOrDefault(0L)
}

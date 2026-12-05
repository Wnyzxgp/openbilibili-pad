package com.openbili.pad.data.repo

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.openbili.pad.data.model.FeedMessage

/**
 * 解析「收到的赞」接口。
 *
 * 与回复/@ 不同，`x/msgfeed/like` 的数据在 `data.latest.items` 与
 * `data.total.items` 两处（`data.items` 不存在），且每条是聚合的
 * `users[] + item + counts`，需要转换成 FeedMessage。
 */
internal fun parseMsgLikeFeed(json: String): List<FeedMessage> {
    val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return emptyList()
    if (root.intOrZero("code") != 0) return emptyList()
    val data = root.objOrNull("data") ?: return emptyList()
    val merged = LinkedHashMap<Long, FeedMessage>()
    for (section in listOf("latest", "total")) {
        val items = data.objOrNull(section)?.arrayOrNull("items") ?: continue
        for (element in items) {
            val item = element as? JsonObject ?: continue
            val message = likeToFeedMessage(item) ?: continue
            merged.putIfAbsent(message.id, message)
        }
    }
    return merged.values.sortedByDescending { it.time }
}

private fun likeToFeedMessage(raw: JsonObject): FeedMessage? {
    val id = raw.longOrZero("id")
    val detail = raw.objOrNull("item")
    val users = raw.arrayOrNull("users")
    val firstUser = users?.firstOrNull() as? JsonObject
    val nickname = firstUser?.strOrEmpty("nickname").orEmpty()
    val count = raw.intOrZero("counts").coerceAtLeast(users?.size() ?: 0)
    val displayName = when {
        nickname.isBlank() -> "有人"
        count > 1 -> "$nickname 等 $count 人"
        else -> nickname
    }
    val business = detail?.strOrEmpty("business").orEmpty()
    val title = detail?.strOrEmpty("title").orEmpty()
    val uri = detail?.strOrEmpty("uri").orEmpty()
    if (id == 0L && title.isBlank()) return null
    return FeedMessage(
        id = if (id != 0L) id else title.hashCode().toLong(),
        userName = displayName,
        userFace = firstUser?.strOrEmpty("avatar").orEmpty().httpsify(),
        business = business,
        content = if (business.isBlank()) "赞了你的内容" else "赞了你的$business",
        sourceTitle = title,
        uri = uri,
        time = raw.longOrZero("like_time") * 1000L,
    )
}

private fun String.httpsify(): String = when {
    startsWith("http://") -> "https://" + removePrefix("http://")
    else -> this
}

private fun JsonObject.objOrNull(key: String): JsonObject? =
    get(key)?.takeIf { it.isJsonObject }?.asJsonObject

private fun JsonObject.arrayOrNull(key: String): JsonArray? =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray

private fun JsonObject.strOrEmpty(key: String): String =
    get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString.orEmpty()

private fun JsonObject.intOrZero(key: String): Int =
    get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asInt ?: 0

private fun JsonObject.longOrZero(key: String): Long =
    get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asLong ?: 0L

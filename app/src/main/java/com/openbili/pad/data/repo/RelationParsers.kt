package com.openbili.pad.data.repo

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.openbili.pad.data.model.RelationGroup
import com.openbili.pad.data.model.RelationPage
import com.openbili.pad.data.model.RelationUser

/**
 * 关注 / 粉丝 / 分组接口的纯解析函数。
 *
 * 单独拆出来是为了让 JVM 单测直接喂匿名 JSON，不必启动协程或网络。
 * 调用方负责检查 `code` 与风控；这里只做字段容错。
 */
internal object RelationParsers {

    fun page(root: JsonObject): RelationPage {
        val data = root.obj("data") ?: return RelationPage()
        val list = data.arr("list") ?: return RelationPage()
        val items = list.mapNotNull { it.asObjectOrNull()?.let(::user) }
        return RelationPage(
            items = items,
            total = data.long("total"),
            nextOffset = data.string("offset").takeIf { it.isNotBlank() },
        )
    }

    /** `x/relation/tag` 的 data 是数组 */
    fun userArray(root: JsonObject): List<RelationUser> {
        val array = root.get("data")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return array.mapNotNull { it.asObjectOrNull()?.let(::user) }
    }

    /** `x/relation/tags` 的 data 是数组 */
    fun groups(root: JsonObject): List<RelationGroup> {
        val array = root.get("data")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val item = element.asObjectOrNull() ?: return@mapNotNull null
            val tagId = item.long("tagid")
            val name = item.string("name")
            if (name.isBlank()) return@mapNotNull null
            RelationGroup(tagId = tagId, name = name, count = item.int("count"))
        }
    }

    /** `x/relation/tag/user` 的 data 是 `{tagId: name}` 映射；空对象表示只在默认分组 */
    fun userTags(root: JsonObject): Map<Long, String> {
        val data = root.get("data") ?: return emptyMap()
        val result = LinkedHashMap<Long, String>()
        if (data.isJsonArray) {
            for (element in data.asJsonArray) {
                val item = element.asObjectOrNull() ?: continue
                val tagId = item.long("tagid")
                if (tagId > 0 || tagId == -10L || tagId == -1L) {
                    result[tagId] = item.string("name")
                }
            }
            return result
        }
        val obj = data.asObjectOrNull() ?: return emptyMap()
        for ((key, value) in obj.entrySet()) {
            val tagId = key.toLongOrNull() ?: continue
            val name = runCatching { if (value.isJsonNull) "" else value.asString }.getOrDefault("")
            result[tagId] = name
        }
        return result
    }

    /** `x/relation/relations` 的 data 兼容两种：`{mid: {attribute}}` 或 `[{mid, attribute}]` */
    fun viewerRelations(root: JsonObject): Map<Long, Int> {
        val data = root.get("data") ?: return emptyMap()
        val out = HashMap<Long, Int>()
        if (data.isJsonObject) {
            for ((key, value) in data.asJsonObject.entrySet()) {
                val mid = key.toLongOrNull() ?: continue
                out[mid] = value.asObjectOrNull()?.int("attribute") ?: 0
            }
        } else if (data.isJsonArray) {
            for (element in data.asJsonArray) {
                val item = element.asObjectOrNull() ?: continue
                out[item.long("mid")] = item.int("attribute")
            }
        }
        return out
    }

    fun user(item: JsonObject): RelationUser {
        val official = item.obj("official_verify")
        val officialType = official?.int("type") ?: -1
        val officialDesc = if (officialType >= 0) official?.string("desc").orEmpty() else ""
        return RelationUser(
            mid = item.long("mid"),
            name = item.string("uname").ifBlank { item.string("name") },
            face = httpsify(item.string("face")),
            sign = item.string("sign"),
            attribute = item.int("attribute"),
            special = item.int("special") == 1,
            tagIds = when {
                !item.has("tag") -> null
                item.get("tag").isJsonNull -> emptyList()
                item.get("tag").isJsonArray -> item.getAsJsonArray("tag").mapNotNull { element ->
                    runCatching { element.asLong }.getOrNull()?.takeIf { it != 0L }
                }
                else -> listOfNotNull(item.long("tag").takeIf { it != 0L })
            },
            followTime = item.long("follow_time"),
            official = officialDesc,
            vip = item.obj("vip")?.int("vipStatus") == 1,
        )
    }

    private fun httpsify(url: String): String =
        if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url

    private fun JsonObject.obj(key: String): JsonObject? = get(key)?.asObjectOrNull()

    private fun JsonObject.arr(key: String): JsonArray? =
        get(key)?.takeIf { it.isJsonArray }?.asJsonArray

    private fun JsonObject.string(key: String): String =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asString }.getOrDefault("").orEmpty()

    private fun JsonObject.long(key: String): Long =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asLong }.getOrNull() ?: 0L

    private fun JsonObject.int(key: String): Int =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asInt }.getOrNull() ?: 0

    private fun com.google.gson.JsonElement.asObjectOrNull(): JsonObject? =
        takeIf { it.isJsonObject }?.asJsonObject
}

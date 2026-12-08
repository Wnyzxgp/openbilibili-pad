package com.openbili.pad.data.repo

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.openbili.pad.data.model.RelationGroup
import com.openbili.pad.data.model.RelationPage
import com.openbili.pad.data.model.RelationUser
import com.openbili.pad.data.network.BiliClient
import com.openbili.pad.data.network.guardRisk
import com.openbili.pad.util.runCatchingCancellable
import java.io.IOException
import java.net.URLEncoder

/** 关系接口返回的业务错误；[code] 用于区分隐私、风控、页数上限等 */
class RelationException(val code: Int, message: String) : IOException(message)

/**
 * 关注 / 粉丝 / 分组读取接口。
 *
 * 只放新代码，不再往 BiliRepository 里堆（R12-08）。
 * 写操作（新建/重命名/删除分组、设置分组、特别关注）在 P8 实测后补到这里。
 */
internal class RelationApi(private val client: BiliClient) {

    suspend fun followings(vmid: Long, page: Int, pageSize: Int = 50): RelationPage =
        requestPage("https://api.bilibili.com/x/relation/followings?vmid=$vmid&pn=$page&ps=$pageSize&order=desc")

    suspend fun fans(vmid: Long, page: Int, pageSize: Int = 20): RelationPage =
        requestPage("https://api.bilibili.com/x/relation/fans?vmid=$vmid&pn=$page&ps=$pageSize")

    suspend fun searchFollowings(
        vmid: Long,
        keyword: String,
        page: Int,
        pageSize: Int = 20,
    ): RelationPage {
        val encoded = URLEncoder.encode(keyword, "UTF-8")
        return requestPage(
            "https://api.bilibili.com/x/relation/followings/search?vmid=$vmid&name=$encoded&pn=$page&ps=$pageSize",
        )
    }

    suspend fun groups(): List<RelationGroup> = request("https://api.bilibili.com/x/relation/tags") { root ->
        RelationParsers.groups(root)
    }

    /** 某个分组的成员；结果数组没有 total，调用方用分组 count 判断是否还有更多 */
    suspend fun groupMembers(
        vmid: Long,
        tagId: Long,
        page: Int,
        pageSize: Int = 20,
    ): List<RelationUser> = request(
        "https://api.bilibili.com/x/relation/tag?mid=$vmid&tagid=$tagId&pn=$page&ps=$pageSize",
    ) { root ->
        RelationParsers.userArray(root)
    }

    suspend fun whispers(page: Int = 1, pageSize: Int = 20): RelationPage =
        requestPage("https://api.bilibili.com/x/relation/whispers?pn=$page&ps=$pageSize")

    /** 某位 UP 所在的分组；空映射表示只在默认分组 */
    suspend fun userTags(mid: Long): Map<Long, String> =
        request("https://api.bilibili.com/x/relation/tag/user?fid=$mid") { root ->
            RelationParsers.userTags(root)
        }

    /** 当前登录用户与一批用户的关系；查询失败的用户不出现在结果里 */
    suspend fun viewerRelations(fids: List<Long>): Map<Long, Int> {
        if (fids.isEmpty()) return emptyMap()
        val result = HashMap<Long, Int>(fids.size)
        for (chunk in fids.distinct().chunked(RELATIONS_BATCH)) {
            val part = runCatchingCancellable {
                request("https://api.bilibili.com/x/relation/relations?fids=" + chunk.joinToString(",")) { root ->
                    RelationParsers.viewerRelations(root)
                }
            }.getOrDefault(emptyMap())
            result.putAll(part)
        }
        return result
    }

    // ---------------------------------------------------------------- 分组写操作
    // 已实测：create 返回 data.tagid；update/del 成功时 data=null。
    // 未实测：addUsers / moveUsers / special，先不暴露，避免误改用户分组。

    suspend fun createGroup(name: String): Long {
        val root = postForm(
            "https://api.bilibili.com/x/relation/tag/create",
            mapOf("tag" to name),
        )
        val data = root.get("data")?.takeIf { it.isJsonObject }?.asJsonObject
        return data?.get("tagid")?.takeIf { it.isJsonPrimitive }?.asLong?.takeIf { it > 0 }
            ?: throw RelationException(-1, "新建分组失败")
    }

    suspend fun renameGroup(tagId: Long, name: String) {
        postForm(
            "https://api.bilibili.com/x/relation/tag/update",
            mapOf("tagid" to tagId.toString(), "name" to name),
        )
    }

    suspend fun deleteGroup(tagId: Long) {
        postForm(
            "https://api.bilibili.com/x/relation/tag/del",
            mapOf("tagid" to tagId.toString()),
        )
    }

    /** 特别关注列表：data 直接是 mid 数组 */
    suspend fun specialMids(): Set<Long> =
        request("https://api.bilibili.com/x/relation/tag/special") { root ->
            root.getAsJsonArray("data")
                ?.mapNotNull { it.takeIf(JsonElement::isJsonPrimitive)?.asLong }
                ?.toSet()
                .orEmpty()
        }

    suspend fun setSpecial(mid: Long, on: Boolean) {
        postForm(
            if (on) {
                "https://api.bilibili.com/x/relation/tag/special/add"
            } else {
                "https://api.bilibili.com/x/relation/tag/special/del"
            },
            mapOf("fid" to mid.toString()),
        )
    }

    /**
     * 覆盖式设置某人的自定义分组；tagIds 为空表示只保留默认分组（服务端用 tagids=0）。
     * 已实测：addUsers 是覆盖，不是追加。
     */
    suspend fun setUserGroups(mid: Long, tagIds: List<Long>) {
        val payload = tagIds.filter { it > 0 }.sorted().joinToString(",").ifBlank { "0" }
        postForm(
            "https://api.bilibili.com/x/relation/tags/addUsers",
            mapOf("fids" to mid.toString(), "tagids" to payload),
        )
    }

    private suspend fun postForm(url: String, fields: Map<String, String>): JsonObject {
        val csrf = client.csrf()
        if (csrf.isBlank()) throw RelationException(-101, "请先登录")
        val json = client.postForm(
            url,
            fields + mapOf("csrf" to csrf),
            referer = "https://space.bilibili.com/",
        )
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("关系数据解析失败")
        val code = root.get("code")?.asInt ?: -1
        guardRisk(client, code)
        if (code != 0) {
            val message = root.get("message")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            throw RelationException(code, message.ifBlank { "请求失败 $code" })
        }
        return root
    }

    private suspend fun requestPage(url: String): RelationPage =
        request(url) { root -> RelationParsers.page(root) }

    private suspend fun <T> request(url: String, parse: (JsonObject) -> T): T {
        val json = client.get(url)
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("关系数据解析失败")
        val code = root.get("code")?.asInt ?: -1
        guardRisk(client, code)
        if (code != 0) {
            val message = root.get("message")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            throw RelationException(code, message.ifBlank { "请求失败 $code" })
        }
        return parse(root)
    }

    private companion object {
        const val RELATIONS_BATCH = 50
    }
}

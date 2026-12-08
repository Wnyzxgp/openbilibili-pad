package com.openbili.pad.data.repo

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.openbili.pad.data.model.SpaceVideoPage
import com.openbili.pad.data.model.BangumiCard
import com.openbili.pad.data.model.BangumiData
import com.openbili.pad.data.model.BangumiDetail
import com.openbili.pad.data.model.BangumiEntry
import com.openbili.pad.data.model.BangumiFilterGroup
import com.openbili.pad.data.model.BangumiFilterOption
import com.openbili.pad.data.model.BangumiIndexEnvelope
import com.openbili.pad.data.model.BangumiSeasonEnvelope
import com.openbili.pad.data.model.toCard
import com.openbili.pad.data.model.toDetail
import com.openbili.pad.data.model.BiliResponse
import com.openbili.pad.data.model.FeedMessage
import com.openbili.pad.data.model.DynamicItem
import com.openbili.pad.data.model.SpaceSeason
import com.openbili.pad.data.model.SpaceSeries
import com.openbili.pad.data.model.SpaceUser
import com.openbili.pad.data.model.SpaceVideo
import com.openbili.pad.data.model.WatchLaterEntry
import com.openbili.pad.data.model.Comment
import com.openbili.pad.data.model.DanmakuItem
import com.openbili.pad.data.model.ImSession
import com.openbili.pad.data.model.FavFolder
import com.openbili.pad.data.model.FavFolderData
import com.openbili.pad.data.model.FavMediaData
import com.openbili.pad.data.model.FavPage
import com.openbili.pad.data.model.FeedData
import com.openbili.pad.data.model.FeedItem
import com.openbili.pad.data.model.HistoryData
import com.openbili.pad.data.model.HistoryEntry
import com.openbili.pad.data.model.DanmuEndpoint
import com.openbili.pad.data.model.LiveDanmuInfoData
import com.openbili.pad.data.model.LiveListData
import com.openbili.pad.data.model.LivePlayData
import com.openbili.pad.data.model.LiveRoom
import com.openbili.pad.data.model.LiveRoomInfo
import com.openbili.pad.data.model.LiveRoomInfoData
import com.openbili.pad.data.model.toInfo
import com.openbili.pad.data.model.toRoom
import com.openbili.pad.data.network.AppAuth
import com.openbili.pad.data.model.toVideoCard
import com.openbili.pad.data.model.PlayInfo
import com.openbili.pad.data.model.PlayUrlData
import com.openbili.pad.data.model.QualityOption
import com.openbili.pad.data.model.RegionData
import com.openbili.pad.data.model.RelationStatData
import com.openbili.pad.data.model.ReplyResponse
import com.openbili.pad.data.model.SearchData
import com.openbili.pad.data.model.VideoCard
import com.openbili.pad.data.model.VideoTag
import com.openbili.pad.data.model.VideoDetail
import com.openbili.pad.data.model.ViewData
import com.openbili.pad.data.model.httpsify
import com.openbili.pad.data.model.toComment
import com.openbili.pad.data.model.toDetail
import com.openbili.pad.data.model.toEntry
import com.openbili.pad.data.model.toVideoCard
import com.openbili.pad.data.network.BiliClient
import com.openbili.pad.util.protoBytes
import com.openbili.pad.util.runCatchingCancellable
import com.openbili.pad.data.network.RiskControlException
import com.openbili.pad.data.network.guardRisk
import com.openbili.pad.data.network.WbiSigner
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import java.util.zip.Inflater

class BiliRepository(
    private val client: BiliClient,
    private val signer: WbiSigner,
    private val grpc: com.openbili.pad.data.network.BiliGrpc? = null,
) {

    /** 关注 / 粉丝 / 分组接口（新代码放 RelationApi，不再堆进本文件） */
    internal val relationApi = RelationApi(client)

    /** 热门视频列表 */
    suspend fun popular(page: Int = 1, pageSize: Int = 30): List<VideoCard> {
        val url = "https://api.bilibili.com/x/web-interface/popular?ps=$pageSize&pn=$page"
        return requestFeed(url)
    }

    /** 排行榜（首页 banner 用它的前三名） */
    suspend fun ranking(limit: Int = 3): List<VideoCard> {
        val url = "https://api.bilibili.com/x/web-interface/ranking/v2?rid=0&type=all"
        return requestFeed(url).take(limit)
    }

    /** 首页推荐流（需要 WBI 签名）。fresh_idx 相当于页码，递增即换一批。 */
    suspend fun rcmdFeed(freshIdx: Int, pageSize: Int = 12): List<VideoCard> {
        val params = mapOf(
            "web_location" to "1430650",
            "y_num" to "5",
            "fresh_type" to "4",
            "feed_version" to "V8",
            "fresh_idx" to freshIdx.toString(),
            "fresh_idx_1h" to freshIdx.toString(),
            "brush" to if (freshIdx == 1) "0" else "1",
            "ps" to pageSize.toString(),
            "homepage_ver" to "1",
        )
        val url = "$RCMD_URL?" + signer.sign(params)
        return requestFeed(url)
    }

    /**
     * 首页卡片「不感兴趣」：Web 端同款接口（Cookie + csrf，无需 access_key）。
     * - 当前视频：goto=av,id=aid
     * - UP 主：再带 mid
     * - 类型/tag：再带 tag_id
     */
    suspend fun feedDislike(goto: String, aid: Long, mid: Long = 0, tagId: Long = 0): Boolean {
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val form = mutableMapOf(
            "goto" to goto,
            "id" to aid.toString(),
            "reason_id" to "0",
            "csrf" to csrf,
        )
        if (mid > 0) form["mid"] = mid.toString()
        if (tagId > 0) form["tag_id"] = tagId.toString()
        val body = client.postForm(
            "https://api.bilibili.com/x/web-interface/index/top/feed/dislike",
            form,
        )
        val root = JsonParser.parseString(body).asJsonObject
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) throw IOException(root.get("message")?.asString ?: "操作失败（$code）")
        return true
    }

    /** 添加至稍后再看 */
    suspend fun addToWatchLater(aid: Long): Boolean {
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val body = client.postForm(
            "https://api.bilibili.com/x/v2/history/toview/add",
            mapOf("aid" to aid.toString(), "csrf" to csrf),
        )
        val root = JsonParser.parseString(body).asJsonObject
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) throw IOException(root.get("message")?.asString ?: "添加失败（$code）")
        return true
    }

    /** 视频 tag 列表；首页负反馈菜单用第一个 tag 名显示「不感兴趣：{类型名}」 */
    suspend fun videoTags(bvid: String): List<VideoTag> {
        val body = client.get("https://api.bilibili.com/x/tag/archive/tags?bvid=$bvid")
        val root = JsonParser.parseString(body).asJsonObject
        if ((root.get("code")?.asInt ?: -1) != 0) return emptyList()
        val array = root.getAsJsonArray("data") ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element.asJsonObject
            VideoTag(
                id = obj.get("tag_id")?.asLong ?: 0L,
                name = obj.get("tag_name")?.asString.orEmpty(),
            )
        }.filter { it.id > 0 && it.name.isNotBlank() }
    }

    /** 视频详情 */
    suspend fun videoDetail(bvid: String): VideoDetail {
        val url = "https://api.bilibili.com/x/web-interface/view?bvid=$bvid"
        val type = object : TypeToken<BiliResponse<ViewData>>() {}.type
        val response: BiliResponse<ViewData> = client.gson.fromJson(client.get(url), type)
        guardRisk(client, response.code)
        val data = response.data
        if (response.code != 0 || data == null) throw IOException(response.message ?: "视频信息获取失败")
        return data.toDetail()
    }

    /** 相关推荐（该接口 data 直接是数组） */
    suspend fun related(bvid: String): List<VideoCard> {
        val url = "https://api.bilibili.com/x/web-interface/archive/related?bvid=$bvid"
        val type = object : TypeToken<BiliResponse<List<FeedItem>>>() {}.type
        val response: BiliResponse<List<FeedItem>> = client.gson.fromJson(client.get(url), type)
        guardRisk(client, response.code)
        if (response.code != 0) throw IOException(response.message ?: "相关推荐获取失败")
        // 原生不会把当前视频/重复项塞进「相关推荐」
        return response.data.orEmpty()
            .map { it.toVideoCard() }
            .filter { it.bvid.isNotBlank() && it.bvid != bvid && it.cover.isNotBlank() }
            .distinctBy { it.bvid }
    }

    /** 取流：DASH 音视频分离 */
    suspend fun playInfo(bvid: String, cid: Long, qn: Int): PlayInfo {
        val params = mapOf(
            "bvid" to bvid,
            "cid" to cid.toString(),
            "qn" to qn.toString(),
            "fnval" to "4048",
            "fnver" to "0",
            "fourk" to "1",
        )
        val url = "https://api.bilibili.com/x/player/wbi/playurl?" + signer.sign(params)
        val type = object : TypeToken<BiliResponse<PlayUrlData>>() {}.type
        val response: BiliResponse<PlayUrlData> = client.gson.fromJson(client.get(url), type)
        guardRisk(client, response.code)
        val data = response.data
        if (response.code != 0 || data == null) throw IOException(response.message ?: "取流失败 ${response.code}")

        val dash = data.dash
        if (dash == null) {
            val durl = data.durl?.firstOrNull()?.url
            if (!durl.isNullOrBlank()) {
                return PlayInfo(videoUrl = durl, audioUrl = "", qualityLabel = "默认", qualities = emptyList(), cid = cid)
            }
            throw IOException("没有可用的 DASH 流")
        }

        val qualities = data.accept_quality.orEmpty()
            .zip(data.accept_description.orEmpty())
            .map { (quality, label) -> QualityOption(quality, label) }

        val videos = dash.video.orEmpty()
        if (videos.isEmpty()) throw IOException("没有可用的视频流")

        val target = if (qn == 0) qualities.firstOrNull()?.qn ?: 80 else qn
        val candidates = videos.filter { it.id == target }.ifEmpty { videos }
        val video = candidates.minByOrNull { codecRank(it.codecs) } ?: videos.first()
        val audio = dash.audio.orEmpty().maxByOrNull { it.bandwidth }

        return PlayInfo(
            videoUrl = video.url.ifBlank { video.backupUrl?.firstOrNull().orEmpty() },
            audioUrl = audio?.url.orEmpty(),
            qualityLabel = qualities.firstOrNull { it.qn == video.id }?.label ?: "${video.height}P",
            qualities = qualities,
            cid = cid,
        )
    }

    // ---------------------------------------------------------------- 番剧（PGC）

    /** 番剧索引：按追番人数排序 */
    /** 番剧筛选条件（类型/年份/风格/季度...），注意必须同时带 season_type 和 type 两个参数 */
    suspend fun bangumiFilters(): List<BangumiFilterGroup> {
        val url = "https://api.bilibili.com/pgc/season/index/condition?season_type=1&type=1"
        val json = runCatching { client.get(url, referer = BANGUMI_REFERER) }.getOrNull()
            ?: return emptyList()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        val data = root.getAsJsonObject("data") ?: return emptyList()
        val filter = data.getAsJsonArray("filter") ?: return emptyList()
        return filter.mapNotNull { element ->
            val group = element as? JsonObject ?: return@mapNotNull null
            val field = group.get("field")?.asString.orEmpty()
            if (field.isBlank()) return@mapNotNull null
            val values = group.getAsJsonArray("values") ?: return@mapNotNull null
            BangumiFilterGroup(
                field = field,
                name = group.get("name")?.asString.orEmpty(),
                options = values.mapNotNull { v ->
                    val o = v as? JsonObject ?: return@mapNotNull null
                    BangumiFilterOption(
                        keyword = o.get("keyword")?.asString.orEmpty(),
                        name = o.get("name")?.asString.orEmpty(),
                    )
                },
            )
        }
    }

    suspend fun bangumiIndex(
        page: Int,
        pageSize: Int = 12,
        filters: Map<String, String> = emptyMap(),
    ): List<BangumiCard> {
        // 用 Map 组装参数：筛选值直接覆盖默认值，避免出现 year=0&year=2024 这种重复参数（会 400）
        val params = linkedMapOf(
            "season_type" to "1",
            "page" to page.toString(),
            "pagesize" to pageSize.toString(),
            "order" to "3",
            "st" to "1",
            "sort" to "0",
            "type" to "1",
            "area" to "0",
            "year" to "0",
            "style_id" to "-1",
            "season_version" to "-1",
            "spoken_language_type" to "-1",
            "is_finish" to "-1",
            "copyright" to "-1",
            "season_status" to "-1",
            "season_month" to "-1",
            "quarter" to "-1",
        )
        params.putAll(filters)
        // 年份等筛选项的 keyword 可能是区间（如 [2024,2025)），必须 URL 编码
        val query = params.entries.joinToString("&") {
            "${java.net.URLEncoder.encode(it.key, "UTF-8")}=${java.net.URLEncoder.encode(it.value, "UTF-8")}"
        }
        val url = "https://api.bilibili.com/pgc/season/index/result?$query"
        val type = object : TypeToken<BangumiIndexEnvelope>() {}.type
        val envelope: BangumiIndexEnvelope =
            client.gson.fromJson(client.get(url, referer = BANGUMI_REFERER), type)
        if (envelope.code != 0) throw IOException(envelope.message.ifBlank { "番剧索引加载失败" })
        return envelope.data?.list.orEmpty().map { it.toCard() }
    }

    /**
     * 番剧索引（带总数）：随机排序需要知道总页数才能在全量里抽样，
     * 这样新增番剧不需要改代码，下次取样就会自然包含。
     */
    suspend fun bangumiIndexPage(
        page: Int,
        pageSize: Int = 20,
        filters: Map<String, String> = emptyMap(),
    ): Pair<List<BangumiCard>, Int> {
        val params = linkedMapOf(
            "season_type" to "1",
            "page" to page.toString(),
            "pagesize" to pageSize.toString(),
            "order" to "3",
            "st" to "1",
            "sort" to "0",
            "type" to "1",
            "area" to "0",
            "year" to "0",
            "style_id" to "-1",
            "season_version" to "-1",
            "spoken_language_type" to "-1",
            "is_finish" to "-1",
            "copyright" to "-1",
            "season_status" to "-1",
            "season_month" to "-1",
            "quarter" to "-1",
        )
        params.putAll(filters)
        val query = params.entries.joinToString("&") {
            "${java.net.URLEncoder.encode(it.key, "UTF-8")}=${java.net.URLEncoder.encode(it.value, "UTF-8")}"
        }
        val url = "https://api.bilibili.com/pgc/season/index/result?$query"
        val type = object : TypeToken<BangumiIndexEnvelope>() {}.type
        val envelope: BangumiIndexEnvelope =
            client.gson.fromJson(client.get(url, referer = BANGUMI_REFERER), type)
        if (envelope.code != 0) throw IOException(envelope.message.ifBlank { "番剧索引加载失败" })
        return envelope.data?.list.orEmpty().map { it.toCard() } to (envelope.data?.total ?: 0)
    }

    /** 番剧详情 + 剧集列表 */
    suspend fun bangumiSeason(seasonId: Long): BangumiDetail {
        val url = "https://api.bilibili.com/pgc/view/web/season?season_id=$seasonId"
        val type = object : TypeToken<BangumiSeasonEnvelope>() {}.type
        val envelope: BangumiSeasonEnvelope =
            client.gson.fromJson(client.get(url, referer = BANGUMI_REFERER), type)
        if (envelope.code != 0) throw IOException(envelope.message.ifBlank { "番剧详情加载失败" })
        val season = envelope.result ?: throw IOException("番剧详情为空")
        return season.toDetail()
    }

    /** 番剧取流：走 PGC 播放接口，返回与点播一致的 PlayInfo */
    suspend fun bangumiPlayInfo(epId: Long, cid: Long, qn: Int): PlayInfo {
        val url = "https://api.bilibili.com/pgc/player/web/playurl" +
            "?ep_id=$epId&cid=$cid&qn=$qn&fnval=16&fnver=0&fourk=1"
        val type = object : TypeToken<PgcPlayEnvelope>() {}.type
        val envelope: PgcPlayEnvelope =
            client.gson.fromJson(client.get(url, referer = BANGUMI_REFERER), type)

        val data = envelope.result
        if (envelope.code != 0 || data == null) {
            throw IOException(envelope.message.ifBlank { "番剧取流失败 ${envelope.code}" })
        }

        val dash = data.dash ?: throw IOException("没有可用的 DASH 流")
        val videos = dash.video.orEmpty()
        if (videos.isEmpty()) throw IOException("没有可用的视频流")

        val qualities = data.accept_quality.orEmpty()
            .zip(data.accept_description.orEmpty())
            .map { (quality, label) -> QualityOption(quality, label) }

        val target = if (qn == 0) qualities.firstOrNull()?.qn ?: 80 else qn
        val candidates = videos.filter { it.id == target }.ifEmpty { videos }
        val video = candidates.minByOrNull { codecRank(it.codecs) } ?: videos.first()
        val audio = dash.audio.orEmpty().maxByOrNull { it.bandwidth }

        return PlayInfo(
            videoUrl = video.url.ifBlank { video.backupUrl?.firstOrNull().orEmpty() },
            audioUrl = audio?.url.orEmpty(),
            qualityLabel = qualities.firstOrNull { it.qn == video.id }?.label ?: "${video.height}P",
            qualities = qualities,
            cid = cid,
        )
    }

    /** 搜索视频（需要 WBI 签名） */    /** 热搜词（wbi/search/square，实测不带签名也能拿） */
    /**
     * 清晰度列表（gRPC `PlayViewUnite`）：比 REST playurl 多 4K / 1080P+ 等条目。
     *
     * `VideoVod` 字段号：aid=1 cid=2 qn=3 fnver=4 fnval=5 fourk=8；
     * 不传 qn/fnval 时服务端只回 360P/720P。
     */
    suspend fun playQualitiesGrpc(aid: Long, cid: Long): List<QualityOption> {
        val vod = protoBytes {
            varint(1, aid)
            varint(2, cid)
            varint(3, 80)      // qn=1080P
            varint(4, 0)       // fnver
            varint(5, 4048)    // fnval: DASH + 4K + HDR
            varint(8, 1)       // fourk
        }
        // PlayViewUniteReq: vod=1(嵌套), playCtrl=3
        val request = protoBytes {
            bytes(1, vod)
            varint(3, 1)
        }
        val response = grpc?.unary(
            "bilibili.app.playerunite.v1.Player/PlayViewUnite",
            request,
        ) ?: return emptyList()

        val top = com.openbili.pad.util.Proto.parse(response)
        val inner = com.openbili.pad.util.Proto.firstBytes(top, 1) ?: return emptyList()
        val innerFields = com.openbili.pad.util.Proto.parse(inner)
        val qualities = mutableListOf<QualityOption>()
        for (blob in com.openbili.pad.util.Proto.bytes(innerFields, 5)) {
            val group = com.openbili.pad.util.Proto.parse(blob)
            for (entryBlob in com.openbili.pad.util.Proto.bytes(group, 1)) {
                val entry = com.openbili.pad.util.Proto.parse(entryBlob)
                val qn = com.openbili.pad.util.Proto.int(entry, 1)
                val desc = com.openbili.pad.util.Proto.text(entry, 3).orEmpty()
                if (qn > 0 && desc.isNotBlank() && qualities.none { it.qn == qn }) {
                    qualities.add(QualityOption(qn = qn, label = desc))
                }
            }
        }
        return qualities
    }
    /** 搜索联想词（suggest 服务，无需 WBI） */
    suspend fun searchSuggest(term: String): List<String> {
        if (term.isBlank()) return emptyList()
        // 注意：suggest.bilibili.com 在部分网络下 DNS 不通，用搜索页同一个 suggest 服务
        val url = "https://s.search.bilibili.com/main/suggest?" +
            "term=" + java.net.URLEncoder.encode(term, "UTF-8") +
            "&main_ver=v1"
        val raw = runCatching {
            client.get(url, referer = "https://search.bilibili.com/")
        }.getOrNull() ?: return emptyList()
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        val tags = runCatching {
            root.getAsJsonObject("result")?.getAsJsonArray("tag")
        }.getOrNull() ?: return emptyList()
        return tags.mapNotNull { element ->
            runCatching {
                element.asJsonObject.get("value")?.asString?.takeIf { it.isNotBlank() }
            }.getOrNull()
        }.distinct().take(8)
    }

    suspend fun searchHotWords(): List<String> {
        val url = "https://api.bilibili.com/x/web-interface/wbi/search/square?limit=10"
        val raw = runCatching { client.get(url, referer = "https://www.bilibili.com/") }
            .getOrNull() ?: return emptyList()
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        val trending = runCatching {
            root.getAsJsonObject("data")?.getAsJsonObject("trending")
        }.getOrNull() ?: return emptyList()
        val items = runCatching { trending.getAsJsonArray("list") }.getOrNull()
            ?: return emptyList()
        return items.mapNotNull { element ->
            runCatching {
                element.asJsonObject.get("keyword")?.asString?.takeIf { it.isNotBlank() }
            }.getOrNull()
        }
    }
    suspend fun search(
        keyword: String,
        page: Int = 1,
        pageSize: Int = 20,
        order: String = "totalrank",
        /** 时长筛选："" 全部 / 1 <10 分钟 / 2 10-30 / 3 30-60 / 4 >60（原生同款分档） */
        duration: String = "",
        /** 分区筛选："" 全部 / 1 动画 / 4 游戏 / 36 知识 / 188 科技 / 160 生活 */
        tids: String = "",
    ): List<VideoCard> {
        val params = buildMap {
            put("search_type", "video")
            put("keyword", keyword)
            put("page", page.toString())
            put("page_size", pageSize.toString())
            put("order", order)
            put("web_location", "1430654")
            if (duration.isNotBlank()) put("duration", duration)
            if (tids.isNotBlank()) put("tids", tids)
        }
        val url = "https://api.bilibili.com/x/web-interface/wbi/search/type?" + signer.sign(params)
        val type = object : TypeToken<BiliResponse<SearchData>>() {}.type
        val response: BiliResponse<SearchData> = client.gson.fromJson(client.get(url), type)
        guardRisk(client, response.code)
        if (response.code != 0) throw IOException(response.message ?: "搜索失败 ${response.code}")
        return response.data?.result.orEmpty()
            .map { it.toVideoCard() }
            .filter { it.bvid.isNotBlank() && it.cover.isNotBlank() }
    }

    /** 番剧搜索（search_type=media_ft） */
    suspend fun searchMedia(keyword: String, page: Int = 1, pageSize: Int = 20): List<com.openbili.pad.data.model.SearchMediaCard> {
        val params = mapOf(
            "search_type" to "media_bangumi",
            "keyword" to keyword,
            "page" to page.toString(),
            "page_size" to pageSize.toString(),
            "web_location" to "1430654",
        )
        val url = "https://api.bilibili.com/x/web-interface/wbi/search/type?" + signer.sign(params)
        val type = object : TypeToken<BiliResponse<com.openbili.pad.data.model.SearchMediaData>>() {}.type
        val response: BiliResponse<com.openbili.pad.data.model.SearchMediaData> =
            client.gson.fromJson(client.get(url), type)
        guardRisk(client, response.code)
        if (response.code != 0) throw IOException(response.message ?: "番剧搜索失败 ${response.code}")
        return response.data?.result.orEmpty()
            .map { it.toCard() }
            .filter { it.seasonId > 0 && it.cover.isNotBlank() }
    }

    /** 用户搜索（search_type=bili_user） */
    suspend fun searchUsers(keyword: String, page: Int = 1, pageSize: Int = 20): List<com.openbili.pad.data.model.SearchUserCard> {
        val params = mapOf(
            "search_type" to "bili_user",
            "keyword" to keyword,
            "page" to page.toString(),
            "page_size" to pageSize.toString(),
            "web_location" to "1430654",
        )
        val url = "https://api.bilibili.com/x/web-interface/wbi/search/type?" + signer.sign(params)
        val type = object : TypeToken<BiliResponse<com.openbili.pad.data.model.SearchUserData>>() {}.type
        val response: BiliResponse<com.openbili.pad.data.model.SearchUserData> =
            client.gson.fromJson(client.get(url), type)
        guardRisk(client, response.code)
        if (response.code != 0) throw IOException(response.message ?: "用户搜索失败 ${response.code}")
        return response.data?.result.orEmpty()
            .map { it.toCard() }
            .filter { it.mid > 0 && it.name.isNotBlank() }
    }

    /** 评论列表（一级），needWbi=true */
    suspend fun comments(
        aid: Long,
        page: Int,
        pageSize: Int = 20,
        sort: Int = 3,
    ): Triple<List<Comment>, Boolean, Int> {
        // 经典评论列表接口：pn/ps 才能真正翻页（wbi/main 是游标接口，pn 无效，会导致只能看到第一屏）
        // 排序映射：sort=3 热度 -> classic sort=2；sort=2 最新 -> classic sort=0
        val sortParam = if (sort == 2) 0 else 2
        val url = "https://api.bilibili.com/x/v2/reply" +
            "?type=1&oid=$aid&pn=$page&ps=$pageSize&sort=$sortParam&nohot=0&plat=1"
        val type = object : TypeToken<BiliResponse<ReplyResponse>>() {}.type
        val response: BiliResponse<ReplyResponse> = client.gson.fromJson(client.get(url), type)
        guardRisk(client, response.code)
        if (response.code != 0) throw IOException(response.message ?: "评论获取失败 ${response.code}")
        val data = response.data
        val total = data?.page?.count ?: 0
        val hasMore = when {
            total > 0 -> page * pageSize < total
            else -> data?.is_end == false
        }
        return Triple(data?.replies.orEmpty().map { it.toComment() }, hasMore, total)
    }

    /** 楼中楼回复（点击「N 条回复」时拉取） */
    suspend fun replies(aid: Long, root: Long, page: Int = 1, pageSize: Int = 20): Pair<List<Comment>, Boolean> {
        val url = "https://api.bilibili.com/x/v2/reply/reply" +
            "?type=1&oid=$aid&root=$root&pn=$page&ps=$pageSize"
        val type = object : TypeToken<BiliResponse<ReplyResponse>>() {}.type
        val response: BiliResponse<ReplyResponse> = client.gson.fromJson(client.get(url), type)
        guardRisk(client, response.code)
        if (response.code != 0) throw IOException(response.message ?: "回复获取失败 ${response.code}")
        val data = response.data
        return data?.replies.orEmpty().map { it.toComment() } to (data?.is_end == false)
    }

    /** 评论点赞 / 取消点赞，需要 csrf（bili_jct） */
    suspend fun likeComment(aid: Long, rpid: Long, like: Boolean, csrf: String): Boolean {
        val form = mapOf(
            "oid" to aid.toString(),
            "type" to "1",
            "rpid" to rpid.toString(),
            "action" to if (like) "1" else "0",
            "csrf" to csrf,
        )
        val json = client.postForm("https://api.bilibili.com/x/v2/reply/action", form)
        val response = client.gson.fromJson(json, JsonObject::class.java)
        val code = response.get("code")?.asInt ?: -1
        if (code == -352 || code == -412) {
            client.coolDown(BiliClient.RISK_COOLDOWN_MS)
            throw RiskControlException("请求过于频繁，已自动暂停 30 秒，请稍后再试")
        }
        return code == 0
    }

    /** 关注数 / 粉丝数 */
    suspend fun relationStat(mid: Long): Pair<Long, Long> {
        val url = "https://api.bilibili.com/x/relation/stat?vmid=$mid"
        val type = object : TypeToken<BiliResponse<RelationStatData>>() {}.type
        val response: BiliResponse<RelationStatData> = client.gson.fromJson(client.get(url), type)
        guardRisk(client, response.code)
        val data = response.data ?: return 0L to 0L
        return data.following to data.follower
    }

    /** 关注关系：0 未关注，2 已关注，6 互粉 */
    suspend fun relationAttribute(mid: Long): Int {
        if (mid <= 0) return 0
        val json = runCatching { client.get("https://api.bilibili.com/x/relation?fid=$mid") }
            .getOrNull() ?: return 0
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return 0
        if (root.get("code")?.asInt != 0) return 0
        return root.getAsJsonObject("data")?.get("attribute")?.asInt ?: 0
    }

    /** 关注 / 取关；22014 表示已经关注，视作成功 */
    suspend fun modifyRelation(mid: Long, follow: Boolean) {
        if (mid <= 0) return
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val json = client.postForm(
            "https://api.bilibili.com/x/relation/modify",
            mapOf(
                "fid" to mid.toString(),
                "act" to if (follow) "1" else "2",
                "re_src" to "11",
                "csrf" to csrf,
            ),
        )
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("操作失败")
        val code = root.get("code")?.asInt ?: -1
        if (code != 0 && code != 22014) {
            throw IOException(root.get("message")?.asString ?: "操作失败 $code")
        }
    }
    // ---------------------------------------------------------------- UP 主主页

    /** UP 主信息：昵称/头像/签名/粉丝数/投稿数（space 系接口需要 WBI 签名） */
    suspend fun spaceUser(mid: Long): SpaceUser {
        if (mid <= 0) return SpaceUser()
        val infoParams = mapOf("mid" to mid.toString())
        val infoJson = runCatching {
            client.get(
                "https://api.bilibili.com/x/space/wbi/acc/info?" + signer.sign(infoParams),
                referer = "https://space.bilibili.com/$mid",
            )
        }.getOrNull()
        val info = infoJson?.let {
            runCatching { JsonParser.parseString(it).asJsonObject }.getOrNull()
        }?.takeIf { it.get("code")?.asInt == 0 }?.getAsJsonObject("data")

        val stat = runCatching { relationStat(mid) }.getOrDefault(0L to 0L)
        val archiveCount = runCatching {
            val cardJson = client.get("https://api.bilibili.com/x/web-interface/card?mid=$mid")
            val cardRoot = JsonParser.parseString(cardJson).asJsonObject
            cardRoot.getAsJsonObject("data")?.get("archive_count")?.asInt ?: 0
        }.getOrDefault(0)

        return SpaceUser(
            mid = mid,
            name = info?.get("name")?.asString.orEmpty(),
            face = httpsify(info?.get("face")?.asString.orEmpty()),
            sign = info?.get("sign")?.asString.orEmpty(),
            follower = stat.second,
            following = stat.first,
            archiveCount = archiveCount,
        )
    }

    /** UP 主的合集列表 */
    suspend fun spaceSeasons(mid: Long): List<SpaceSeason> {
        if (mid <= 0) return emptyList()
        val url = "https://api.bilibili.com/x/polymer/web-space/seasons_series_list" +
            "?mid=$mid&page_num=1&page_size=20"
        val json = runCatching {
            client.get(url, referer = "https://space.bilibili.com/$mid/video")
        }.getOrNull() ?: return emptyList()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        val lists = root.getAsJsonObject("data")?.getAsJsonObject("items_lists")
            ?: return emptyList()
        val seasons = lists.getAsJsonArray("seasons_list") ?: return emptyList()
        return seasons.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val meta = item.getAsJsonObject("meta") ?: return@mapNotNull null
            val seasonId = meta.get("season_id")?.asLong ?: return@mapNotNull null
            if (seasonId <= 0) return@mapNotNull null
            val cover = meta.get("cover")?.asString.orEmpty().ifBlank {
                item.getAsJsonArray("archives")
                    ?.firstOrNull()
                    ?.asJsonObject
                    ?.get("pic")?.asString.orEmpty()
            }
            SpaceSeason(
                seasonId = seasonId,
                name = meta.get("name")?.asString.orEmpty(),
                cover = httpsify(cover),
                count = meta.get("total")?.asInt ?: 0,
            )
        }
    }

    /** UP 主的系列列表 */
    suspend fun spaceSeries(mid: Long): List<SpaceSeries> {
        if (mid <= 0) return emptyList()
        val url = "https://api.bilibili.com/x/polymer/web-space/seasons_series_list" +
            "?mid=$mid&page_num=1&page_size=20"
        val json = runCatching {
            client.get(url, referer = "https://space.bilibili.com/$mid/video")
        }.getOrNull() ?: return emptyList()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        val lists = root.getAsJsonObject("data")?.getAsJsonObject("items_lists")
            ?: return emptyList()
        val series = lists.getAsJsonArray("series_list") ?: return emptyList()
        return series.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val meta = item.getAsJsonObject("meta") ?: return@mapNotNull null
            val seriesId = meta.get("series_id")?.asLong ?: return@mapNotNull null
            if (seriesId <= 0) return@mapNotNull null
            SpaceSeries(
                seriesId = seriesId,
                name = meta.get("name")?.asString.orEmpty(),
                count = meta.get("total")?.asInt ?: 0,
            )
        }
    }

    /** 系列内的视频列表 */
    suspend fun spaceSeriesArchives(
        mid: Long,
        seriesId: Long,
        page: Int = 1,
        pageSize: Int = 20,
    ): List<SpaceVideo> {
        if (mid <= 0 || seriesId <= 0) return emptyList()
        val url = "https://api.bilibili.com/x/series/archives" +
            "?mid=$mid&series_id=$seriesId&pn=$page&ps=$pageSize&only_normal=true&sort=desc"
        val json = runCatching {
            client.get(url, referer = "https://space.bilibili.com/$mid/channel/seriesdetail?sid=$seriesId")
        }.getOrNull() ?: return emptyList()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        val archives = root.getAsJsonObject("data")?.getAsJsonArray("archives")
            ?: return emptyList()
        return archives.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val bvid = item.get("bvid")?.asString.orEmpty()
            if (bvid.isBlank()) return@mapNotNull null
            SpaceVideo(
                bvid = bvid,
                title = item.get("title")?.asString.orEmpty(),
                cover = httpsify(item.get("pic")?.asString.orEmpty()),
                duration = formatSpaceDuration(item.get("duration")?.asLong ?: 0L),
                play = item.getAsJsonObject("stat")?.get("view")?.asLong ?: 0L,
                created = item.get("pubdate")?.asLong ?: 0L,
            )
        }
    }
    /** 合集内的视频列表 */
    suspend fun spaceSeasonArchives(
        mid: Long,
        seasonId: Long,
        page: Int = 1,
        pageSize: Int = 20,
        sortReverse: Boolean = false,
    ): List<SpaceVideo> {
        if (mid <= 0 || seasonId <= 0) return emptyList()
        val url = "https://api.bilibili.com/x/polymer/web-space/seasons_archives_list" +
            "?mid=$mid&season_id=$seasonId&sort_reverse=$sortReverse&page_num=$page&page_size=$pageSize"
        val json = runCatching {
            client.get(url, referer = "https://space.bilibili.com/$mid/channel/collectiondetail?sid=$seasonId")
        }.getOrNull() ?: return emptyList()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        val archives = root.getAsJsonObject("data")?.getAsJsonArray("archives")
            ?: return emptyList()
        return archives.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val bvid = item.get("bvid")?.asString.orEmpty()
            if (bvid.isBlank()) return@mapNotNull null
            SpaceVideo(
                bvid = bvid,
                title = item.get("title")?.asString.orEmpty(),
                cover = httpsify(item.get("pic")?.asString.orEmpty()),
                duration = formatSpaceDuration(item.get("duration")?.asLong ?: 0L),
                play = 0L,
                created = item.get("pubdate")?.asLong ?: 0L,
            )
        }
    }

    /** 秒数转 mm:ss / h:mm:ss */
    private fun formatSpaceDuration(seconds: Long): String {
        if (seconds <= 0) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }
    /** UP 主投稿视频列表（WBI 签名） */
    suspend fun spaceVideos(
        mid: Long,
        page: Int = 1,
        pageSize: Int = 20,
        order: String = "pubdate",
    ): List<SpaceVideo> = runCatchingCancellable {
        spaceVideoPage(mid, page, pageSize, order).items
    }.getOrDefault(emptyList())

    /** 投稿分页（带总数）；失败抛异常，调用方用 Errors.friendly 展示 */
    suspend fun spaceVideoPage(
        mid: Long,
        page: Int = 1,
        pageSize: Int = 20,
        order: String = "pubdate",
    ): SpaceVideoPage {
        if (mid <= 0) return SpaceVideoPage()
        val params = mapOf(
            "mid" to mid.toString(),
            "pn" to page.toString(),
            "ps" to pageSize.toString(),
            "order" to order,
            "platform" to "web",
        )
        val json = client.get(
            "https://api.bilibili.com/x/space/wbi/arc/search?" + signer.sign(params),
            referer = "https://space.bilibili.com/$mid/video",
        )
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw java.io.IOException("投稿数据解析失败")
        val code = root.get("code")?.asInt ?: -1
        guardRisk(client, code)
        if (code != 0) {
            val message = root.get("message")?.asString.orEmpty()
            throw java.io.IOException(message.ifBlank { "请求失败 $code" })
        }
        val data = root.getAsJsonObject("data") ?: return SpaceVideoPage()
        val vlist = data.getAsJsonObject("list")?.getAsJsonArray("vlist")
            ?: return SpaceVideoPage()
        val items = vlist.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val bvid = item.get("bvid")?.asString.orEmpty()
            if (bvid.isBlank()) return@mapNotNull null
            SpaceVideo(
                bvid = bvid,
                title = item.get("title")?.asString.orEmpty(),
                cover = httpsify(item.get("pic")?.asString.orEmpty()),
                duration = item.get("length")?.asString.orEmpty(),
                play = item.get("play")?.asLong ?: 0L,
                created = item.get("created")?.asLong ?: 0L,
            )
        }
        val total = data.getAsJsonObject("page")?.get("count")?.asInt ?: items.size
        return SpaceVideoPage(items, total)
    }
    /** 观看历史（需要登录）。字段类型不稳定，用 JsonObject 容错解析 */
    suspend fun history(page: Int = 1, pageSize: Int = 30): List<HistoryEntry> {
        val url = "https://api.bilibili.com/x/v2/history?pn=$page&ps=$pageSize"
        val root = runCatching {
            JsonParser.parseString(client.get(url)).asJsonObject
        }.getOrNull() ?: throw IOException("历史记录解析失败")

        val code = root.get("code")?.asInt ?: -1
        android.util.Log.i("BiliProfile", "history code=$code")
        guardRisk(client, code)
        if (code != 0) throw IOException(root.get("message")?.asString ?: "历史记录获取失败 $code")

        // 官方接口的 data 是数组；旧版本曾返回 {list: [...]}，两种都兼容
        val data = root.get("data")
        val array = when {
            data == null || data.isJsonNull -> return emptyList()
            data.isJsonArray -> data.asJsonArray
            data.isJsonObject -> data.asJsonObject.getAsJsonArray("list") ?: return emptyList()
            else -> return emptyList()
        }
        android.util.Log.i("BiliProfile", "history size=${array.size()}")
        return array.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val title = item.strOf("title")
            if (title.isBlank()) return@mapNotNull null
            val cover = item.strOf("cover").ifBlank { item.strOf("pic") }
            val bvid = item.strOf("bvid").ifBlank {
                item.getAsJsonObject("history")?.strOf("bvid").orEmpty()
            }
            val duration = item.intOf("duration")
            val progress = item.intOf("progress")
            val progressText = when {
                duration <= 0 -> ""
                progress < 0 -> "已看完"
                progress == 0 -> "未看"
                progress >= duration - 5 -> "已看完"
                else -> "看到 ${progress / 60} 分 ${progress % 60} 秒"
            }
            HistoryEntry(
                aid = item.get("aid")?.asLong
                    ?: item.getAsJsonObject("history")?.get("aid")?.asLong
                    ?: 0L,
                bvid = bvid,
                title = title,
                cover = httpsify(cover),
                upName = item.getAsJsonObject("owner")?.strOf("name")
                    ?: item.strOf("author_name"),
                progressText = progressText,
                durationSec = duration,
                progressSec = progress.coerceAtLeast(0),
            )
        }
    }

    /** 删除单条观看历史（kid 即 aid） */
    suspend fun deleteHistory(aid: Long): Boolean {
        if (aid <= 0) return false
        val url = "https://api.bilibili.com/x/v2/history/delete"
        val body = client.postForm(
            url,
            mapOf("kid" to aid.toString(), "csrf" to client.csrf()),
        )
        val root = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
            ?: return false
        val code = root.get("code")?.asInt ?: -1
        guardRisk(client, code)
        return code == 0
    }

    /** 清空观看历史 */
    suspend fun clearHistory(): Boolean {
        val url = "https://api.bilibili.com/x/v2/history/clear"
        val body = client.postForm(url, mapOf("csrf" to client.csrf()))
        val root = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
            ?: return false
        val code = root.get("code")?.asInt ?: -1
        guardRisk(client, code)
        return code == 0
    }

    /** 收藏夹列表 */
    suspend fun favFolders(mid: Long): List<FavFolder> {
        val url = "https://api.bilibili.com/x/v3/fav/folder/created/list-all?up_mid=$mid"
        val type = object : TypeToken<BiliResponse<FavFolderData>>() {}.type
        val response: BiliResponse<FavFolderData> = client.gson.fromJson(client.get(url), type)
        android.util.Log.i("BiliProfile", "fav code=${response.code} size=${response.data?.list?.size}")
        guardRisk(client, response.code)
        if (response.code != 0) throw IOException(response.message ?: "收藏夹获取失败 ${response.code}")
        return response.data?.list.orEmpty().filter { it.title.isNotBlank() }
    }

    /** 追番列表 */
    suspend fun bangumiList(mid: Long, page: Int = 1, pageSize: Int = 30): List<BangumiEntry> {
        // 两个坑：1) Referer 必须是 space 域名，否则 -400；2) ps 不能超过 30，传 50 也会 -400
        val size = pageSize.coerceIn(1, 30)
        val url = "https://api.bilibili.com/x/space/bangumi/follow/list" +
            "?type=1&follow_status=0&pn=$page&ps=$size&vmid=$mid"
        val type = object : TypeToken<BiliResponse<BangumiData>>() {}.type
        val response: BiliResponse<BangumiData> = client.gson.fromJson(
            client.get(url, referer = "https://space.bilibili.com/$mid/bangumi"),
            type,
        )
        android.util.Log.i("BiliProfile", "bangumi code=${response.code} size=${response.data?.list?.size}")
        guardRisk(client, response.code)
        if (response.code != 0) throw IOException(response.message ?: "追番获取失败 ${response.code}")
        return response.data?.list.orEmpty().map { it.toEntry() }
    }

    /** 新建收藏夹；返回新收藏夹 id */
    suspend fun createFavFolder(title: String): Long {
        val name = title.trim()
        if (name.isBlank()) throw IOException("收藏夹名称不能为空")
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val json = client.postForm(
            "https://api.bilibili.com/x/v3/fav/folder/add",
            mapOf("title" to name, "privacy" to "0", "csrf" to csrf),
        )
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("新建收藏夹失败")
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) {
            throw IOException(root.get("message")?.asString ?: "新建收藏夹失败 $code")
        }
        return root.getAsJsonObject("data")?.get("id")?.asLong ?: 0L
    }

    /** 重命名收藏夹 */
    suspend fun renameFavFolder(folderId: Long, title: String) {
        if (folderId <= 0) return
        val name = title.trim()
        if (name.isBlank()) throw IOException("名称不能为空")
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val json = client.postForm(
            "https://api.bilibili.com/x/v3/fav/folder/edit",
            mapOf("media_id" to folderId.toString(), "title" to name, "privacy" to "0", "csrf" to csrf),
        )
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("重命名失败")
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) throw IOException(root.get("message")?.asString ?: "重命名失败 $code")
    }

    /** 删除收藏夹 */
    suspend fun deleteFavFolder(folderId: Long) {
        if (folderId <= 0) return
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val json = client.postForm(
            "https://api.bilibili.com/x/v3/fav/folder/del",
            mapOf("media_ids" to folderId.toString(), "csrf" to csrf),
        )
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("删除收藏夹失败")
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) throw IOException(root.get("message")?.asString ?: "删除收藏夹失败 $code")
    }
    /** 收藏夹内容 */
    suspend fun favItems(mediaId: Long, page: Int = 1, pageSize: Int = 24): FavPage {
        val url = "https://api.bilibili.com/x/v3/fav/resource/list" +
            "?media_id=$mediaId&pn=$page&ps=$pageSize&platform=web"
        val type = object : TypeToken<BiliResponse<FavMediaData>>() {}.type
        val response: BiliResponse<FavMediaData> = client.gson.fromJson(client.get(url), type)
        guardRisk(client, response.code)
        if (response.code != 0) throw IOException(response.message ?: "收藏内容获取失败 ${response.code}")
        val items = response.data?.medias.orEmpty().mapNotNull { it.toVideoCard() }
        return FavPage(
            items = items,
            hasMore = response.data?.has_more == true,
            total = response.data?.info?.media_count ?: items.size,
        )
    }

    /** 分区排行榜（分区动态接口已下线，用排行榜代替）。一次返回约 100 条，不分页 */
    suspend fun rankFeed(rid: Int): List<VideoCard> {
        val url = "https://api.bilibili.com/x/web-interface/ranking/v2?rid=$rid&type=all"
        return requestFeed(url)
    }

    /** 直播推荐房间 */
    suspend fun liveRooms(page: Int = 1): List<LiveRoom> {
        val url = "https://api.live.bilibili.com/xlive/web-interface/v1/webMain/getMoreRecList" +
            "?platform=web&page=$page"
        val type = object : TypeToken<BiliResponse<LiveListData>>() {}.type
        val response: BiliResponse<LiveListData> =
            client.gson.fromJson(client.get(url, referer = LIVE_REFERER), type)
        guardRisk(client, response.code)
        if (response.code != 0) throw IOException(response.message ?: "直播列表获取失败 ${response.code}")
        return response.data?.recommend_room_list.orEmpty()
            .map { it.toRoom() }
            .filter { it.roomId > 0 && it.cover.isNotBlank() }
    }

    /** 我关注的主播（含未开播），用于直播页顶部「我的关注」 */
    suspend fun liveFollowing(pageSize: Int = 30): List<LiveRoom> {
        val url = "https://api.live.bilibili.com/xlive/web-ucenter/v1/xfetter/GetWebList" +
            "?page=1&page_size=$pageSize"
        val json = runCatching { client.get(url, referer = LIVE_REFERER) }.getOrNull()
            ?: return emptyList()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        val list = root.getAsJsonObject("data")?.getAsJsonArray("list") ?: return emptyList()
        return list.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val roomId = item.get("roomid")?.asLong
                ?: item.get("room_id")?.asLong
                ?: return@mapNotNull null
            if (roomId <= 0) return@mapNotNull null
            val liveStatus = item.get("live_status")?.asInt ?: 1
            LiveRoom(
                roomId = roomId,
                title = item.get("title")?.asString ?: item.get("roomname")?.asString.orEmpty(),
                uname = item.get("uname")?.asString ?: item.get("nickname")?.asString.orEmpty(),
                cover = httpsify(
                    item.get("cover_from_user")?.asString
                        ?: item.get("keyframe")?.asString
                        ?: item.get("face")?.asString.orEmpty(),
                ),
                area = item.get("area_name")?.asString.orEmpty(),
                online = item.get("online")?.asLong ?: 0L,
                isLive = liveStatus == 1,
            )
        }
    }

    /** 直播间基本信息（标题、主播、分区、简介） */
    suspend fun liveRoomInfo(roomId: Long): LiveRoomInfo {
        val url = "https://api.live.bilibili.com/xlive/web-room/v1/index/getInfoByRoom?room_id=$roomId"
        val type = object : TypeToken<BiliResponse<LiveRoomInfoData>>() {}.type
        val response: BiliResponse<LiveRoomInfoData> =
            client.gson.fromJson(client.get(url, referer = LIVE_REFERER), type)
        guardRisk(client, response.code)
        if (response.code != 0) throw IOException(response.message ?: "直播间信息获取失败 ${response.code}")
        return response.data?.toInfo() ?: LiveRoomInfo("", "", "", "", "", 0, "", "")
    }

    /** 官方礼物表：id -> 名称（SEND_GIFT/COMBO_SEND 缺名字时反查） */
    suspend fun liveGiftNames(roomId: Long): Map<Int, String> = runCatching {
        val url = "https://api.live.bilibili.com/xlive/web-room/v1/giftPanel/giftConfig" +
            "?platform=pc&room_id=$roomId"
        val root = JsonParser.parseString(client.get(url, referer = LIVE_REFERER)).asJsonObject
        val list = root.getAsJsonObject("data")?.getAsJsonArray("list")
            ?: return@runCatching emptyMap()
        list.mapNotNull { el ->
            val obj = el.asJsonObject
            val id = obj.get("id")?.asInt ?: return@mapNotNull null
            val name = obj.get("name")?.asString ?: return@mapNotNull null
            id to name
        }.toMap()
    }.getOrDefault(emptyMap())
    /**
     * 弹幕服务器端点：优先 App 端接口（下发 7824 端口），失败再退旧版 getConf。
     * 新增 access_key 用途时同步更新 [com.openbili.pad.data.network.AppAuthScope]。
     */
    suspend fun liveDanmuInfo(roomId: Long): DanmuEndpoint {
        val accessKey = client.accessKey()

        // 1) App 端接口（需要 TV 扫码得到的 access_key）
        if (accessKey.isNotBlank()) {
            runCatching {
                val query = AppAuth.appQuery(
                    mapOf(
                        "id" to roomId.toString(),
                        "type" to "0",
                        "access_key" to accessKey,
                    ),
                )
                val url = "https://api.live.bilibili.com/xlive/app-room/v1/index/getDanmuInfo?$query"
                val type = object : TypeToken<BiliResponse<LiveDanmuInfoData>>() {}.type
                val response: BiliResponse<LiveDanmuInfoData> =
                    client.gson.fromJson(client.get(url, referer = LIVE_REFERER), type)
                android.util.Log.i(
                    "BiliProfile",
                    "appRoomDanmu code=${response.code} hosts=${response.data?.host_list?.size}",
                )
                if (response.code == 0) {
                    val data = response.data
                    val host = data?.host_list?.firstOrNull()
                    if (host != null && data.token.isNotBlank()) {
                        return DanmuEndpoint(
                            host = host.host,
                            port = host.port,
                            wssPort = host.wss_port,
                            token = data.token,
                        )
                    }
                }
            }
        }

        // 2) 旧版接口兜底
        val legacyUrl = "https://api.live.bilibili.com/room/v1/Danmu/getConf" +
            "?room_id=$roomId&platform=pc"
        val legacyType = object : TypeToken<BiliResponse<LiveDanmuInfoData>>() {}.type
        val legacy: BiliResponse<LiveDanmuInfoData> =
            client.gson.fromJson(client.get(legacyUrl, referer = LIVE_REFERER), legacyType)
        android.util.Log.i("BiliProfile", "danmuConf code=${legacy.code}")
        if (legacy.code == 0) {
            val data = legacy.data
            if (data != null && data.token.isNotBlank()) {
                val host = data.host.ifBlank { data.host_list?.firstOrNull()?.host.orEmpty() }
                if (host.isNotBlank()) {
                    val entry = data.host_list?.firstOrNull()
                    return DanmuEndpoint(
                        host = host,
                        port = entry?.port ?: 2243,
                        wssPort = entry?.wss_port ?: 443,
                        token = data.token,
                    )
                }
            }
        }
        throw IOException("弹幕服务器获取失败")
    }

    /** 直播取流：优先 HLS（m3u8），ExoPlayer 可直接播 */
    suspend fun livePlayUrl(roomId: Long, qn: Int = 10000): String {
        val url = "https://api.live.bilibili.com/xlive/web-room/v2/index/getRoomPlayInfo" +
            "?room_id=$roomId&protocol=0,1&format=0,1,2&codec=0,1&qn=$qn&platform=web&ptype=8"
        val type = object : TypeToken<BiliResponse<LivePlayData>>() {}.type
        val response: BiliResponse<LivePlayData> =
            client.gson.fromJson(client.get(url, referer = LIVE_REFERER), type)
        guardRisk(client, response.code)
        if (response.code != 0) throw IOException(response.message ?: "直播取流失败 ${response.code}")

        val streams = response.data?.playurl_info?.playurl?.stream.orEmpty()
        // 优先 HLS，容器优先 fmp4；编码优先 avc（兼容性最好）
        val hls = streams.firstOrNull { it.protocol_name == "http_hls" }
        val chosen = hls ?: streams.firstOrNull() ?: throw IOException("直播间未开播")
        val format = chosen.format.orEmpty()
            .sortedBy { if (it.format_name == "fmp4") 0 else 1 }
            .firstOrNull() ?: throw IOException("没有可用的直播流")
        val codec = format.codec.orEmpty()
            .sortedBy { if (it.codec_name == "avc") 0 else 1 }
            .firstOrNull() ?: throw IOException("没有可用的直播编码")
        val info = codec.url_info.orEmpty().firstOrNull() ?: throw IOException("直播地址缺失")
        return info.host + codec.base_url + info.extra
    }

    /** 主播的投稿（直播页「TA 的动态」用） */
    suspend fun upVideos(mid: Long, pageSize: Int = 8): List<VideoCard> {
        val params = mapOf(
            "mid" to mid.toString(),
            "pn" to "1",
            "ps" to pageSize.toString(),
            "order" to "pubdate",
            "platform" to "web",
            "web_location" to "1550101",
        )
        val url = "https://api.bilibili.com/x/space/wbi/arc/search?" + signer.sign(params)
        val json = client.get(url, referer = "https://space.bilibili.com/$mid")
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return emptyList()
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) return emptyList()
        val vlist = root.getAsJsonObject("data")
            ?.getAsJsonObject("list")
            ?.getAsJsonArray("vlist") ?: return emptyList()
        return vlist.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            VideoCard(
                bvid = item.strOf("bvid"),
                title = item.strOf("title"),
                cover = httpsify(item.strOf("pic")),
                durationSec = com.openbili.pad.data.model.parseDuration(item.strOf("length")),
                upName = item.strOf("author"),
                upFace = "",
                viewCount = item.intOf("play").toLong(),
                danmakuCount = item.intOf("video_review").toLong(),
            )
        }.filter { it.bvid.isNotBlank() }
    }

    // ---------------------------------------------------------------- 点赞

    /**
     * 是否已点赞。注意官方接口只能判断「近期」是否点过赞，
     * 很久以前点赞的视频会返回 false。
     */
    suspend fun hasLike(aid: Long): Boolean {
        if (aid <= 0) return false
        val json = runCatching {
            client.get("https://api.bilibili.com/x/web-interface/archive/has/like?aid=$aid")
        }.getOrNull() ?: return false
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return false
        if (root.get("code")?.asInt != 0) return false
        return root.get("data")?.asInt == 1
    }

    /**
     * 点赞 / 取消点赞。
     * 官方约定 `like` 参数：1 点赞，2 取消（传 0 会返回 -400）。
     */
    suspend fun setLike(aid: Long, liked: Boolean) {
        if (aid <= 0) return
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val json = client.postForm(
            "https://api.bilibili.com/x/web-interface/archive/like",
            mapOf(
                "aid" to aid.toString(),
                "like" to if (liked) "1" else "2",
                "csrf" to csrf,
            ),
        )
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("点赞失败")
        val code = root.get("code")?.asInt ?: -1
        // 65006 = 重复点赞，视作成功
        if (code != 0 && code != 65006) {
            throw IOException(root.get("message")?.asString ?: "点赞失败 $code")
        }
    }

    /** 是否已追番：翻关注列表查（season 详情接口不返回 is_follow） */
    suspend fun isBangumiFollowed(seasonId: Long, mid: Long): Boolean {
        if (seasonId <= 0 || mid <= 0) return false
        for (page in 1..4) {
            val list = runCatching { bangumiList(mid, page, 30) }.getOrElse { return false }
            if (list.isEmpty()) return false
            if (list.any { it.seasonId == seasonId }) return true
        }
        return false
    }

    /** 追番 / 取消追番 */
    suspend fun setBangumiFollow(seasonId: Long, follow: Boolean) {
        if (seasonId <= 0) return
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val url = if (follow) {
            "https://api.bilibili.com/pgc/web/follow/add"
        } else {
            "https://api.bilibili.com/pgc/web/follow/del"
        }
        val json = client.postForm(
            url,
            mapOf("season_id" to seasonId.toString(), "csrf" to csrf),
        )
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("追番失败")
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) {
            throw IOException(root.get("message")?.asString ?: "追番失败 $code")
        }
    }

    /**
     * 投币。官方约定：`multiply` 1 或 2 枚，`select_like` 是否同时点赞。
     * 已投过币会返回 34005（超出投币限制）。
     */
    suspend fun addCoin(aid: Long, count: Int = 1, alsoLike: Boolean = true) {
        if (aid <= 0) return
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val json = client.postForm(
            "https://api.bilibili.com/x/web-interface/coin/add",
            mapOf(
                "aid" to aid.toString(),
                "multiply" to count.coerceIn(1, 2).toString(),
                "select_like" to if (alsoLike) "1" else "0",
                "csrf" to csrf,
            ),
        )
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("投币失败")
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) {
            throw IOException(
                when (code) {
                    34005 -> "该视频已投过币"
                    -101 -> "登录已失效，请重新扫码登录"
                    -111 -> "CSRF 校验失败，请重新登录"
                    else -> root.get("message")?.asString ?: "投币失败 $code"
                },
            )
        }
    }

    /** 已投币数（0 表示没投过） */
    suspend fun archiveCoins(aid: Long): Int {
        if (aid <= 0) return 0
        // 注意：这里不能吞异常。三连必须区分「确实没投过」与「查询失败」，
        // 后者若当 0 处理会重复投币扣币。
        val json = client.get("https://api.bilibili.com/x/web-interface/archive/coins?aid=$aid")
        val root = JsonParser.parseString(json).asJsonObject
        val code = root.get("code")?.asInt ?: -1
        guardRisk(client, code)
        if (code != 0) {
            throw java.io.IOException(root.get("message")?.asString ?: "投币状态获取失败 $code")
        }
        return root.getAsJsonObject("data")?.get("multiply")?.asInt ?: 0
    }

    /** 该视频所在的收藏夹 id 列表（接口需要 WBI 签名） */
    suspend fun favoriteFolderIds(rid: Long, type: Int = 2): List<Long> {
        if (rid <= 0) return emptyList()
        val params = mapOf("rid" to rid.toString(), "type" to type.toString())
        val json = runCatching {
            client.get(
                "https://api.bilibili.com/x/v3/fav/resource/ids?" + signer.sign(params),
                referer = "https://www.bilibili.com/",
            )
        }.getOrNull() ?: return emptyList()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        return root.getAsJsonArray("data")?.mapNotNull {
            runCatching { it.asJsonObject.get("id")?.asLong }.getOrNull()
        }.orEmpty()
    }

    /** 收藏 / 取消收藏到指定收藏夹 */
    suspend fun setFavorite(rid: Long, folderId: Long, favorite: Boolean = true, type: Int = 2) {
        if (rid <= 0 || folderId <= 0) return
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val form = mutableMapOf(
            "rid" to rid.toString(),
            "type" to type.toString(),
            "add_media_ids" to if (favorite) folderId.toString() else "",
            "del_media_ids" to if (favorite) "" else folderId.toString(),
            "csrf" to csrf,
        )
        val json = client.postForm(
            "https://api.bilibili.com/x/v3/fav/resource/deal",
            form,
        )
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("收藏失败")
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) {
            throw IOException(root.get("message")?.asString ?: "收藏失败 $code")
        }
    }

    /** UP 空间的动态列表 */
    suspend fun spaceDynamics(mid: Long, page: Int = 1): Pair<List<DynamicItem>, Boolean> {
        if (mid <= 0) return emptyList<DynamicItem>() to false
        val url = "https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/space" +
            "?host_mid=$mid&page=$page"
        val json = runCatching {
            client.get(url, referer = "https://space.bilibili.com/$mid/dynamic")
        }.getOrNull() ?: return emptyList<DynamicItem>() to false
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList<DynamicItem>() to false
        if (root.get("code")?.asInt != 0) return emptyList<DynamicItem>() to false
        val data = root.getAsJsonObject("data") ?: return emptyList<DynamicItem>() to false
        val items = data.getAsJsonArray("items") ?: return emptyList<DynamicItem>() to false
        val hasMore = data.get("has_more")?.asBoolean ?: false
        return parseDynamicItems(items) to hasMore
    }

    /** UP 的公开收藏夹（网页版 space 的「收藏」标签） */
    suspend fun spaceFavFolders(mid: Long): List<FavFolder> {
        if (mid <= 0) return emptyList()
        val url = "https://api.bilibili.com/x/v3/fav/folder/created/list?up_mid=$mid&pn=1&ps=30"
        val json = runCatching {
            client.get(url, referer = "https://space.bilibili.com/$mid/favlist")
        }.getOrNull() ?: return emptyList()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        val list = root.getAsJsonObject("data")?.getAsJsonArray("list") ?: return emptyList()
        return list.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val id = item.get("id")?.asLong ?: return@mapNotNull null
            FavFolder(
                id = id,
                title = item.get("title")?.asString.orEmpty(),
                media_count = item.get("media_count")?.asInt ?: 0,
            )
        }
    }
    // ---------------------------------------------------------------- 消息中心

    /** 消息未读数（回复 + @ + 赞） */
    suspend fun msgUnread(): Int {
        val json = runCatching {
            client.get("https://api.bilibili.com/x/msgfeed/unread", referer = "https://message.bilibili.com/")
        }.getOrNull() ?: return 0
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return 0
        if (root.get("code")?.asInt != 0) return 0
        val data = root.getAsJsonObject("data") ?: return 0
        fun at(key: String) = data.get(key)?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
        // 现在三个分类都有入口，未读口径与原生一致：回复 + @ + 赞
        return at("reply") + at("at") + at("like")
    }
    /** 消息未读明细：reply / at / like 三个分类 */
    // ---------------- 私信 ----------------

    /** 会话列表（网页版接口，需登录 Cookie） */
    suspend fun imSessions(): List<ImSession> {
        val url = "https://api.vc.bilibili.com/session_svr/v1/session_svr/get_sessions" +
            "?session_type=1&group_id=0&end_seqno=1&size=50"
        val json = runCatching {
            client.get(url, referer = "https://message.bilibili.com/")
        }.getOrNull() ?: return emptyList()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        val list = root.getAsJsonObject("data")?.getAsJsonArray("session_list") ?: return emptyList()
        return list.mapNotNull { el ->
            val obj = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val talkerId = obj.get("talker_id")?.asLong ?: return@mapNotNull null
            val last = obj.getAsJsonObject("last_msg")
            val lastType = last?.get("msg_type")?.asInt ?: 1
            val raw = last?.get("content")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            ImSession(
                talkerId = talkerId,
                name = "",
                face = "",
                unread = obj.get("unread_count")?.asInt ?: 0,
                lastText = imPreview(lastType, raw),
                lastTs = ((last?.get("timestamp")?.asLong ?: 0L) / 1000L),
            )
        }
    }

    /** 会话详情（对方昵称/头像），按 mid 批量查卡片 */
    suspend fun imUsers(mids: List<Long>): Map<Long, Pair<String, String>> {
        if (mids.isEmpty()) return emptyMap()
        val url = "https://api.vc.bilibili.com/account/v1/user/cards?uids=" +
            mids.joinToString("%2C")
        val json = runCatching {
            client.get(url, referer = "https://message.bilibili.com/")
        }.getOrNull() ?: return emptyMap()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyMap()
        if (root.get("code")?.asInt != 0) return emptyMap()
        val arr = root.getAsJsonArray("data") ?: return emptyMap()
        return arr.mapNotNull { el ->
            val o = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val mid = o.get("mid")?.asLong ?: return@mapNotNull null
            val name = o.get("name")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            val face = o.get("face")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            mid to (name to face)
        }.toMap()
    }

    /** 会话消息（升序返回） */
    suspend fun imMessages(talkerId: Long, size: Int = 50): List<com.openbili.pad.data.model.ImMessage> {
        val url = "https://api.vc.bilibili.com/svr_sync/v1/svr_sync/fetch_session_msgs" +
            "?talker_id=$talkerId&session_type=1&size=$size"
        val json = runCatching {
            client.get(url, referer = "https://message.bilibili.com/")
        }.getOrNull() ?: return emptyList()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        val arr = root.getAsJsonObject("data")?.getAsJsonArray("messages") ?: return emptyList()
        val mine = client.uid()
        return arr.mapNotNull { el ->
            val o = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val type = o.get("msg_type")?.asInt ?: 1
            val raw = o.get("content")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            val sender = o.get("sender_uid")?.asLong ?: 0L
            // 分享卡片（msg_type=7）：content 是 {title,thumb,id,author,source}
            var cardTitle = ""
            var cardCover = ""
            var cardId = 0L
            var cardAuthor = ""
            var cardSource = 0
            if (type == 7 && raw.trim().startsWith("{")) {
                runCatching {
                    val card = JsonParser.parseString(raw).asJsonObject
                    cardTitle = card.get("title")?.asString.orEmpty()
                    cardCover = card.get("thumb")?.asString.orEmpty()
                    cardId = card.get("id")?.asLong ?: 0L
                    cardAuthor = card.get("author")?.asString.orEmpty()
                    cardSource = card.get("source")?.asInt ?: 0
                }
            }
            com.openbili.pad.data.model.ImMessage(
                key = o.get("msg_key")?.asLong ?: 0L,
                senderUid = sender,
                // 分享卡等消息偶尔给秒级时间戳；统一归一到毫秒，显示层不再换算
                timestamp = com.openbili.pad.data.model.imTimestampToMillis(
                    o.get("timestamp")?.asLong ?: 0L,
                ),
                type = type,
                text = imPreview(type, raw),
                mine = mine != 0L && sender == mine,
                cardTitle = cardTitle,
                cardCover = cardCover,
                cardId = cardId,
                cardAuthor = cardAuthor,
                cardSource = cardSource,
            )
        }.sortedBy { it.timestamp }
    }

    /**
     * 发送私信。
     * 写操作：实现保留，真机验证需要用户明确同意（避免误发）。
     */
    /** 标记会话已读（原生同款：session_svr/update_ack） */
    suspend fun imAck(talkerId: Long): Boolean {
        if (talkerId <= 0) return false
        return runCatching {
            val json = client.postForm(
                "https://api.vc.bilibili.com/session_svr/v1/session_svr/update_ack",
                mapOf(
                    "talker_id" to talkerId.toString(),
                    "session_type" to "1",
                    "csrf" to client.csrf(),
                ),
                referer = "https://message.bilibili.com/",
            )
            val obj = JsonParser.parseString(json).asJsonObject
            obj.get("code")?.asInt == 0
        }.getOrDefault(false)
    }

    suspend fun imSend(talkerId: Long, text: String): Boolean {
        val me = client.uid()
        if (me == 0L || text.isBlank()) return false
        val content = buildString {
            append("{\"content\":\"")
            append(text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n"))
            append("\"}")
        }
        val form = mapOf(
            "msg[sender_uid]" to me.toString(),
            "msg[receiver_id]" to talkerId.toString(),
            "msg[receiver_type]" to "1",
            "msg[msg_type]" to "1",
            "msg[msg_status]" to "0",
            "msg[content]" to content,
            "msg[timestamp]" to (System.currentTimeMillis() / 1000L).toString(),
            "msg[dev_id]" to "web",
            "csrf" to client.csrf(),
        )
        val json = runCatching {
            client.postForm(
                "https://api.vc.bilibili.com/web_im/v1/web_im/send_msg",
                form,
                referer = "https://message.bilibili.com/",
            )
        }.getOrNull() ?: return false
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return false
        return root.get("code")?.asInt == 0
    }

    /** 消息体 → 一行可读文本（文本直接显示，卡片取标题） */
    private fun imPreview(type: Int, raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) {
            val obj = runCatching { JsonParser.parseString(trimmed).asJsonObject }.getOrNull()
            if (obj != null) {
                val title = obj.get("title")?.takeIf { it.isJsonPrimitive }?.asString
                val desc = obj.get("desc")?.takeIf { it.isJsonPrimitive }?.asString
                val content = obj.get("content")?.takeIf { it.isJsonPrimitive }?.asString
                return when {
                    !content.isNullOrBlank() -> content
                    !title.isNullOrBlank() -> "[" + title + "]"
                    !desc.isNullOrBlank() -> desc
                    else -> "[卡片消息]"
                }
            }
        }
        return when (type) {
            2 -> "[图片]"
            7 -> "[视频]"
            10 -> if (trimmed.isBlank()) "[系统消息]" else trimmed
            else -> trimmed.ifBlank { "[消息]" }
        }
    }
    suspend fun msgUnreadDetail(): Map<String, Int> {
        val json = runCatching {
            client.get("https://api.bilibili.com/x/msgfeed/unread", referer = "https://message.bilibili.com/")
        }.getOrNull() ?: return emptyMap()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return emptyMap()
        if (root.get("code")?.asInt != 0) return emptyMap()
        val data = root.getAsJsonObject("data") ?: return emptyMap()
        fun at(key: String) = data.get(key)?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
        return mapOf(
            "reply" to at("reply"),
            "at" to at("at"),
            "like" to at("like"),
        )
    }

    /** 收到的回复（type = "reply"） */
    suspend fun msgReplies(page: Int = 1): List<FeedMessage> =
        msgFeed("https://api.bilibili.com/x/msgfeed/reply?pn=$page&ps=20&platform=web")

    /** 收到的赞（接口数据在 data.latest / data.total 下，单独解析） */
    suspend fun msgLikes(page: Int = 1): List<FeedMessage> {
        val json = runCatching {
            client.get(
                "https://api.bilibili.com/x/msgfeed/like?pn=$page&ps=20&platform=web",
                referer = "https://message.bilibili.com/",
            )
        }.getOrNull() ?: return emptyList()
        return parseMsgLikeFeed(json)
    }

    /** @我的（原生同款分类，实测 x/msgfeed/at 可用） */
    suspend fun msgAt(page: Int = 1): List<FeedMessage> =
        msgFeed("https://api.bilibili.com/x/msgfeed/at?pn=$page&ps=20&platform=web")

    private suspend fun msgFeed(url: String): List<FeedMessage> {
        val json = runCatching {
            client.get(url, referer = "https://message.bilibili.com/")
        }.getOrNull() ?: return emptyList()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        val items = root.getAsJsonObject("data")?.getAsJsonArray("items") ?: return emptyList()
        return items.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val user = item.objOrNull("user")
            val detail = item.objOrNull("item")
            val content = detail?.strOrEmpty("root_reply_content").orEmpty()
                .ifBlank { detail?.strOrEmpty("source_content").orEmpty() }
                .ifBlank { detail?.strOrEmpty("message").orEmpty() }
            FeedMessage(
                id = item.get("id")?.asLong ?: 0L,
                userName = user?.strOrEmpty("nickname").orEmpty(),
                userFace = httpsify(user?.strOrEmpty("avatar").orEmpty()),
                business = detail?.strOrEmpty("business").orEmpty(),
                content = content,
                sourceTitle = detail?.strOrEmpty("title").orEmpty(),
                uri = detail?.strOrEmpty("uri").orEmpty(),
                time = item.get("reply_time")?.asLong
                    ?: item.get("like_time")?.asLong
                    ?: 0L,
            )
        }
    }
    // ---------------------------------------------------------------- 动态

    /** 关注的人的动态流；返回 (列表, 是否还有下一页) */
    suspend fun feedDynamics(page: Int = 1): Pair<List<DynamicItem>, Boolean> {
        val url = "https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/all" +
            "?type=all&page=$page&timezone_offset=-480"
        val json = runCatching {
            client.get(url, referer = "https://t.bilibili.com/")
        }.getOrNull() ?: return emptyList<DynamicItem>() to false
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList<DynamicItem>() to false
        guardRisk(client, root.get("code")?.asInt ?: -1)
        if (root.get("code")?.asInt != 0) {
            throw IOException(root.get("message")?.asString ?: "动态加载失败")
        }
        val data = root.getAsJsonObject("data") ?: return emptyList<DynamicItem>() to false
        val items = data.getAsJsonArray("items") ?: return emptyList<DynamicItem>() to false
        val hasMore = data.get("has_more")?.asBoolean ?: false

        val parsed = parseDynamicItems(items)
        return parsed to hasMore
    }
    // ---------------------------------------------------------------- 稍后再看

    /** 稍后再看列表（接口有约 10 秒缓存延迟） */
    suspend fun watchLater(): List<WatchLaterEntry> {
        val json = runCatching {
            client.get("https://api.bilibili.com/x/v2/history/toview")
        }.getOrNull() ?: return emptyList()
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return emptyList()
        if (root.get("code")?.asInt != 0) return emptyList()
        val list = root.getAsJsonObject("data")?.getAsJsonArray("list") ?: return emptyList()
        return list.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val bvid = item.get("bvid")?.asString.orEmpty()
            if (bvid.isBlank()) return@mapNotNull null
            WatchLaterEntry(
                aid = item.get("aid")?.asLong ?: 0L,
                bvid = bvid,
                title = item.get("title")?.asString.orEmpty(),
                cover = httpsify(item.get("pic")?.asString.orEmpty()),
                durationSec = item.get("duration")?.asInt ?: 0,
                progressSec = item.get("progress")?.asInt ?: 0,
                upName = item.getAsJsonObject("owner")?.get("name")?.asString.orEmpty(),
            )
        }
    }

    /** 加入稍后再看 */
    suspend fun addWatchLater(aid: Long) {
        if (aid <= 0) return
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val json = client.postForm(
            "https://api.bilibili.com/x/v2/history/toview/add",
            mapOf("aid" to aid.toString(), "csrf" to csrf),
        )
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
        val code = root?.get("code")?.asInt ?: -1
        if (code != 0) throw IOException(root?.get("message")?.asString ?: "加入稍后再看失败 $code")
    }

    /** 从稍后再看移除 */
    suspend fun removeWatchLater(aid: Long) {
        if (aid <= 0) return
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val json = client.postForm(
            "https://api.bilibili.com/x/v2/history/toview/del",
            mapOf("aid" to aid.toString(), "csrf" to csrf),
        )
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
        val code = root?.get("code")?.asInt ?: -1
        if (code != 0) throw IOException(root?.get("message")?.asString ?: "移出稍后再看失败 $code")
    }
    // ---------------------------------------------------------------- 发评论

    /**
     * 发表评论；返回 rpid。
     * root/parent 都为 0 表示一级评论；回复某条评论时 root 与 parent 都传该评论的 rpid。
     */
    suspend fun postComment(
        oid: Long,
        message: String,
        root: Long = 0,
        parent: Long = 0,
    ): Long {
        if (oid <= 0) throw IOException("评论目标无效")
        val text = message.trim()
        if (text.isBlank()) throw IOException("评论内容不能为空")
        if (text.length > 1000) throw IOException("评论最多 1000 字")
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")

        val form = mutableMapOf(
            "type" to "1",
            "oid" to oid.toString(),
            "message" to text,
            "plat" to "1",
            "csrf" to csrf,
        )
        if (root > 0) form["root"] = root.toString()
        if (parent > 0) form["parent"] = parent.toString()

        val json = client.postForm("https://api.bilibili.com/x/v2/reply/add", form)
        val obj = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("评论发送失败")
        val code = obj.get("code")?.asInt ?: -1
        if (code != 0) {
            throw IOException(commentErrorText(code, obj.get("message")?.asString))
        }
        return obj.getAsJsonObject("data")?.get("rpid")?.asLong ?: 0L
    }

    /** 删除自己的评论（用于测试清理） */
    suspend fun deleteComment(oid: Long, rpid: Long) {
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val json = client.postForm(
            "https://api.bilibili.com/x/v2/reply/del",
            mapOf(
                "type" to "1",
                "oid" to oid.toString(),
                "rpid" to rpid.toString(),
                "csrf" to csrf,
            ),
        )
        val obj = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("删除评论失败")
        val code = obj.get("code")?.asInt ?: -1
        if (code != 0) {
            throw IOException(commentErrorText(code, obj.get("message")?.asString))
        }
    }

    private fun commentErrorText(code: Int, message: String?): String = when (code) {
        -101 -> "登录已失效，请重新扫码登录"
        -111 -> "CSRF 校验失败，请重新登录"
        -509 -> "发送太频繁，请稍后再试"
        12002 -> "评论区已关闭"
        12016 -> "评论包含敏感内容"
        12025 -> "评论字数过多"
        12051 -> "重复评论，请勿刷屏"
        else -> message ?: "操作失败 $code"
    }

    // ---------------------------------------------------------------- 播放进度（云端）

    /** 读取服务端续播点（毫秒）；未登录或无记录返回 0 */
    suspend fun playbackProgress(aid: Long, cid: Long): Long {
        if (aid <= 0 || cid <= 0) return 0L
        val json = runCatching {
            client.get(
                "https://api.bilibili.com/x/player/v2?aid=$aid&cid=$cid",
                referer = "https://www.bilibili.com/",
            )
        }.getOrNull() ?: return 0L
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return 0L
        if (root.get("code")?.asInt != 0) return 0L
        val data = root.getAsJsonObject("data") ?: return 0L
        return data.get("last_play_time")?.asLong?.takeIf { it > 0 } ?: 0L
    }

    /** 上报播放进度（秒），让其他客户端也能续播 */
    suspend fun reportProgress(aid: Long, cid: Long, seconds: Long) {
        if (aid <= 0 || cid <= 0 || seconds <= 0) return
        val csrf = client.csrf()
        if (csrf.isBlank()) return
        runCatching {
            client.postForm(
                "https://api.bilibili.com/x/v2/history/report",
                mapOf(
                    "aid" to aid.toString(),
                    "cid" to cid.toString(),
                    "progress" to seconds.toString(),
                    "csrf" to csrf,
                    "platform" to "web",
                ),
            )
        }
    }

    /** 弹幕：XML 接口，返回可能是 deflate 压缩的字节流 */
    /**
     * 发送弹幕（原生 theseus2 同样走这条 REST：`x/v2/dm/post`）。
     *
     * 关键点：**Referer 必须是具体视频页**（`https://www.bilibili.com/video/<bvid>`），
     * 用站点根路径会返回 `-400 请求错误`。
     * `progress` 单位是毫秒，`mode`：1 滚动 / 4 底部 / 5 顶部。
     */
    suspend fun sendDanmaku(
        cid: Long,
        bvid: String,
        msg: String,
        progressMs: Long,
        mode: Int = 1,
        color: Int = 0xFFFFFF,
        fontSize: Int = 25,
    ): Long {
        val token = client.csrf()
        if (token.isBlank()) throw IOException("登录已失效")
        val form = mapOf(
            "type" to "1",
            "oid" to cid.toString(),
            "msg" to msg,
            "progress" to progressMs.coerceAtLeast(0L).toString(),
            "color" to color.toString(),
            "fontsize" to fontSize.toString(),
            "pool" to "0",
            "mode" to mode.toString(),
            "plat" to "1",
            "rnd" to (System.currentTimeMillis() / 1000L).toString(),
            "bvid" to bvid,
            "csrf" to token,
        )
        val raw = client.postForm(
            "https://api.bilibili.com/x/v2/dm/post",
            form,
            referer = "https://www.bilibili.com/video/$bvid",
        )
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
            ?: throw IOException("弹幕发送失败")
        guardRisk(client, root.get("code")?.asInt ?: -1)
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) {
            throw IOException(root.get("message")?.asString ?: "弹幕发送失败（$code）")
        }
        val data = runCatching { root.getAsJsonObject("data") }.getOrNull()
        return data?.get("dmid")?.let { if (it.isJsonPrimitive) it.asLong else 0L } ?: 0L
    }

    /**
     * 字幕轨道列表（REST：`x/player/v2` 的 `subtitle.subtitles`）。
     * 返回 `lan -> (lanDoc, url)`，url 需要补 `https:`。
     */
    suspend fun subtitleTracks(aid: Long, cid: Long, bvid: String): List<com.openbili.pad.data.model.SubtitleTrack> {
        // 用 Wbi 签名的 player/wbi/v2：未签名接口实测会随机返回别的视频的 AI 字幕
        val url = "https://api.bilibili.com/x/player/wbi/v2?" +
            signer.sign(mapOf("aid" to aid.toString(), "cid" to cid.toString(), "bvid" to bvid))
        val raw = client.get(url, referer = "https://www.bilibili.com/video/$bvid")
        android.util.Log.i("SubProbe", "tracks req aid=$aid cid=$cid bvid=$bvid")
        android.util.Log.i("SubProbe", "subs raw=${raw.substringAfter("\"subtitles\"", "").take(260)}")
        val root = JsonParser.parseString(raw).asJsonObject
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) throw IOException("player/v2 code=$code ${root.get("message")}")
        val data = root.getAsJsonObject("data")
        val subtitle = data.getAsJsonObject("subtitle")
        val items = subtitle.getAsJsonArray("subtitles")
        return items.mapNotNull { element ->
            runCatching {
                val obj = element.asJsonObject
                val lan = obj.get("lan")?.asString.orEmpty()
                val lanDoc = obj.get("lan_doc")?.asString.orEmpty()
                val rawUrl = obj.get("subtitle_url")?.asString.orEmpty()
                if (rawUrl.isBlank()) return@runCatching null
                val url = if (rawUrl.startsWith("//")) "https:$rawUrl" else rawUrl
                com.openbili.pad.data.model.SubtitleTrack(lan = lan, label = lanDoc, url = url)
            }.getOrNull()
        }
    }

    /** 视频简要信息：bvid + 播放数（私信分享卡片用） */
    suspend fun videoBrief(aid: Long): Pair<String, Long>? {
        if (aid <= 0) return null
        val raw = runCatching {
            client.get(
                "https://api.bilibili.com/x/web-interface/view?aid=$aid",
                referer = "https://www.bilibili.com/",
            )
        }.getOrNull() ?: return null
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return null
        if ((root.get("code")?.asInt ?: -1) != 0) return null
        val data = root.getAsJsonObject("data") ?: return null
        val bvid = data.get("bvid")?.asString.orEmpty()
        val view = data.getAsJsonObject("stat")?.get("view")?.asLong ?: 0L
        android.util.Log.i("ImCard", "brief aid=$aid -> bvid=$bvid view=$view")
        return if (bvid.isBlank()) null else bvid to view
    }

    /** 当前登录用户基本信息（发评论后本地即时插入用） */
    suspend fun myInfo(): Pair<String, String>? {
        val raw = runCatching { client.get("https://api.bilibili.com/x/space/myinfo") }.getOrNull() ?: return null
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return null
        if ((root.get("code")?.asInt ?: -1) != 0) return null
        val data = root.getAsJsonObject("data") ?: return null
        val name = data.get("name")?.asString.orEmpty()
        var face = data.get("face")?.asString.orEmpty()
        if (face.startsWith("//")) face = "https:$face"
        return name to face
    }

    /**
     * 云端观看历史里的「上次看到的分P」：`x/web-interface/history/cursor?bvid=…`
     * 返回 (cid, page, 已看秒数)，没有记录时返回 null。
     */
    suspend fun historyPlayback(bvid: String): Triple<Long, Int, Int>? {
        val url = "https://api.bilibili.com/x/web-interface/history/cursor" +
            "?ps=1&max=0&view_at=0&business=&bvid=$bvid"
        val raw = runCatching { client.get(url) }.getOrNull() ?: return null
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return null
        if ((root.get("code")?.asInt ?: -1) != 0) return null
        val list = runCatching {
            root.getAsJsonObject("data").getAsJsonArray("list")
        }.getOrNull() ?: return null
        val item = list.firstOrNull()?.asJsonObject ?: return null
        val history = item.getAsJsonObject("history") ?: return null
        val cid = history.get("cid")?.asLong ?: 0L
        val page = history.get("page")?.asInt ?: 0
        val progressSec = item.get("progress")?.asInt ?: 0
        if (cid <= 0) return null
        android.util.Log.i("SubProbe", "history cid=$cid page=$page progress=$progressSec bvid=$bvid")
        return Triple(cid, page, progressSec)
    }

    /**
     * 评论表情面板（原生 App 同款接口：`x/emote/user/panel?business=reply`）。
     * 返回每个表情包的 `[表情名]` 文本与图片地址。
     */
    suspend fun emojiPanel(): List<com.openbili.pad.data.model.EmojiPack> {
        val base = fetchEmojiPackages(
            "https://api.bilibili.com/x/emote/user/panel?business=reply",
        )
        // 附加表情包（热门/活动等）：原生用 `x/emote/package/more`，返回分组里的 list
        val extra = runCatching {
            val raw = client.get(
                "https://api.bilibili.com/x/emote/package/more?business=reply",
                referer = "https://www.bilibili.com",
            )
            val root = JsonParser.parseString(raw).asJsonObject
            if ((root.get("code")?.asInt ?: -1) != 0) return@runCatching emptyList()
            val groups = root.getAsJsonObject("data").getAsJsonArray("packages")
            groups.flatMap { group ->
                val list = group.asJsonObject.getAsJsonArray("list") ?: return@flatMap emptyList()
                parseEmojiPacks(list)
            }
        }.getOrDefault(emptyList())
        return (base + extra).distinctBy { it.name }.filter { it.emotes.isNotEmpty() }
    }

    /** 按关键词搜索表情（用于评论里出现、但不在面板包里的表情，如装扮/活动表情） */
    suspend fun emojiSearch(keyword: String): List<com.openbili.pad.data.model.EmojiItem> {
        val encoded = java.net.URLEncoder.encode(keyword, "UTF-8")
        val raw = client.get(
            "https://api.bilibili.com/x/emote/panel/search?business=reply&keyword=$encoded",
            referer = "https://www.bilibili.com",
        )
        val root = JsonParser.parseString(raw).asJsonObject
        if ((root.get("code")?.asInt ?: -1) != 0) return emptyList()
        val list = root.getAsJsonObject("data").getAsJsonArray("list") ?: return emptyList()
        return list.mapNotNull { e ->
            runCatching {
                val item = e.asJsonObject
                val text = item.get("text")?.asString.orEmpty()
                var url = item.get("url")?.asString.orEmpty()
                if (url.startsWith("//")) url = "https:$url"
                if (text.isBlank() || url.isBlank()) null
                else com.openbili.pad.data.model.EmojiItem(text = text, url = url)
            }.getOrNull()
        }
    }

    private suspend fun fetchEmojiPackages(url: String): List<com.openbili.pad.data.model.EmojiPack> {
        val raw = client.get(url, referer = "https://www.bilibili.com")
        val root = JsonParser.parseString(raw).asJsonObject
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) throw IOException("emote panel code=$code ${root.get("message")}")
        val packages = root.getAsJsonObject("data").getAsJsonArray("packages")
        return parseEmojiPacks(packages)
    }

    private fun parseEmojiPacks(
        packages: com.google.gson.JsonArray,
    ): List<com.openbili.pad.data.model.EmojiPack> = packages.mapNotNull { element ->
        runCatching {
            val pack = element.asJsonObject
            val emotes = pack.getAsJsonArray("emote")?.mapNotNull { e ->
                runCatching {
                    val item = e.asJsonObject
                    val text = item.get("text")?.asString.orEmpty()
                    var url = item.get("url")?.asString.orEmpty()
                    if (url.startsWith("//")) url = "https:$url"
                    if (text.isBlank() || url.isBlank()) null
                    else com.openbili.pad.data.model.EmojiItem(text = text, url = url)
                }.getOrNull()
            }.orEmpty()
            com.openbili.pad.data.model.EmojiPack(
                id = pack.get("id")?.asLong ?: 0L,
                name = pack.get("text")?.asString.orEmpty(),
                emotes = emotes,
            )
        }.getOrNull()
    }.filter { it.emotes.isNotEmpty() }

    /** 拉取字幕内容（aisubtitle 的 JSON，不需要额外鉴权） */
    suspend fun subtitleCues(url: String): List<com.openbili.pad.data.model.SubtitleCue> {
        android.util.Log.i("SubProbe", "cues fetch url=${url.takeLast(48)}")
        val raw = runCatching { client.get(url, referer = "https://www.bilibili.com/") }
            .getOrNull() ?: return emptyList()
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
            ?: return emptyList()
        val body = runCatching { root.getAsJsonArray("body") }.getOrNull() ?: return emptyList()
        return body.mapNotNull { element ->
            runCatching {
                val obj = element.asJsonObject
                com.openbili.pad.data.model.SubtitleCue(
                    from = obj.get("from")?.asDouble ?: return@runCatching null,
                    to = obj.get("to")?.asDouble ?: return@runCatching null,
                    text = obj.get("content")?.asString.orEmpty().trim(),
                )
            }.getOrNull()
        }.filter { it.text.isNotBlank() }
    }
    suspend fun danmaku(cid: Long): List<DanmakuItem> {
        val bytes = client.getBytes(
            "https://api.bilibili.com/x/v1/dm/list.so?oid=$cid",
            referer = "https://www.bilibili.com/",
        )
        val xml = String(inflateIfNeeded(bytes), Charsets.UTF_8)
        return parseDanmakuXml(xml)
    }

    // ---------------------------------------------------------------- utils


    private suspend fun requestFeed(url: String): List<VideoCard> {
        val type = object : TypeToken<BiliResponse<FeedData>>() {}.type
        val response: BiliResponse<FeedData> = client.gson.fromJson(client.get(url), type)
        guardRisk(client, response.code)
        if (response.code != 0) throw IOException(response.message ?: "接口错误 ${response.code}")
        return response.data?.entries.orEmpty()
            .map { it.toVideoCard() }
            .filter { it.bvid.isNotBlank() && it.cover.isNotBlank() }
    }

    private fun codecRank(codecs: String): Int = when {
        codecs.startsWith("avc1") -> 0
        codecs.startsWith("hev1") || codecs.startsWith("hvc1") -> 1
        codecs.startsWith("av01") -> 2
        else -> 3
    }

    /** .so 弹幕接口有时返回 raw deflate，有时是明文 XML */
    private fun inflateIfNeeded(bytes: ByteArray): ByteArray {
        if (bytes.isEmpty() || bytes[0] == '<'.code.toByte()) return bytes
        return try {
            val inflater = Inflater(true)
            inflater.setInput(bytes)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (!inflater.finished()) {
                val read = inflater.inflate(buffer)
                if (read == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buffer, 0, read)
                }
            }
            inflater.end()
            out.toByteArray()
        } catch (e: Exception) {
            bytes
        }
    }

    private fun parseDanmakuXml(xml: String): List<DanmakuItem> {
        val result = ArrayList<DanmakuItem>(1024)
        try {
            val parser = android.util.Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT && result.size < MAX_DANMAKU) {
                if (event == XmlPullParser.START_TAG && parser.name == "d") {
                    val attr = parser.getAttributeValue(null, "p")
                    val text = parser.nextText()
                    if (!attr.isNullOrBlank() && text.isNotBlank()) {
                        val parts = attr.split(',')
                        val timeSec = parts.getOrNull(0)?.toFloatOrNull() ?: 0f
                        val mode = parts.getOrNull(1)?.toIntOrNull() ?: 1
                        val color = parts.getOrNull(3)?.toLongOrNull()?.toInt() ?: 0xFFFFFF
                        result += DanmakuItem(
                            timeMs = (timeSec * 1000).toLong(),
                            mode = mode,
                            color = 0xFF000000.toInt() or (color and 0xFFFFFF),
                            text = text,
                        )
                    }
                    event = parser.next()
                    continue
                }
                event = parser.next()
            }
        } catch (e: Exception) {
            // 解析中断时返回已拿到的部分
        }
        return result
    }

    /** 动态评论列表（type/oid 来自 DynamicItem.commentType / commentId） */
    suspend fun dynamicComments(type: Int, oid: String, page: Int = 1): List<Comment> {
        if (type <= 0 || oid.isBlank()) return emptyList()
        val next = ((page - 1) * 20).toString()
        val url = "https://api.bilibili.com/x/v2/reply/main" +
            "?type=$type&oid=$oid&mode=2&next=$next&ps=20"
        val json = runCatching {
            client.get(url, referer = "https://t.bilibili.com/")
        }.getOrNull() ?: return emptyList()
        val replyType = object : TypeToken<BiliResponse<ReplyResponse>>() {}.type
        val response: BiliResponse<ReplyResponse>? = runCatching {
            client.gson.fromJson<BiliResponse<ReplyResponse>>(json, replyType)
        }.getOrNull()
        if (response == null) return emptyList()
        if (response.code != 0) return emptyList()
        return response.data?.replies.orEmpty().map { it.toComment() }
    }

    /** 楼中楼：某条评论下的回复 */
    suspend fun dynamicReplies(
        type: Int,
        oid: String,
        root: Long,
        page: Int = 1,
    ): List<Comment> {
        if (type <= 0 || oid.isBlank() || root <= 0L) return emptyList()
        val url = "https://api.bilibili.com/x/v2/reply/reply" +
            "?type=$type&oid=$oid&root=$root&pn=$page&ps=20"
        val json = runCatching {
            client.get(url, referer = "https://t.bilibili.com/")
        }.getOrNull() ?: return emptyList()
        val replyType = object : TypeToken<BiliResponse<ReplyResponse>>() {}.type
        val response: BiliResponse<ReplyResponse> = runCatching {
            client.gson.fromJson<BiliResponse<ReplyResponse>>(json, replyType)
        }.getOrNull() ?: return emptyList()
        if (response.code != 0) return emptyList()
        return response.data?.replies.orEmpty().map { it.toComment() }
    }

    /** 删除自己的动态评论 */
    suspend fun deleteDynamicComment(type: Int, oid: String, rpid: Long) {
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val json = client.postForm(
            "https://api.bilibili.com/x/v2/reply/del",
            mapOf("type" to type.toString(), "oid" to oid, "rpid" to rpid.toString(), "csrf" to csrf),
        )
        val obj = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("删除评论失败")
        val code = obj.get("code")?.asInt ?: -1
        if (code != 0) throw IOException(commentErrorText(code, obj.get("message")?.asString))
    }

    /** 给动态评论点赞 / 取消 */
    /**
     * 动态点赞 / 取消。
     *
     * 原生走 gRPC（`bilibili.app.dynamic.v2.Dynamic/DynThumb`），网页端 REST 同样可用，但有两个坑：
     * 1. body 必须是 **JSON**（表单会 4100001 参数错误）
     * 2. `csrf` 必须放 **query**（放 body 会 -111 CSRF 校验失败）
     * `up=1` 点赞、`up=0` 取消。
     */
    /**
     * 动态转发（网页口径，实测通过）：
     * `POST x/dynamic/feed/create/dyn?platform=web&csrf=` with body
     * `{ dyn_req: { content, scene: 4, upload_id, meta, option }, web_repost_src: { dyn_id_str } }`
     *
     * 注意：字段名是 `web_repost_src`（不是 `repost_src`），`scene` 必须是 4；
     * 这两个是网页前端 `create/dyn` 的真实约定，写错会只创建一个普通动态。
     */
    suspend fun repostDynamic(dynId: String, content: String): String {
        val token = client.csrf()
        if (token.isBlank()) throw IOException("登录已失效")
        val uid = client.uid()
        val uploadId = "${uid}_${System.currentTimeMillis() / 1000}_${(1000..9999).random()}"

        val contents = com.google.gson.JsonArray().apply {
            add(com.google.gson.JsonObject().apply {
                addProperty("raw_text", content)
                addProperty("type", 1)
            })
        }
        val meta = com.google.gson.JsonObject().apply {
            add("app_meta", com.google.gson.JsonObject().apply {
                addProperty("from", "create.dynamic.web")
                addProperty("mobi_app", "web")
            })
        }
        val dynReq = com.google.gson.JsonObject().apply {
            add("content", com.google.gson.JsonObject().apply {
                add("contents", contents)
            })
            addProperty("scene", 4)
            addProperty("upload_id", uploadId)
            add("meta", meta)
            add("option", com.google.gson.JsonObject().apply { addProperty("aigc", 2) })
        }
        val body = com.google.gson.JsonObject().apply {
            add("dyn_req", dynReq)
            add("web_repost_src", com.google.gson.JsonObject().apply {
                addProperty("dyn_id_str", dynId)
            })
        }
        val url = "https://api.bilibili.com/x/dynamic/feed/create/dyn?platform=web&csrf=$token"
        val raw = client.postJson(url, body.toString(), referer = "https://t.bilibili.com/")
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
            ?: throw IOException("转发失败（响应异常）")
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) {
            throw IOException(root.get("message")?.asString.orEmpty().ifBlank { "转发失败 $code" })
        }
        return root.getAsJsonObject("data")?.get("dyn_id_str")?.asString.orEmpty()
    }
    suspend fun likeDynamic(dynId: String, like: Boolean) {
        val token = client.csrf()
        if (token.isBlank()) throw IOException("登录已失效")
        val url = "https://api.bilibili.com/x/dynamic/feed/dyn/thumb?csrf=$token"
        val body = "{\"dyn_id_str\":\"$dynId\",\"up\":${if (like) 1 else 0}}"
        val raw = client.postJson(url, body, referer = "https://t.bilibili.com/")
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
            ?: throw IOException("动态点赞失败")
        guardRisk(client, root.get("code")?.asInt ?: -1)
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) {
            throw IOException(root.get("message")?.asString ?: "动态点赞失败（$code）")
        }
    }
    suspend fun likeDynamicComment(type: Int, oid: String, rpid: Long, like: Boolean): Boolean {
        val csrf = client.csrf()
        if (csrf.isBlank()) return false
        val json = client.postForm(
            "https://api.bilibili.com/x/v2/reply/action",
            mapOf(
                "type" to type.toString(),
                "oid" to oid,
                "rpid" to rpid.toString(),
                "action" to if (like) "1" else "0",
                "csrf" to csrf,
            ),
        )
        val obj = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return false
        return (obj.get("code")?.asInt ?: -1) == 0
    }

    /** 当前登录用户 mid（判断"自己的评论"用） */
    fun myMid(): Long = client.uid()

    /** 发表动态评论；root/parent 非 0 时表示回复某条评论 */
    suspend fun postDynamicComment(
        type: Int,
        oid: String,
        message: String,
        root: Long = 0L,
        parent: Long = 0L,
    ) {
        if (type <= 0 || oid.isBlank()) throw IOException("缺少评论参数")
        val text = message.trim()
        if (text.isBlank()) throw IOException("评论不能为空")
        val csrf = client.csrf()
        if (csrf.isBlank()) throw IOException("请先登录")
        val form = mutableMapOf(
            "oid" to oid,
            "type" to type.toString(),
            "message" to text,
            "csrf" to csrf,
        )
        if (root > 0L) {
            form["root"] = root.toString()
            form["parent"] = parent.toString()
        }
        val json = client.postForm("https://api.bilibili.com/x/v2/reply/add", form)
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: throw IOException("评论发送失败")
        val code = root.get("code")?.asInt ?: -1
        if (code != 0) throw IOException(root.get("message")?.asString ?: "评论发送失败 $code")
    }
    /** 动态详情（复用同一套字段解析） */
    suspend fun dynamicDetail(id: String): DynamicItem? {
        if (id.isBlank()) return null
        val url = "https://api.bilibili.com/x/polymer/web-dynamic/v1/detail?id=$id"
        val json = runCatching {
            client.get(url, referer = "https://t.bilibili.com/")
        }.getOrNull() ?: return null
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return null
        if (root.get("code")?.asInt != 0) return null
        val item = root.getAsJsonObject("data")?.getAsJsonObject("item") ?: return null
        val array = com.google.gson.JsonArray()
        array.add(item)
        return parseDynamicItems(array).firstOrNull()
    }

    private companion object {
        const val RCMD_URL = "https://api.bilibili.com/x/web-interface/wbi/index/top/feed/rcmd"
        const val MAX_DANMAKU = 4000
        const val LIVE_REFERER = "https://live.bilibili.com/"
        const val BANGUMI_REFERER = "https://www.bilibili.com/bangumi/"
    }
}

/** PGC 播放接口的信封（结果在 result 而不是 data） */
private data class PgcPlayEnvelope(
    val code: Int = -1,
    val message: String = "",
    val result: PlayUrlData? = null,
)

/** JSON 字段容错读取：有些接口同一字段可能是字符串也可能是数字 */
private fun JsonObject.strOf(name: String): String {
    val element = get(name) ?: return ""
    if (element.isJsonNull) return ""
    return if (element.isJsonPrimitive && element.asJsonPrimitive.isString) {
        element.asString
    } else {
        element.toString().trim('"')
    }
}

private fun JsonObject.intOf(name: String): Int {
    val element = get(name) ?: return 0
    if (!element.isJsonPrimitive) return 0
    if (element.asJsonPrimitive.isNumber) return runCatching { element.asInt }.getOrDefault(0)
    if (element.asJsonPrimitive.isString) return element.asString.toIntOrNull() ?: 0
    return 0
}
// ---------------------------------------------------------------- JSON 安全取值

private fun JsonObject.objOrNull(key: String): JsonObject? =
    get(key)?.takeIf { it.isJsonObject }?.asJsonObject

private fun JsonObject.arrOrNull(key: String): com.google.gson.JsonArray? =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray

private fun JsonObject.strOrEmpty(key: String): String =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    private fun parseDynamicItems(items: com.google.gson.JsonArray): List<DynamicItem> {
        return items.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val id = item.strOrEmpty("id_str")
            if (id.isBlank()) return@mapNotNull null
            val modules = item.objOrNull("modules") ?: return@mapNotNull null
            val author = modules.objOrNull("module_author")
            val dynamic = modules.objOrNull("module_dynamic")
            val stat = modules.objOrNull("module_stat")

            val major = dynamic?.objOrNull("major")
            val majorType = major?.strOrEmpty("type").orEmpty()
            val archive = major?.objOrNull("archive")
            val opus = major?.objOrNull("opus")
            val draw = major?.objOrNull("draw")

            val text = dynamic?.objOrNull("desc")?.strOrEmpty("text")
                ?: opus?.strOrEmpty("summary")
                ?: opus?.objOrNull("title")?.strOrEmpty("text")
                ?: ""

            val imageUrls = when (majorType) {
                "MAJOR_TYPE_DRAW" -> draw?.arrOrNull("items")?.mapNotNull {
                    if (it.isJsonObject) httpsify(it.asJsonObject.strOrEmpty("src")).takeIf { u -> u.isNotBlank() } else null
                }.orEmpty()

                "MAJOR_TYPE_OPUS" -> opus?.arrOrNull("pics")?.mapNotNull {
                    if (it.isJsonObject) httpsify(it.asJsonObject.strOrEmpty("url")).takeIf { u -> u.isNotBlank() } else null
                }.orEmpty()

                else -> emptyList()
            }

            val orig = item.objOrNull("orig")
            val origModules = orig?.objOrNull("modules")
            val origAuthor = origModules?.objOrNull("module_author")?.strOrEmpty("name").orEmpty()
            val origDynamic = origModules?.objOrNull("module_dynamic")
            val origText = origDynamic?.objOrNull("desc")?.strOrEmpty("text").orEmpty()
            val origMajor = origDynamic?.objOrNull("major")
            val origImageUrls = when (origMajor?.strOrEmpty("type")) {
                "MAJOR_TYPE_DRAW" -> origMajor.objOrNull("draw")?.arrOrNull("items")?.mapNotNull {
                    if (it.isJsonObject) httpsify(it.asJsonObject.strOrEmpty("src")).takeIf { u -> u.isNotBlank() } else null
                }.orEmpty()

                "MAJOR_TYPE_OPUS" -> origMajor.objOrNull("opus")?.arrOrNull("pics")?.mapNotNull {
                    if (it.isJsonObject) httpsify(it.asJsonObject.strOrEmpty("url")).takeIf { u -> u.isNotBlank() } else null
                }.orEmpty()

                else -> emptyList()
            }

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

            DynamicItem(
                id = id,
                type = item.strOrEmpty("type"),
                authorName = author?.strOrEmpty("name").orEmpty(),
                authorFace = httpsify(author?.strOrEmpty("face").orEmpty()),
                pubTime = author?.strOrEmpty("pub_time").orEmpty(),
                text = text,
                videoBvid = archive?.strOrEmpty("bvid").orEmpty(),
                videoTitle = archive?.strOrEmpty("title").orEmpty(),
                videoCover = httpsify(archive?.strOrEmpty("cover").orEmpty()),
                imageCover = imageUrls.firstOrNull().orEmpty(),
                imageUrls = imageUrls,
                origAuthorName = origAuthor,
                origText = origText,
                origImageUrls = origImageUrls,
                commentCount = statCount("comment"),
                likeCount = statCount("like"),
                liked = statStatus("like"),
                forwardCount = statCount("forward"),
                commentType = commentType,
                commentId = commentId,
            )
        }
    }

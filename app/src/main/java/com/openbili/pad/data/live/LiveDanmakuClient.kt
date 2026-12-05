package com.openbili.pad.data.live

import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import com.openbili.pad.data.network.BiliClient
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

/** 弹幕连接状态：连接中 / 已连接（认证通过）/ 失败 */
enum class LiveDanmakuStatus { IDLE, CONNECTING, CONNECTED, FAILED }

/** 直播消息类型 */
enum class LiveMessageKind { CHAT, GIFT, SUPER_CHAT }

/** 一条直播弹幕 / 礼物 / SC */
data class LiveDanmaku(
    val id: Long,
    val user: String,
    val text: String,
    val isGift: Boolean = false,
    /** 消息类型：聊天弹幕 / 礼物 / 醒目留言 */
    val kind: LiveMessageKind = LiveMessageKind.CHAT,
    /** 礼物名（kind=GIFT） */
    val giftName: String = "",
    /** 礼物数量（kind=GIFT） */
    val giftCount: Int = 0,
    /** SC 金额（kind=SUPER_CHAT） */
    val price: Int = 0,
    /** 到达时间，用于屏幕上滚动弹幕的动画 */
    val at: Long = System.currentTimeMillis(),
    /** 粉丝牌名称（空 = 无粉丝牌） */
    val medalName: String = "",
    /** 粉丝牌等级 */
    val medalLevel: Int = 0,
    /** 粉丝牌渐变起止色（ARGB int，0 = 无） */
    val medalColorStart: Int = 0,
    val medalColorEnd: Int = 0,
    /** 粉丝牌边框色 */
    val medalColorBorder: Int = 0,
    /** 粉丝牌图标 id（0 = 无） */
    val medalIconId: Long = 0,
    /** 大航海等级（0 无 / 1 总督 / 2 提督 / 3 舰长） */
    val guardLevel: Int = 0,
    /** 礼物 id（用于按官方礼物表反查名称） */
    val giftId: Int = 0,
    /** 本条弹幕携带的表情 token -> 图片 URL（直播间表情，来自 info[0].extra.emots） */
    val emotes: Map<String, String> = emptyMap(),
)

/**
 * B 站直播弹幕 WebSocket：
 * 1. 用 getDanmuInfo 拿 token 与弹幕服务器地址
 * 2. 连上后发认证包（op=7）
 * 3. 之后收 op=5 的消息包，protover=2 的包体是 zlib 压缩，需要二次解包
 */
class LiveDanmakuClient(private val client: BiliClient) {

    /** 连接状态（UI 用它显示「连接中 / 已连接 / 未连接」） */
    val status = kotlinx.coroutines.flow.MutableStateFlow(LiveDanmakuStatus.IDLE)

    fun connect(
        roomId: Long,
        token: String,
        host: String,
        onOpen: () -> Unit = {},
    ): Flow<LiveDanmaku> = callbackFlow {
        val scope = this
        status.value = LiveDanmakuStatus.CONNECTING
        val url = when {
            host.startsWith("ws://") || host.startsWith("wss://") -> host
            else -> "wss://$host/sub"
        }
        // 带 Cookie 的客户端 + 显式 Origin，尽量贴近浏览器/官方客户端的握手
        val request = Request.Builder()
            .url(url)
            .header("Origin", "https://live.bilibili.com")
            .header("User-Agent", BiliClient.UA)
            .build()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.i("LiveDanmaku", "ws opened: ${response.code} room=$roomId")
                val pkt = authPacket(roomId, token)
                val head = pkt.toByteArray().take(16).joinToString(" ") { "%02x".format(it) }
                Log.i("LiveDanmaku", "pkt size=${pkt.size} head=$head")
                // 稍微延迟，避免服务端会话尚未就绪就收到认证帧
                scope.launch {
                    delay(150)
                    val ok = webSocket.send(pkt)
                    Log.i("LiveDanmaku", "auth sent binary=$ok tokenLen=${token.length} room=$roomId")
                }
                onOpen()
            }

            override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
                try {
                    val list = parsePackets(bytes.toByteArray())
                    Log.i("LiveDanmaku", "recv ${bytes.size}B parsed=${list.size}")
                    list.forEach { trySend(it) }
                } catch (t: Throwable) {
                    Log.i("LiveDanmaku", "parse error ${t.javaClass.simpleName}: ${t.message}")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.i("LiveDanmaku", "ws failure ${t.javaClass.name}: ${t.message} code=${response?.code}")
                status.value = LiveDanmakuStatus.FAILED
                close(t)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (status.value != LiveDanmakuStatus.FAILED) {
                    status.value = LiveDanmakuStatus.IDLE
                }
                close()
            }
        }

        val socket = client.okHttp.newWebSocket(request, listener)

        // 心跳：每 30 秒发一次 op=2，否则服务端会主动断开
        val heartbeat = launch {
            while (true) {
                delay(30_000)
                socket.send(packet("[object Object]".toByteArray(Charsets.UTF_8), op = 2))
            }
        }

        awaitClose {
            heartbeat.cancel()
            // 用 cancel() 硬关闭：close(1000) 在弱网/半开连接下可能迟迟不回收，
            // 会留下「旧房间 socket 还在收消息」的幽灵连接
            socket.cancel()
            status.value = LiveDanmakuStatus.IDLE
        }
    }

    /** 诊断用：向公共 echo 服务发一帧，判断当前进程/网络是否允许 WebSocket 二进制帧 */
    fun probeEcho() {
        val request = Request.Builder().url("wss://ws.postman-echo.com/raw").build()
        client.wsClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.i("LiveDanmaku", "echo open ${response.code}")
                // 先发文本帧
                webSocket.send("hello-text")
                // 1 秒后再发二进制帧，对比两者是否都能回显
                Thread {
                    Thread.sleep(1000)
                    val ok = webSocket.send("hello-binary".toByteArray().toByteString())
                    Log.i("LiveDanmaku", "echo binary sent=$ok")
                }.start()
            }

            override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
                Log.i("LiveDanmaku", "echo recv binary=${bytes.utf8()}")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                Log.i("LiveDanmaku", "echo recv text=$text")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.i("LiveDanmaku", "echo failure ${t.javaClass.simpleName}: ${t.message}")
            }
        })
    }

    // ------------------------------------------------------------ 协议

    private fun authPacket(roomId: Long, token: String): okio.ByteString {
        // 关键：带登录 uid（和 Cookie 匹配），匿名 uid=0 时服务端不下发聊天弹幕
        val uid = client.uid()
        val body = "{\"uid\":$uid,\"roomid\":$roomId,\"protover\":2,\"platform\":\"web\",\"type\":2,\"key\":\"$token\"}"
        Log.i("LiveDanmaku", "auth uid=$uid bodyLen=${body.length}")
        return packet(body.toByteArray(Charsets.UTF_8), op = 7)
    }

    private fun packet(body: ByteArray, op: Int): okio.ByteString {
        val header = ByteArray(16)
        writeInt(header, 0, body.size + 16)
        writeShort(header, 4, 16)
        writeShort(header, 6, 1)
        writeInt(header, 8, op)
        writeInt(header, 12, 1)
        return (header + body).toByteString()
    }

    private fun parsePackets(data: ByteArray): List<LiveDanmaku> {
        val out = ArrayList<LiveDanmaku>()
        var offset = 0
        while (offset + 16 <= data.size) {
            val packetLen = readInt(data, offset)
            if (packetLen < 16 || offset + packetLen > data.size) break
            val headerLen = readShort(data, offset + 4)
            val protoVer = readShort(data, offset + 6)
            val op = readInt(data, offset + 8)
            val body = data.copyOfRange(offset + headerLen, offset + packetLen)
            offset += packetLen


            if (op == 5) {
                val payload = if (protoVer == 2) inflateOrNull(body) ?: body else body
                if (protoVer == 2) {
                    // 解压后是若干个完整小包
                    out += parsePackets(payload)
                } else {
                    parseJsonMessage(payload)?.let { out += it }
                }
            } else if (op == 8) {
                val reply = String(body, Charsets.UTF_8)
                Log.i("LiveDanmaku", "auth reply: $reply")
                if (reply.contains("\"code\":0")) {
                    status.value = LiveDanmakuStatus.CONNECTED
                }
            }
        }
        return out
    }

    private fun parseJsonMessage(bytes: ByteArray): LiveDanmaku? {
        val text = String(bytes, Charsets.UTF_8)
        return when {
            text.contains("DANMU_MSG") -> runCatching {
                val json = JsonParser.parseString(text).asJsonObject
                val info = json.getAsJsonArray("info") ?: return null
                parseDanmuMessage(info)
            }.getOrNull()

            text.contains("SEND_GIFT") -> runCatching {
                val json = JsonParser.parseString(text).asJsonObject
                val data = json.getAsJsonObject("data") ?: return null
                // SEND_GIFT_V2 的 data 只有 base64 `pb`（protobuf），没有可读字段；
                // 这类帧直接跳过，礼物名/数量由随后的 COMBO_SEND（明文）补上
                if (!data.has("uname") && !data.has("giftName") && !data.has("gift_name")) {
                    return@runCatching null
                }
                LiveDanmaku(
                    id = System.nanoTime(),
                    user = data.str("uname").ifBlank {
                        data.getAsJsonObject("user_info")?.str("uname").orEmpty()
                    },
                    text = "",
                    isGift = true,
                    kind = LiveMessageKind.GIFT,
                    giftName = data.str("giftName").ifBlank { data.str("gift_name") },
                    giftCount = data.int("num").coerceAtLeast(1),
                    giftId = data.int("giftId").let { if (it != 0) it else data.int("gift_id") },
                )
            }.getOrNull()

            // 连击合并消息：礼物名/数量在 COMBO_SEND 里
            text.contains("COMBO_SEND") -> runCatching {
                val json = JsonParser.parseString(text).asJsonObject
                val data = json.getAsJsonObject("data") ?: return null
                LiveDanmaku(
                    id = System.nanoTime(),
                    user = data.str("uname").ifBlank {
                        data.getAsJsonObject("user_info")?.str("uname").orEmpty()
                    },
                    text = "",
                    isGift = true,
                    kind = LiveMessageKind.GIFT,
                    giftName = data.str("gift_name").ifBlank { data.str("giftName") },
                    giftCount = data.int("combo_num").let { if (it > 0) it else data.int("gift_num") }
                        .coerceAtLeast(1),
                    giftId = data.int("gift_id").let { if (it != 0) it else data.int("giftId") },
                )
            }.getOrNull()

            text.contains("SUPER_CHAT_MESSAGE") -> runCatching {
                Log.i("LiveDanmaku", "super chat frame")
                val data = JsonParser.parseString(text).asJsonObject
                    .getAsJsonObject("data") ?: return null
                LiveDanmaku(
                    id = System.nanoTime(),
                    user = data.str("uname"),
                    text = data.str("message"),
                    kind = LiveMessageKind.SUPER_CHAT,
                    price = data.get("price")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0,
                )
            }.getOrNull()

            else -> null
        }
    }

    private fun com.google.gson.JsonObject.str(key: String): String =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    private fun com.google.gson.JsonObject.int(key: String): Int =
        get(key)?.takeIf { it.isJsonPrimitive }?.asInt ?: 0

    private fun inflateOrNull(data: ByteArray): ByteArray? = runCatching {
        val inflater = Inflater()
        inflater.setInput(data)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (!inflater.finished()) {
            val read = inflater.inflate(buffer)
            if (read == 0) {
                if (inflater.needsInput()) break
            } else {
                out.write(buffer, 0, read)
            }
        }
        inflater.end()
        out.toByteArray()
    }.getOrNull()

    private fun readInt(data: ByteArray, at: Int): Int =
        ((data[at].toInt() and 0xFF) shl 24) or
            ((data[at + 1].toInt() and 0xFF) shl 16) or
            ((data[at + 2].toInt() and 0xFF) shl 8) or
            (data[at + 3].toInt() and 0xFF)

    private fun readShort(data: ByteArray, at: Int): Int =
        ((data[at].toInt() and 0xFF) shl 8) or (data[at + 1].toInt() and 0xFF)

    private fun writeInt(data: ByteArray, at: Int, value: Int) {
        data[at] = (value ushr 24 and 0xFF).toByte()
        data[at + 1] = (value ushr 16 and 0xFF).toByte()
        data[at + 2] = (value ushr 8 and 0xFF).toByte()
        data[at + 3] = (value and 0xFF).toByte()
    }

    private fun writeShort(data: ByteArray, at: Int, value: Int) {
        data[at] = (value ushr 8 and 0xFF).toByte()
        data[at + 1] = (value and 0xFF).toByte()
    }
}

/**
 * 解析 DANMU_MSG 的 info 数组。
 *
 * 抽成顶层函数便于 JVM 单测覆盖「没有粉丝牌 / 粉丝牌为空 / 粉丝牌过短」的弹幕，
 * 行为与原来内联解析完全一致。
 */
internal fun parseDanmuMessage(info: JsonArray): LiveDanmaku? {
    val content = info[1].asString

    val userArray = info[2].asJsonArray
    val user = userArray[1].asString
    // info[3] = 粉丝牌数组（官方字段顺序：0 等级 / 1 名称 / 7 边框色 / 8 渐变起 / 9 渐变止 / 10 大航海）
    val medal = if (info.size() > 3 && info.get(3).isJsonArray) info.get(3).asJsonArray else null
    // info[3] 可能是空数组/短数组：先判长度，避免越界导致整条弹幕被丢弃
    fun medAt(index: Int) = medal?.takeIf { it.size() > index }?.get(index)
    fun medStr(index: Int): String =
        medAt(index)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    fun medInt(index: Int): Int =
        medAt(index)?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
    // 直播间表情：info[0] 里带 extra 的对象，extra 是转义 JSON，含 emots{token:url}
    val emotes = runCatching {
        val meta = info[0].asJsonArray
        val extra = meta.firstOrNull {
            it.isJsonObject && it.asJsonObject.has("extra")
        }?.asJsonObject?.get("extra")?.asString
        if (extra.isNullOrBlank()) return@runCatching emptyMap<String, String>()
        val emots = JsonParser.parseString(extra).asJsonObject
            .getAsJsonObject("emots") ?: return@runCatching emptyMap<String, String>()
        emots.entrySet().mapNotNull { (token, value) ->
            val url = value.asJsonObject.get("url")?.asString
            if (token.isNotBlank() && !url.isNullOrBlank()) token to url else null
        }.toMap()
    }.getOrDefault(emptyMap())
    return LiveDanmaku(
        id = System.nanoTime(),
        user = user,
        text = content,
        medalName = medStr(1),
        medalLevel = medInt(0),
        medalColorStart = medInt(8),
        medalColorEnd = medInt(9),
        medalColorBorder = medInt(7),
        medalIconId = medInt(6).toLong(),
        guardLevel = medInt(10),
        emotes = emotes,
    )
}

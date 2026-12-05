package com.openbili.pad.data.live

import android.util.Log
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.zip.Inflater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext

/**
 * 直播弹幕的原始 TCP 客户端（broadcastlv.chat.bilibili.com:2243）。
 *
 * 走 TCP 而不是 WebSocket，是因为这台设备上 WebSocket 的**二进制帧**会被链路丢弃：
 * 同一条连接里文本帧能回显、二进制帧一发就断。B 站认证包是二进制，所以只有绕开 WS 才能收弹幕。
 * 报文格式与 WS 版完全一致：16 字节头 + JSON 体。
 */
class LiveDanmakuTcpClient {

    fun connect(roomId: Long, token: String, host: String, uid: Long = 0L): Flow<LiveDanmaku> = flow {
        val socket = Socket()
        socket.tcpNoDelay = true
        // 诊断开关：走 adb reverse 隧道（127.0.0.1:8899 由 PC 转发到 B 站 2243），
        // 用于验证平板网络层是否拦截。正式发布时应关闭。
        val targetHost = if (USE_TUNNEL) "127.0.0.1" else host
        val targetPort = if (USE_TUNNEL) TUNNEL_PORT else PORT
        socket.connect(InetSocketAddress(targetHost, targetPort), 8000)

        val stream = if (USE_TLS) {
            val factory = javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory
            val tls = factory.createSocket(socket, host, targetPort, true) as javax.net.ssl.SSLSocket
            tls.startHandshake()
            Log.i("LiveDanmaku", "tls handshake ok")
            tls
        } else {
            socket
        }
        Log.i("LiveDanmaku", "tcp connected $targetHost:$targetPort tls=$USE_TLS")

        val input = stream.getInputStream()
        val output = stream.getOutputStream()

        val auth = "{\"uid\":$uid,\"roomid\":$roomId,\"protover\":2,\"platform\":\"web\",\"type\":2,\"key\":\"$token\"}"
        output.write(packet(auth.toByteArray(Charsets.UTF_8), op = 7))
        output.flush()
        Log.i("LiveDanmaku", "tcp auth sent uid=$uid len=${auth.length}")

        coroutineScope {
            // 心跳：每 30 秒一次 op=2
            launch {
                while (isActive) {
                    delay(30_000)
                    runCatching {
                        output.write(packet("[object Object]".toByteArray(), op = 2))
                        output.flush()
                    }.onFailure { return@launch }
                }
            }

            while (currentCoroutineContext().isActive) {
                val header = input.readExactly(16) ?: break
                val length = readInt(header, 0)
                val headerLen = readShort(header, 4)
                val version = readShort(header, 6)
                val op = readInt(header, 8)
                if (length < headerLen) break

                val body = input.readExactly(length - headerLen) ?: break
                when (op) {
                    5 -> {
                        val payload = if (version == 2) inflateOrNull(body) ?: body else body
                        if (version == 2) {
                            parsePackets(payload).forEach { emit(it) }
                        } else {
                            parseMessage(payload)?.let { emit(it) }
                        }
                    }

                    8 -> Log.i("LiveDanmaku", "tcp auth reply ${String(body, Charsets.UTF_8)}")
                    else -> Unit
                }
            }
        }

        runCatching { socket.close() }
    }.flowOn(Dispatchers.IO)

    // ---------------------------------------------------------------- 协议

    private fun packet(body: ByteArray, op: Int): ByteArray {
        val header = ByteArray(16)
        writeInt(header, 0, body.size + 16)
        writeShort(header, 4, 16)
        writeShort(header, 6, 1)
        writeInt(header, 8, op)
        writeInt(header, 12, 1)
        return header + body
    }

    private fun parsePackets(data: ByteArray): List<LiveDanmaku> {
        val out = mutableListOf<LiveDanmaku>()
        var offset = 0
        while (offset + 16 <= data.size) {
            val length = readInt(data, offset)
            val headerLen = readShort(data, offset + 4)
            val version = readShort(data, offset + 6)
            val op = readInt(data, offset + 8)
            if (length <= 0 || offset + length > data.size) break
            val body = data.copyOfRange(offset + headerLen, offset + length)

            if (op == 5) {
                val payload = if (version == 2) inflateOrNull(body) ?: body else body
                if (version == 2) {
                    out += parsePackets(payload)
                } else {
                    parseMessage(payload)?.let { out += it }
                }
            }
            offset += length
        }
        return out
    }

    private fun parseMessage(payload: ByteArray): LiveDanmaku? {
        val text = runCatching { String(payload, Charsets.UTF_8) }.getOrNull() ?: return null
        val obj = runCatching {
            com.google.gson.JsonParser.parseString(text).asJsonObject
        }.getOrNull() ?: return null
        val cmd = runCatching { obj.get("cmd").asString }.getOrNull().orEmpty()
        if (!cmd.startsWith("DANMU_MSG")) return null

        val info = runCatching { obj.getAsJsonArray("info") }.getOrNull() ?: return null
        val content = runCatching { info[1].asString }.getOrNull() ?: return null
        val user = runCatching { info[2].asJsonArray[1].asString }.getOrNull().orEmpty()
        return LiveDanmaku(
            id = System.nanoTime(),
            user = user.ifBlank { "匿名" },
            text = content,
        )
    }

    private fun inflateOrNull(data: ByteArray): ByteArray? = runCatching {
        val inflater = Inflater()
        inflater.setInput(data)
        val buffer = ByteArray(8192)
        val out = java.io.ByteArrayOutputStream()
        while (!inflater.finished()) {
            val count = inflater.inflate(buffer)
            if (count == 0) {
                if (inflater.needsInput() || inflater.needsDictionary()) break
            } else {
                out.write(buffer, 0, count)
            }
        }
        inflater.end()
        out.toByteArray()
    }.getOrNull()

    private fun InputStream.readExactly(count: Int): ByteArray? {
        if (count < 0) return null
        val buffer = ByteArray(count)
        var read = 0
        while (read < count) {
            val n = read(buffer, read, count - read)
            if (n < 0) return if (read == 0) null else buffer.copyOf(read)
            read += n
        }
        return buffer
    }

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

    companion object {
        // 官方 App 实际连接的是弹幕服务器的 7824 端口（从 /proc/net/tcp 观察到），
        // 该端口在这台设备上是被放行的
        private const val PORT = 7824
        private const val TUNNEL_PORT = 8899
        private const val USE_TUNNEL = false
        private const val USE_TLS = false    }
}

package com.openbili.pad.data.network

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream

/**
 * 极简 B 站 gRPC 客户端（moss 协议 = gRPC over HTTP/2 + 两个二进制元数据头）。
 *
 * 只用 OkHttp，不引 grpc-java：
 * - 请求体 = 1 字节压缩标记(0) + 4 字节大端长度 + protobuf 消息
 * - 响应同样按 5 字节帧解析
 * - `x-bili-metadata-bin` / `x-bili-device-bin` 是 protobuf 的 base64
 *
 * 注意：OkHttp 读不到 HTTP/2 trailer，所以域错误码（`bili-status-code`）拿不到；
 * 这里以「HTTP 200 且拿到响应帧」视为成功，空响应视为失败。
 *
 * access_key 由 [accessKeyProvider] 提供；新增 access_key 用途时同步更新 [AppAuthScope]。
 */
class BiliGrpc(private val client: OkHttpClient, private val accessKeyProvider: () -> String) {

    private val mediaType = "application/grpc".toMediaType()

    suspend fun unary(path: String, request: ByteArray): ByteArray? = withContext(Dispatchers.IO) {
        val accessKey = accessKeyProvider()
        val frame = frame(request)
        val builder = Request.Builder()
            .url("https://grpc.biliapi.net/$path")
            .header("content-type", "application/grpc")
            .header("te", "trailers")
            .header("grpc-encoding", "identity")
            .header("user-agent", "grpc-java-okhttp/1.0")
            .header("x-bili-metadata-bin", base64(metadata(accessKey)))
            .header("x-bili-device-bin", base64(device()))
            .header("x-bili-aurora-zone", "sh001")
        if (accessKey.isNotBlank()) {
            builder.header("x-bili-accesskey", accessKey)
        }
        val request2 = builder.post(frame.toRequestBody(mediaType)).build()
        client.newCall(request2).execute().use { response ->
            if (!response.isSuccessful) return@withContext null
            val body = response.body?.bytes() ?: return@withContext null
            decodeFrame(body)
        }
    }

    private fun metadata(accessKey: String): ByteArray {
        val out = ByteArrayOutputStream()
        if (accessKey.isNotBlank()) writeString(out, 1, accessKey)
        writeString(out, 2, "android")
        writeString(out, 3, "phone")
        writeVarint(out, 4, 7800300L)
        writeString(out, 5, "bili")
        writeString(out, 6, "")
        writeString(out, 7, "android")
        return out.toByteArray()
    }

    private fun device(): ByteArray {
        val out = ByteArrayOutputStream()
        writeVarint(out, 1, 1L)
        writeVarint(out, 2, 7800300L)
        writeString(out, 4, "android")
        writeString(out, 5, "android")
        writeString(out, 6, "vivo")
        writeString(out, 7, "iPA2451")
        writeString(out, 8, "14")
        return out.toByteArray()
    }

    private fun frame(message: ByteArray): ByteArray {
        val out = ByteArray(5 + message.size)
        out[0] = 0
        out[1] = ((message.size shr 24) and 0xFF).toByte()
        out[2] = ((message.size shr 16) and 0xFF).toByte()
        out[3] = ((message.size shr 8) and 0xFF).toByte()
        out[4] = (message.size and 0xFF).toByte()
        message.copyInto(out, 5)
        return out
    }

    private fun decodeFrame(body: ByteArray): ByteArray? {
        if (body.size < 5) return null
        val length = ((body[1].toInt() and 0xFF) shl 24) or
            ((body[2].toInt() and 0xFF) shl 16) or
            ((body[3].toInt() and 0xFF) shl 8) or
            (body[4].toInt() and 0xFF)
        if (length <= 0 || 5 + length > body.size) return null
        return body.copyOfRange(5, 5 + length)
    }

    private fun base64(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun writeString(out: ByteArrayOutputStream, field: Int, value: String) {
        if (value.isEmpty()) return
        val bytes = value.toByteArray()
        writeTag(out, field, 2)
        writeRawVarint(out, bytes.size.toLong())
        out.write(bytes)
    }

    private fun writeVarint(out: ByteArrayOutputStream, field: Int, value: Long) {
        if (value == 0L) return
        writeTag(out, field, 0)
        writeRawVarint(out, value)
    }

    private fun writeTag(out: ByteArrayOutputStream, field: Int, wire: Int) {
        writeRawVarint(out, ((field shl 3) or wire).toLong())
    }

    private fun writeRawVarint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) {
                out.write(v.toInt())
                return
            }
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
    }
}

package com.openbili.pad.ui.player

import android.media.MediaDataSource
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 用 OkHttp 按 Range 读取视频字节，并在内存里缓存最近读过的块。
 *
 * 目的：给 MediaMetadataRetriever 取预览帧时复用已有连接与已下载的块，
 * 避免每次拖动都重新握手 + 重下头部。
 */
class OkHttpMediaDataSource(
    private val url: String,
    private val client: OkHttpClient,
    private val blockSize: Int = 256 * 1024,
    private val maxBlocks: Int = 48,
) : MediaDataSource() {

    private val blocks = object : LinkedHashMap<Long, ByteArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>): Boolean =
            size > maxBlocks
    }

    @Volatile
    private var totalSize = -1L

    override fun getSize(): Long {
        val cached = totalSize
        if (cached >= 0) return cached
        val request = Request.Builder().url(url).head().build()
        val size = runCatching {
            client.newCall(request).execute().use { response ->
                response.header("Content-Length")?.toLongOrNull() ?: -1L
            }
        }.getOrDefault(-1L)
        if (size >= 0) totalSize = size
        return size
    }

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (size <= 0) return 0
        val total = getSize()
        if (total in 0..position) return -1

        val blockIndex = position / blockSize
        val blockOffset = (position % blockSize).toInt()
        val block = blockAt(blockIndex) ?: return -1
        if (blockOffset >= block.size) return -1

        val length = minOf(size, block.size - blockOffset)
        System.arraycopy(block, blockOffset, buffer, offset, length)
        return length
    }

    private fun blockAt(index: Long): ByteArray? {
        synchronized(blocks) {
            blocks[index]?.let { return it }
        }
        val start = index * blockSize
        val end = start + blockSize - 1
        val request = Request.Builder()
            .url(url)
            .header("Range", "bytes=$start-$end")
            .build()
        val bytes = runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else response.body?.bytes()
            }
        }.getOrNull()
        if (bytes == null || bytes.isEmpty()) return null
        synchronized(blocks) { blocks[index] = bytes }
        return bytes
    }

    override fun close() {
        synchronized(blocks) { blocks.clear() }
    }
}

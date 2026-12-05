package com.openbili.pad.ui.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.google.gson.JsonParser
import com.openbili.pad.data.network.BiliClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.Closeable

/**
 * 原生同款进度条预览：用 `x/player/videoshot` 返回的雪碧图切片。
 *
 * 原生 `ThumbnailLoader2` / `KVideoShot` 就是这么做的：图片按
 * `img_x_len × img_y_len` 网格排列，配合 `index`（秒 → 帧序号）本地裁切目标帧，
 * 拖动时是纯内存操作，所以能秒出。
 *
 * 加载/下载放在**内部独立作用域**，不会被外层频繁取消的拖动协程打断；
 * 未就绪时 [frame] 直接返回 null，由调用方显示占位。
 */
class VideoShotPreviewer(
    private val aid: Long,
    private val cid: Long,
    private val client: BiliClient,
) : Closeable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loadJob: Job? = null

    @Volatile
    private var loadedOk = false

    /** 最近一次失败原因，便于排查 */
    @Volatile
    var lastError: String? = null
        private set

    private var gridX = 0
    private var gridY = 0
    private var cellWidth = 0
    private var cellHeight = 0
    private var perSprite = 0
    private var sprites: List<String> = emptyList()
    private var timestamps: IntArray = IntArray(0)

    private val bitmaps = object : LruCache<Int, Bitmap>(8) {
        override fun sizeOf(key: Int, value: Bitmap): Int = 1
    }
    private val inflight = HashSet<Int>()

    /** 提前拉元信息（不阻塞、不会被取消） */
    fun warmUp() {
        if (loadedOk || loadJob?.isActive == true) return
        loadJob = scope.launch { loadMetadata() }
    }

    suspend fun frame(positionMs: Long): Bitmap? {
        if (!loadedOk) {
            warmUp()
            return null
        }
        val second = (positionMs / 1000L).toInt().coerceAtLeast(0)
        val frameIndex = frameIndexOf(second)
        val spriteIndex = frameIndex / perSprite
        val cell = frameIndex % perSprite
        val row = cell / gridX
        val col = cell % gridX
        val sprite = spriteBitmap(spriteIndex) ?: return null
        val left = col * cellWidth
        val top = row * cellHeight
        if (left + cellWidth > sprite.width || top + cellHeight > sprite.height) return null
        return withContext(Dispatchers.Default) {
            runCatching { Bitmap.createBitmap(sprite, left, top, cellWidth, cellHeight) }
                .getOrNull()
        }
    }

    private suspend fun loadMetadata() {
        if (aid <= 0L || cid <= 0L) {
            lastError = "no aid/cid"
            return
        }
        val url = "https://api.bilibili.com/x/player/videoshot?aid=$aid&cid=$cid&index=1"
        val raw = runCatching { client.get(url) }
            .onFailure { lastError = "net: ${it.message}" }
            .getOrNull() ?: return
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }
            .onFailure { lastError = "json: ${it.message}" }
            .getOrNull() ?: return
        if (root.get("code")?.asInt != 0) {
            lastError = "code=${root.get("code")}"
            return
        }
        val data = runCatching { root.getAsJsonObject("data") }.getOrNull() ?: run {
            lastError = "no data"
            return
        }
        gridX = data.get("img_x_len")?.asInt ?: 0
        gridY = data.get("img_y_len")?.asInt ?: 0
        cellWidth = data.get("img_x_size")?.asInt ?: 0
        cellHeight = data.get("img_y_size")?.asInt ?: 0
        perSprite = gridX * gridY
        sprites = runCatching {
            data.getAsJsonArray("image").map { normalize(it.asString) }
        }.getOrDefault(emptyList())
        timestamps = runCatching {
            data.getAsJsonArray("index").map { it.asInt }.toIntArray()
        }.getOrDefault(IntArray(0))
        loadedOk = sprites.isNotEmpty() && gridX > 0 && gridY > 0 &&
            cellWidth > 0 && cellHeight > 0 && perSprite > 0
        if (!loadedOk) lastError = "bad meta"
    }

    /** `index` 是每帧对应的时间点（秒），二分找最后一个 <= 当前秒的帧 */
    private fun frameIndexOf(second: Int): Int {
        if (timestamps.isEmpty()) return second
        var low = 0
        var high = timestamps.lastIndex
        var answer = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (timestamps[mid] <= second) {
                answer = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return answer
    }

    private fun spriteBitmap(index: Int): Bitmap? {
        bitmaps.get(index)?.let { return it }
        synchronized(inflight) {
            if (!inflight.add(index)) return null
        }
        val url = sprites.getOrNull(index) ?: return null
        scope.launch {
            try {
                val bytes = runCatching {
                    client.okHttp.newCall(Request.Builder().url(url).build()).execute().use {
                        it.body?.bytes()
                    }
                }.onFailure { lastError = "sprite: ${it.message}" }.getOrNull()
                if (bytes != null) {
                    val bitmap = runCatching {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }.onFailure { lastError = "decode: ${it.message}" }.getOrNull()
                    if (bitmap != null) bitmaps.put(index, bitmap)
                }
            } finally {
                synchronized(inflight) { inflight.remove(index) }
            }
        }
        return null
    }

    private fun normalize(url: String): String =
        if (url.startsWith("//")) "https:$url" else url

    override fun close() {
        runCatching { scope.coroutineContext[Job]?.cancel() }
        bitmaps.evictAll()
    }
}

@Composable
fun rememberVideoShotPreviewer(aid: Long, cid: Long): VideoShotPreviewer? =
    remember(aid, cid) {
        if (aid > 0L && cid > 0L) {
            VideoShotPreviewer(aid, cid, com.openbili.pad.AppContainer.client)
                .also { it.warmUp() }
        } else {
            null
        }
    }

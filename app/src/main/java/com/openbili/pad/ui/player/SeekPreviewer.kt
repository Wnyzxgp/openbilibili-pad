package com.openbili.pad.ui.player

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.openbili.pad.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.Closeable

/**
 * 快进/快退预览：从视频流里取指定时间点的关键帧。
 *
 * 提速手段：
 * 1. 走 [OkHttpMediaDataSource]（复用 OkHttp 连接 + 内存块缓存），不再每次重开 HTTPS
 * 2. 位图按 2 秒分桶存 LruCache，来回拖动命中缓存直接秒出
 * 3. 拖动时对目标附近（±4 秒）做后台预取
 */
class SeekPreviewer(
    private val videoUrl: String,
    http: OkHttpClient,
) : Closeable {

    private val retriever = MediaMetadataRetriever()
    private var prepared = false
    private val dataSource = OkHttpMediaDataSource(videoUrl, http)

    private val bitmapCache = object : LruCache<Int, Bitmap>(16) {
        override fun sizeOf(key: Int, value: Bitmap): Int = 1
    }

    private val inflight = HashSet<Int>()
    /** 同时最多两帧在取，避免和正片抢带宽 */
    private val limiter = kotlinx.coroutines.sync.Semaphore(2)
    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO,
    )

    private val bucketMs = 2000L

    private fun bucket(positionMs: Long): Int = (positionMs / bucketMs).toInt()

    private fun prepare() {
        if (prepared) return
        retriever.setDataSource(dataSource)
        prepared = true
    }

    /** 缓存命中直接返回，避免一帧都不显示 */
    fun cached(positionMs: Long): Bitmap? = bitmapCache.get(bucket(positionMs))

    /** 取最近的一段缓存（拖动时跨度可能落在两个桶之间） */
    fun nearestCached(positionMs: Long, toleranceMs: Long = 3000L): Bitmap? {
        val key = bucket(positionMs)
        var bestKey = 0
        var bestDistance = Long.MAX_VALUE
        synchronized(bitmapCache) {
            // LruCache 不暴露 key 集合，这里按桶号小范围找
            for (offset in -2..2) {
                val candidate = key + offset
                if (bitmapCache.get(candidate) == null) continue
                val distance = kotlin.math.abs(candidate * bucketMs - positionMs)
                if (distance < bestDistance) {
                    bestDistance = distance
                    bestKey = candidate
                }
            }
        }
        if (bestDistance == Long.MAX_VALUE) return null
        return if (bestDistance <= toleranceMs) bitmapCache.get(bestKey) else null
    }

    /**
     * 预热：以当前播放位置为中心，预取 [centerMs - span, centerMs + span] 内的帧。
     * 拖动时大概率命中缓存，避免每次都等网络。
     */
    fun warmUp(centerMs: Long, spanMs: Long = 20_000L, stepMs: Long = 5_000L) {
        var target = centerMs - spanMs
        while (target <= centerMs + spanMs) {
            if (target > 0L) {
                val key = bucket(target)
                val t = target
                if (bitmapCache.get(key) == null) {
                    val accepted = synchronized(inflight) { inflight.size < 8 && inflight.add(key) }
                    if (accepted) {
                        scope.launch(Dispatchers.IO) {
                            limiter.acquire()
                            try {
                                decode(t)
                            } finally {
                                limiter.release()
                                synchronized(inflight) { inflight.remove(key) }
                            }
                        }
                    }
                }
            }
            target += stepMs
        }
    }

    suspend fun frame(positionMs: Long): Bitmap? {
        cached(positionMs)?.let { return it }
        return withContext(Dispatchers.IO) { decode(positionMs) }
    }

    private fun decode(positionMs: Long): Bitmap? {
        val key = bucket(positionMs)
        bitmapCache.get(key)?.let { return it }
        val bitmap = runCatching {
            prepare()
            val us = positionMs * 1000L
            // getScaledFrameAtTime 是 API 27+；API 26 上取原帧再缩放
            if (android.os.Build.VERSION.SDK_INT >= 27) {
                retriever.getScaledFrameAtTime(
                    us,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    320,
                    180,
                )
            } else {
                retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?.let { android.graphics.Bitmap.createScaledBitmap(it, 320, 180, true) }
            }
        }.getOrNull()
        if (bitmap != null) bitmapCache.put(key, bitmap)
        return bitmap
    }

    /** 预取目标位置附近的帧，拖动时命中率更高 */
    fun prefetch(positionMs: Long, scope: CoroutineScope) {
        listOf(0L, 4000L, -4000L, 8000L).forEach { offset ->
            val target = (positionMs + offset).coerceAtLeast(0L)
            val key = bucket(target)
            if (bitmapCache.get(key) != null) return@forEach
            synchronized(inflight) {
                if (!inflight.add(key)) return@forEach
            }
            scope.launch(Dispatchers.IO) {
                decode(target)
                synchronized(inflight) { inflight.remove(key) }
            }
        }
    }

    override fun close() {
        runCatching { scope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
        runCatching { retriever.release() }
        runCatching { dataSource.close() }
    }
}

@Composable
fun rememberSeekPreviewer(videoUrl: String?): SeekPreviewer? =
    remember(videoUrl) {
        videoUrl
            ?.takeIf { it.isNotBlank() }
            ?.let { SeekPreviewer(it, AppContainer.client.okHttp) }
    }

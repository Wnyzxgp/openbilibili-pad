@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.openbili.pad.ui.player

import android.content.Context
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.util.Locale

/**
 * 播放缓存：边播边落盘，LRU 淘汰。
 *
 * 目的：
 * 1. 同一视频看过的片段再拖回时不用重新下载
 * 2. 给「快进预览」提供本地字节（后续可让 SeekPreviewer 优先读缓存）
 *
 * 上限 512MB，超过按最近最少使用淘汰。
 */
object PlayerCache {

    private const val MAX_BYTES = 512L * 1024 * 1024
    private const val DIR_NAME = "video_cache"

    @Volatile
    private var cache: SimpleCache? = null

    @Volatile
    private var database: StandaloneDatabaseProvider? = null

    fun get(context: Context): SimpleCache {
        cache?.let { return it }
        return synchronized(this) {
            cache ?: run {
                val appContext = context.applicationContext
                val dir = File(appContext.cacheDir, DIR_NAME)
                val db = database ?: StandaloneDatabaseProvider(appContext).also { database = it }
                SimpleCache(
                    dir,
                    LeastRecentlyUsedCacheEvictor(MAX_BYTES),
                    db,
                ).also { cache = it }
            }
        }
    }

    /** 当前缓存占用（字节） */
    fun sizeBytes(context: Context): Long = runCatching { get(context).cacheSpace }.getOrDefault(0L)

    /** 清空缓存（播放中的话由调用方决定是否暂停） */
    fun clear(context: Context) {
        runCatching { get(context).keys.toList() }.getOrDefault(emptyList()).forEach { key ->
            runCatching { get(context).removeResource(key) }
        }
    }

    /** 人类可读的大小 */
    fun sizeText(context: Context): String {
        val bytes = sizeBytes(context)
        if (bytes <= 0) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024) String.format(Locale.US, "%.1f GB", mb / 1024) else String.format(Locale.US, "%.0f MB", mb)
    }
}

package com.openbili.pad.data.download

/**
 * 下载进度的「先合并、后落盘」节流器（纯 JVM，可单测）。
 *
 * - 状态更新：首次总量、完成、进度涨 0.5% 或 2MB 才发一次；
 * - 落盘：距上次至少 5 秒，且期间确实有进度变化；
 * - 暂停/失败/完成时由调用方强制 flush，不依赖节流。
 */
internal class DownloadProgressThrottle(
    private val minFraction: Float = 0.005f,
    private val minBytes: Long = 2L * 1024 * 1024,
    private val flushIntervalMs: Long = 5_000L,
) {
    private var lastDone = 0L
    private var lastTotal = 0L
    private var lastFraction = 0f
    private var lastFlushAt = 0L
    private var pending = false

    /** 返回 true 表示这次进度值得推给 UI */
    fun onProgress(done: Long, total: Long): Boolean {
        val safeTotal = total.coerceAtLeast(0L)
        val fraction = if (safeTotal > 0) (done.toFloat() / safeTotal).coerceIn(0f, 1f) else 0f
        val firstTotal = lastTotal == 0L && safeTotal > 0
        val finished = safeTotal > 0 && done >= safeTotal
        val emitted = firstTotal ||
            finished ||
            done - lastDone >= minBytes ||
            fraction - lastFraction >= minFraction
        if (emitted) {
            lastDone = done
            lastTotal = safeTotal
            lastFraction = fraction
            pending = true
        }
        return emitted
    }

    fun shouldFlush(nowMs: Long): Boolean =
        pending && (lastFlushAt == 0L || nowMs - lastFlushAt >= flushIntervalMs)

    fun markFlushed(nowMs: Long) {
        pending = false
        lastFlushAt = nowMs
    }

    /** 强制落盘后调用；暂停/失败/完成也走这里 */
    fun reset(nowMs: Long) {
        pending = false
        lastFlushAt = nowMs
    }
}

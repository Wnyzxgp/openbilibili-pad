package com.openbili.pad.data.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadProgressThrottleTest {

    @Test
    fun firstTotalEmits() {
        val t = DownloadProgressThrottle()
        assertTrue(t.onProgress(0, 1_000_000))
    }

    @Test
    fun smallIncrementSuppressed() {
        val t = DownloadProgressThrottle()
        t.onProgress(0, 1_000_000)
        // 100 字节 ≈ 0.01%，远低于 0.5% 与 2MB
        assertFalse(t.onProgress(100, 1_000_000))
    }

    @Test
    fun byteThresholdEmitsWhenTotalUnknown() {
        val t = DownloadProgressThrottle()
        t.onProgress(0, 0)
        assertFalse(t.onProgress(1L * 1024 * 1024, 0))
        assertTrue(t.onProgress(2L * 1024 * 1024, 0))
    }

    @Test
    fun fractionThresholdEmits() {
        val t = DownloadProgressThrottle()
        t.onProgress(0, 1_000_000)
        assertFalse(t.onProgress(4_000, 1_000_000)) // 0.4%
        assertTrue(t.onProgress(5_000, 1_000_000)) // 0.5%
    }

    @Test
    fun flushWaitsForInterval() {
        val t = DownloadProgressThrottle()
        t.onProgress(0, 1000)
        assertTrue(t.shouldFlush(1_000))
        t.markFlushed(1_000)
        // 新一轮进度：完成后才有 pending，才谈得上落盘间隔
        t.onProgress(1_000, 1_000)
        assertFalse(t.shouldFlush(5_999))
        assertTrue(t.shouldFlush(6_000))
    }

    @Test
    fun resetClearsPending() {
        val t = DownloadProgressThrottle()
        t.onProgress(0, 1000)
        t.reset(10_000)
        assertFalse(t.shouldFlush(20_000))
    }
}

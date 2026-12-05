package com.openbili.pad.data.network

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 读请求令牌桶：容量 [capacity]，每秒补充 [refillPerSec] 个。
 * 时间源可注入，便于单测；不用系统时间，避免改系统时钟影响限速。
 */
internal class TokenBucket(
    private val capacity: Int = 4,
    private val refillPerSec: Double = 6.0,
    private val now: () -> Long = { System.nanoTime() },
) {
    private val mutex = Mutex()
    private var tokens = capacity.toDouble()
    private var last = now()

    suspend fun acquire() {
        while (true) {
            val waitMs = mutex.withLock {
                val t = now()
                tokens = minOf(capacity.toDouble(), tokens + (t - last) / 1e9 * refillPerSec)
                last = t
                if (tokens >= 1) {
                    tokens -= 1
                    0L
                } else {
                    ((1 - tokens) / refillPerSec * 1000).toLong().coerceAtLeast(1L)
                }
            }
            if (waitMs == 0L) return
            delay(waitMs)
        }
    }
}

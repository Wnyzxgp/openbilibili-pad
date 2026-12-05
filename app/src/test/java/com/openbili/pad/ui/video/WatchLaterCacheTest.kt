package com.openbili.pad.ui.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchLaterCacheTest {

    @Test
    fun emptyBeforeFirstLoad() {
        val cache = WatchLaterCache(now = { 0L })
        assertNull(cache.get())
    }

    @Test
    fun emptySetIsCachedToo() {
        val cache = WatchLaterCache(now = { 1_000L })
        cache.put(emptySet())
        assertEquals(emptySet<Long>(), cache.get())
    }

    @Test
    fun expiresAfterTtl() {
        var now = 0L
        val cache = WatchLaterCache(ttlMs = 60_000L, now = { now })
        cache.put(setOf(1L, 2L))
        assertEquals(setOf(1L, 2L), cache.get())

        now = 59_999L
        assertEquals(setOf(1L, 2L), cache.get())

        now = 60_000L
        assertNull(cache.get())
    }

    @Test
    fun addAndRemoveOnlyAfterLoad() {
        val cache = WatchLaterCache(now = { 0L })
        cache.add(7L)
        cache.remove(7L)
        assertNull(cache.get())

        cache.put(setOf(7L))
        cache.add(8L)
        assertEquals(setOf(7L, 8L), cache.get())
        cache.remove(7L)
        assertEquals(setOf(8L), cache.get())
    }

    @Test
    fun invalidateDropsCache() {
        val cache = WatchLaterCache(now = { 0L })
        cache.put(setOf(3L))
        assertEquals(setOf(3L), cache.get())

        cache.invalidate()
        assertNull(cache.get())
    }
}

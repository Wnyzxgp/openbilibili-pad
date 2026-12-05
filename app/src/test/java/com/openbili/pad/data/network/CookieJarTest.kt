package com.openbili.pad.data.network

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CookieJarTest {

    @Test
    fun `header is a stable snapshot and reflects updates`() {
        val jar = CookieJar(mapOf("SESSDATA" to "a", "bili_jct" to "b"))
        assertTrue(jar.header().contains("SESSDATA=a"))
        assertTrue(jar.header().contains("bili_jct=b"))
        assertEquals("a", jar.value("SESSDATA"))
        assertTrue(jar.hasLogin())

        jar.apply(mapOf("SESSDATA" to null, "buvid3" to "c"))
        assertNull(jar.value("SESSDATA"))
        assertFalse(jar.hasLogin())
        assertTrue(jar.header().contains("buvid3=c"))
    }

    @Test
    fun `concurrent writers and readers never throw`() {
        val jar = CookieJar(mapOf("SESSDATA" to "seed"))
        val pool = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        val done = CountDownLatch(8)
        val failure = AtomicReference<Throwable?>()

        repeat(4) { writer ->
            pool.execute {
                try {
                    start.await()
                    repeat(2_000) { i ->
                        jar.apply(mapOf("k$writer-$i" to "v$i"))
                        jar.header()
                        if (i % 50 == 0) jar.clear()
                    }
                } catch (t: Throwable) {
                    failure.compareAndSet(null, t)
                } finally {
                    done.countDown()
                }
            }
        }
        repeat(4) {
            pool.execute {
                try {
                    start.await()
                    repeat(2_000) { jar.header(); jar.snapshot() }
                } catch (t: Throwable) {
                    failure.compareAndSet(null, t)
                } finally {
                    done.countDown()
                }
            }
        }

        start.countDown()
        assertTrue("并发读写超时", done.await(20, TimeUnit.SECONDS))
        pool.shutdownNow()
        assertNull("并发读写抛出异常：" + failure.get(), failure.get())
    }
}

package com.openbili.pad.util

import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestGateTest {

    @Test
    fun `new request invalidates previous token`() {
        val gate = RequestGate()
        val first = gate.next()
        assertTrue(gate.isCurrent(first))
        val second = gate.next()
        assertFalse("旧请求必须失效", gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
        assertEquals(second, gate.currentToken())
    }

    @Test
    fun `invalidate makes every issued token stale`() {
        val gate = RequestGate()
        val token = gate.next()
        gate.invalidate()
        assertFalse(gate.isCurrent(token))
    }

    @Test
    fun `concurrent next produces unique tokens`() {
        val gate = RequestGate()
        val pool = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        val done = CountDownLatch(8)
        val tokens = Collections.synchronizedList(mutableListOf<Int>())

        repeat(8) {
            pool.execute {
                start.await()
                repeat(1_000) { tokens.add(gate.next()) }
                done.countDown()
            }
        }
        start.countDown()
        assertTrue(done.await(20, TimeUnit.SECONDS))
        pool.shutdownNow()

        assertEquals(8_000, tokens.size)
        assertEquals("令牌必须唯一", 8_000, tokens.toSet().size)
        assertTrue(gate.isCurrent(gate.currentToken()))
    }
}

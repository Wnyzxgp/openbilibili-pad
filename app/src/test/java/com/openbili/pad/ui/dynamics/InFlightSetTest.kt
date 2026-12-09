package com.openbili.pad.ui.dynamics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InFlightSetTest {
    @Test
    fun `second acquire is rejected until release`() {
        val s = InFlightSet()
        assertTrue(s.tryAcquire("1"))
        assertFalse(s.tryAcquire("1"))
        assertTrue(s.tryAcquire("2"))
        s.release("1")
        assertTrue(s.tryAcquire("1"))
    }
}

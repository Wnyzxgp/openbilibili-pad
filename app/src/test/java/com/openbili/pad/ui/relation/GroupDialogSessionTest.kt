package com.openbili.pad.ui.relation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupDialogSessionTest {

    @Test
    fun `old response is ignored after reopening dialog`() {
        val session = GroupDialogSession()
        val first = session.open(100L)
        session.close()
        val second = session.open(200L)
        assertFalse(session.isActive(first, 100L))
        assertTrue(session.isActive(second, 200L))
    }

    @Test
    fun `response is ignored after close`() {
        val session = GroupDialogSession()
        val token = session.open(100L)
        session.close()
        assertFalse(session.isActive(token, 100L))
    }

    @Test
    fun `response for another mid is ignored`() {
        val session = GroupDialogSession()
        val token = session.open(100L)
        assertFalse(session.isActive(token, 200L))
        assertTrue(session.isActive(token, 100L))
    }
}

package com.openbili.pad.ui.video

import com.openbili.pad.data.model.Comment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentMergeTest {

    private fun comment(id: Long, time: Long, local: Boolean = false) = Comment(
        id = id,
        user = "u$id",
        avatar = "",
        level = 0,
        text = "t$id",
        like = 0,
        timeSec = time,
        replyCount = 0,
        previews = emptyList(),
        local = local,
    )

    @Test
    fun threadKeepsPendingLocalAtChronologicalPosition() {
        val server = listOf(comment(1, 100), comment(2, 300))
        val local = comment(99, 200, local = true)
        val merged = mergeThreadReplies(server, listOf(comment(2, 300)) + local)
        assertEquals(listOf(1L, 99L, 2L), merged.map { it.id })
    }

    @Test
    fun threadDropsLocalOnceServerEchoesIt() {
        val echoed = comment(99, 200)
        val merged = mergeThreadReplies(listOf(comment(1, 100), echoed), listOf(comment(99, 200, local = true)))
        assertEquals(listOf(1L, 99L), merged.map { it.id })
        assertEquals(false, merged[1].local)
    }

    @Test
    fun rootKeepsPendingLocalFirstAndAvoidsDuplicates() {
        val server = listOf(comment(1, 100), comment(2, 200))
        val local = comment(99, 300, local = true)
        val merged = mergeRootComments(server, server + local)
        assertEquals(listOf(99L, 1L, 2L), merged.map { it.id })
        assertTrue(merged[0].local)
    }

    @Test
    fun sendingRootKeepsExistingServerComments() {
        val sent = comment(99, 300, local = true)
        val merged = insertSentRootComment(sent, listOf(comment(1, 100), comment(2, 200)))
        assertEquals(listOf(99L, 1L, 2L), merged.map { it.id })
    }

    @Test
    fun sendingRootDoesNotDuplicateSameIdAndKeepsOtherLocal() {
        val sent = comment(99, 300, local = true)
        val current = listOf(comment(98, 250, local = true), comment(99, 300), comment(1, 100))
        val merged = insertSentRootComment(sent, current)
        assertEquals(listOf(99L, 98L, 1L), merged.map { it.id })
        assertTrue(merged[0].local)
    }

    @Test
    fun sendingFirstRootOnEmptyList() {
        val sent = comment(99, 300, local = true)
        assertEquals(listOf(99L), insertSentRootComment(sent, emptyList()).map { it.id })
    }
}

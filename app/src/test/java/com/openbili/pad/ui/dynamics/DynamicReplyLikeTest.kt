package com.openbili.pad.ui.dynamics

import com.openbili.pad.data.model.Comment
import org.junit.Assert.assertEquals
import org.junit.Test

class DynamicReplyLikeTest {

    private fun comment(id: Long, like: Long) = Comment(
        id = id,
        user = "u$id",
        avatar = "",
        level = 0,
        text = "t$id",
        like = like,
        timeSec = 0,
        replyCount = 0,
        previews = emptyList(),
    )

    @Test
    fun likeIncrementsOnlyTarget() {
        val list = listOf(comment(1, 5), comment(2, 0))
        val out = applyCommentLike(list, 1, like = true)
        assertEquals(6, out[0].like)
        assertEquals(0, out[1].like)
    }

    @Test
    fun unlikeDecrementsAndClampsAtZero() {
        assertEquals(4, applyCommentLike(listOf(comment(1, 5)), 1, like = false)[0].like)
        assertEquals(0, applyCommentLike(listOf(comment(1, 0)), 1, like = false)[0].like)
    }

    @Test
    fun missingIdIsUnchanged() {
        val out = applyCommentLike(listOf(comment(3, 9)), 99, like = true)
        assertEquals(9, out[0].like)
    }

    @Test
    fun likedIdIsKeptInSharedSetAcrossRecreation() {
        val liked = applyLikedId(emptySet(), 7L, like = true)
        // 模拟楼中楼收起后重新展开：用同一份 ViewModel 状态判断红心
        assertEquals(true, 7L in liked)
        assertEquals(true, 7L in applyLikedId(liked, 8L, like = true))
        assertEquals(false, 8L in applyLikedId(liked, 7L, like = false))
    }

    @Test
    fun likingTwiceDoesNotDuplicateId() {
        val once = applyLikedId(emptySet(), 7L, like = true)
        val twice = applyLikedId(once, 7L, like = true)
        assertEquals(setOf(7L), twice)
    }

    @Test
    fun unlikingMissingIdIsNoOp() {
        assertEquals(setOf(1L), applyLikedId(setOf(1L), 2L, like = false))
    }
}

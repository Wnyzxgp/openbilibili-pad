package com.openbili.pad.ui.dynamics

import org.junit.Assert.assertEquals
import org.junit.Test

class DynamicReplyRootTest {

    @Test
    fun topLevelHasNoRoot() {
        assertEquals(0L, dynamicReplyRoot(targetId = null, explicitRoot = 0L))
    }

    @Test
    fun replyingRootCommentUsesItself() {
        assertEquals(500L, dynamicReplyRoot(targetId = 500L, explicitRoot = 0L))
    }

    @Test
    fun replyingSubReplyUsesRootComment() {
        // 子回复 id=900，主评论 id=500：root 必须传 500，而不是 900
        assertEquals(500L, dynamicReplyRoot(targetId = 900L, explicitRoot = 500L))
    }
}

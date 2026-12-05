package com.openbili.pad.ui.video

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageFailureDecisionTest {

    @Test
    fun `failed old page request keeps stream already committed for same cid`() {
        // P2/80 未返回，用户改 64 成功提交；随后 P2/80 失败，不能回滚到 P1
        assertTrue(
            pageFailureKeepsCommittedStream(
                playFailed = true,
                committedCid = 2L,
                cid = 2L,
            ),
        )
    }

    @Test
    fun `failed page request rolls back when committed stream belongs to another cid`() {
        assertFalse(
            pageFailureKeepsCommittedStream(
                playFailed = true,
                committedCid = 1L,
                cid = 2L,
            ),
        )
    }

    @Test
    fun `failed page request without committed stream always rolls back`() {
        assertFalse(
            pageFailureKeepsCommittedStream(
                playFailed = true,
                committedCid = null,
                cid = 2L,
            ),
        )
    }

    @Test
    fun `successful page request does not use the keep-stream branch`() {
        assertFalse(
            pageFailureKeepsCommittedStream(
                playFailed = false,
                committedCid = 2L,
                cid = 2L,
            ),
        )
    }
}

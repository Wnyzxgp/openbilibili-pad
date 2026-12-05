package com.openbili.pad.ui.messages

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R9-02：主消息请求在途时，轮询必须跳过而不是取消它。 */
class ImRefreshAllowedTest {

    @Test
    fun idleChatAllowsRefresh() {
        assertTrue(imRefreshAllowed(loading = false, sending = false, refreshActive = false))
    }

    @Test
    fun initialLoadingBlocksRefresh() {
        assertFalse(imRefreshAllowed(loading = true, sending = false, refreshActive = false))
    }

    @Test
    fun sendingBlocksRefresh() {
        assertFalse(imRefreshAllowed(loading = false, sending = true, refreshActive = false))
    }

    @Test
    fun activeMainRequestBlocksNextPoll() {
        // 主消息请求慢于 8 秒时，下一轮轮询应跳过，不能取消仍在等待的请求
        assertFalse(imRefreshAllowed(loading = false, sending = false, refreshActive = true))
    }
}

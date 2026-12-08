package com.openbili.pad.ui.profile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PostsLoadMoreTest {

    @Test
    fun `auto load only when near end without end loading or error`() {
        assertTrue(shouldAutoLoadMorePosts(nearEnd = true, end = false, loading = false, error = null))
        assertFalse(shouldAutoLoadMorePosts(nearEnd = true, end = true, loading = false, error = null))
        assertFalse(shouldAutoLoadMorePosts(nearEnd = true, end = false, loading = true, error = null))
        assertFalse(shouldAutoLoadMorePosts(nearEnd = true, end = false, loading = false, error = "失败"))
    }
}

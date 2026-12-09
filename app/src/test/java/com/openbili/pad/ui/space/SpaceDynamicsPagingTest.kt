package com.openbili.pad.ui.space

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceDynamicsPagingTest {

    @Test
    fun `can load when idle with offset`() {
        assertTrue(
            canLoadMoreSpaceDynamics(
                SpaceState(dynamicsLoading = false, dynamicsOffset = "1234"),
            ),
        )
    }

    @Test
    fun `cannot load while first page is loading`() {
        assertFalse(
            canLoadMoreSpaceDynamics(
                SpaceState(dynamicsLoading = true, dynamicsOffset = "1234"),
            ),
        )
    }

    @Test
    fun `cannot load while load more is in flight`() {
        assertFalse(
            canLoadMoreSpaceDynamics(
                SpaceState(dynamicsLoadingMore = true, dynamicsOffset = "1234"),
            ),
        )
    }

    @Test
    fun `cannot load after reaching the end`() {
        assertFalse(
            canLoadMoreSpaceDynamics(
                SpaceState(dynamicsEnd = true, dynamicsOffset = "1234"),
            ),
        )
    }

    @Test
    fun `cannot load after an error or without offset`() {
        assertFalse(
            canLoadMoreSpaceDynamics(
                SpaceState(dynamicsError = "动态加载失败", dynamicsOffset = "1234"),
            ),
        )
        assertFalse(canLoadMoreSpaceDynamics(SpaceState(dynamicsOffset = "")))
    }
}

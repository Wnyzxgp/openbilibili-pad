package com.openbili.pad.ui.space

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 空间页「关注」按钮的自他判断。自己空间不该出现关注按钮，否则会请求关注自己并报错。 */
class SpaceSelfTest {

    @Test
    fun `own space is self`() {
        assertTrue(isSelfSpace(mid = 97243353L, selfMid = 97243353L))
    }

    @Test
    fun `other space is not self`() {
        assertFalse(isSelfSpace(mid = 111L, selfMid = 97243353L))
    }

    @Test
    fun `logged out is never self`() {
        assertFalse(isSelfSpace(mid = 97243353L, selfMid = 0L))
    }

    @Test
    fun `zero mid is never self`() {
        assertFalse(isSelfSpace(mid = 0L, selfMid = 0L))
        assertFalse(isSelfSpace(mid = 0L, selfMid = 97243353L))
    }
}

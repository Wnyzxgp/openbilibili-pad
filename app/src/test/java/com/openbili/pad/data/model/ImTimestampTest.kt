package com.openbili.pad.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ImTimestampTest {

    @Test
    fun secondTimestampIsConvertedToMillis() {
        // 2023-11-14 22:13:20 UTC，秒级
        assertEquals(1_700_000_000_000L, imTimestampToMillis(1_700_000_000L))
    }

    @Test
    fun millisecondTimestampPassesThrough() {
        assertEquals(1_700_000_000_123L, imTimestampToMillis(1_700_000_000_123L))
    }

    @Test
    fun zeroStaysZero() {
        assertEquals(0L, imTimestampToMillis(0L))
    }

    @Test
    fun negativeValuePassesThrough() {
        assertEquals(-1L, imTimestampToMillis(-1L))
    }
}

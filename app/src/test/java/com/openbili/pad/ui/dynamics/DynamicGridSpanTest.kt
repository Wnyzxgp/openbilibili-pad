package com.openbili.pad.ui.dynamics

import com.openbili.pad.data.model.DynamicItem
import com.openbili.pad.data.model.DynamicLink
import com.openbili.pad.data.model.DynamicOrig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicGridSpanTest {

    private fun item(
        text: String = "纯文字动态",
        videoBvid: String = "",
        imageCover: String = "",
        imageUrls: List<String> = emptyList(),
        link: DynamicLink = DynamicLink(),
        orig: DynamicOrig? = null,
    ) = DynamicItem(
        id = "1",
        type = "DYNAMIC_TYPE_WORD",
        authorName = "UP",
        authorFace = "",
        pubTime = "刚刚",
        text = text,
        videoBvid = videoBvid,
        imageCover = imageCover,
        imageUrls = imageUrls,
        link = link,
        orig = orig,
    )

    @Test
    fun `text only dynamic fills the row`() {
        assertTrue(item().fillsGridRow())
    }

    @Test
    fun `dynamic with video or images keeps one column`() {
        assertFalse(item(videoBvid = "BV1xx").fillsGridRow())
        assertFalse(item(imageCover = "https://i0.hdslb.com/a.jpg").fillsGridRow())
        assertFalse(item(imageUrls = listOf("https://i0.hdslb.com/a.jpg")).fillsGridRow())
    }

    @Test
    fun `dynamic with link cover keeps one column`() {
        val link = DynamicLink(title = "专栏标题", cover = "https://i0.hdslb.com/c.jpg")
        assertFalse(item(link = link).fillsGridRow())
    }

    @Test
    fun `forward of text only keeps the row`() {
        val orig = DynamicOrig(id = "9", type = "DYNAMIC_TYPE_WORD", authorName = "原UP", text = "原动态")
        assertTrue(item(orig = orig).fillsGridRow())
    }

    @Test
    fun `forward with visual original keeps one column`() {
        assertFalse(item(orig = DynamicOrig(id = "9", videoBvid = "BV1yy")).fillsGridRow())
        assertFalse(item(orig = DynamicOrig(id = "9", imageUrls = listOf("https://i0.hdslb.com/b.jpg"))).fillsGridRow())
        assertFalse(item(orig = DynamicOrig(id = "9", title = "专栏标题", cover = "https://i0.hdslb.com/c.jpg")).fillsGridRow())
    }

    @Test
    fun `deleted original has no visual so it fills the row`() {
        val orig = DynamicOrig(id = "9", unavailable = true, unavailableTips = "源动态已被作者删除")
        assertTrue(item(orig = orig).fillsGridRow())
    }
}

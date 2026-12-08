package com.openbili.pad.data.repo

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RelationParserTest {

    private fun obj(json: String) = JsonParser.parseString(json).asJsonObject

    @Test
    fun `page parses list total and offset with tolerant fields`() {
        val page = RelationParsers.page(
            obj(
                """
                {"code":0,"data":{"list":[
                  {"mid":1,"uname":"甲","face":"http://i0.hdslb.com/a.jpg","sign":"签名","official_verify":{"type":1,"desc":"认证"}},
                  {"mid":2,"uname":"乙"}
                ],"total":42,"offset":"12"}}
                """.trimIndent(),
            ),
        )
        assertEquals(2, page.items.size)
        assertEquals(42L, page.total)
        assertEquals("12", page.nextOffset)
        assertEquals(1L, page.items[0].mid)
        assertEquals("https://i0.hdslb.com/a.jpg", page.items[0].face)
        assertEquals("认证", page.items[0].official)
        assertEquals("", page.items[1].sign)
    }

    @Test
    fun `page tolerates missing data and missing offset`() {
        val empty = RelationParsers.page(obj("""{"code":-101}"""))
        assertTrue(empty.items.isEmpty())
        assertEquals(0, empty.total)
        assertNull(empty.nextOffset)

        val noOffset = RelationParsers.page(
            obj("""{"data":{"list":[{"mid":3,"uname":"丙"}],"total":1}}"""),
        )
        assertNull(noOffset.nextOffset)
    }

    @Test
    fun `page parses tag as array null or missing`() {
        val page = RelationParsers.page(
            obj(
                """
                {"data":{"list":[
                  {"mid":1,"uname":"甲","tag":[12,34]},
                  {"mid":2,"uname":"乙","tag":null},
                  {"mid":3,"uname":"丙"}
                ]}}
                """.trimIndent(),
            ),
        )
        assertEquals(listOf(12L, 34L), page.items[0].tagIds)
        assertEquals(emptyList<Long>(), page.items[1].tagIds)
        assertNull(page.items[2].tagIds)
    }

    @Test
    fun `viewer relations accepts object array and missing data`() {
        val objectShape = RelationParsers.viewerRelations(
            obj("""{"data":{"1":{"attribute":2},"2":{"attribute":6}}}"""),
        )
        assertEquals(mapOf(1L to 2, 2L to 6), objectShape)

        val arrayShape = RelationParsers.viewerRelations(
            obj("""{"data":[{"mid":3,"attribute":0},{"mid":4,"attribute":128}]}"""),
        )
        assertEquals(mapOf(3L to 0, 4L to 128), arrayShape)

        assertTrue(RelationParsers.viewerRelations(obj("""{"code":0}""")).isEmpty())
    }

    @Test
    fun `groups parse tagid name count`() {
        val groups = RelationParsers.groups(
            obj("""{"data":[{"tagid":-10,"name":"特别关注","count":3},{"tagid":157,"name":"故事","count":5}]}"""),
        )
        assertEquals(2, groups.size)
        assertEquals(-10L, groups[0].tagId)
        assertEquals("特别关注", groups[0].name)
        assertEquals(3, groups[0].count)
    }

    @Test
    fun `userTags accepts object and array shapes`() {
        val objectShape = RelationParsers.userTags(
            obj("""{"data":{"157":"故事","391":"原神"}}"""),
        )
        assertEquals(mapOf(157L to "故事", 391L to "原神"), objectShape)

        val arrayShape = RelationParsers.userTags(
            obj("""{"data":[{"tagid":157,"name":"故事"},{"tagid":-10,"name":"特别关注"}]}"""),
        )
        assertEquals(mapOf(157L to "故事", -10L to "特别关注"), arrayShape)
    }

    @Test
    fun `userArray handles non array data`() {
        assertTrue(RelationParsers.userArray(obj("""{"data":null}""")).isEmpty())
        assertTrue(RelationParsers.userArray(obj("""{"data":{"list":[]}}""")).isEmpty())
    }
}

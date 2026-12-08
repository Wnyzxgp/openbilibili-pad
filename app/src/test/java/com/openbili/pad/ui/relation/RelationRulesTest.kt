package com.openbili.pad.ui.relation

import com.openbili.pad.data.model.RelationGroup
import com.openbili.pad.data.model.RelationUser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelationRulesTest {

    @Test
    fun `attribute maps to action and label`() {
        assertEquals(RelationAction.FOLLOW, relationAction(0, isFansPage = false))
        assertEquals(RelationAction.FOLLOWED, relationAction(2, isFansPage = false))
        assertEquals(RelationAction.MUTUAL, relationAction(6, isFansPage = false))
        assertEquals("关注", relationActionLabel(RelationAction.FOLLOW, false))
        assertEquals("回关", relationActionLabel(RelationAction.FOLLOW, true))
        assertEquals("互相关注", relationActionLabel(RelationAction.MUTUAL, true))
    }

    @Test
    fun `merge keeps first occurrence and order`() {
        val a = RelationUser(mid = 1, name = "用户A")
        val b = RelationUser(mid = 2, name = "用户B")
        val a2 = RelationUser(mid = 1, name = "用户A-新")
        val merged = mergeRelationUsers(listOf(a, b), listOf(a2, RelationUser(mid = 3)))
        assertEquals(listOf(1L, 2L, 3L), merged.map { it.mid })
        assertEquals("用户A", merged[0].name)
    }

    @Test
    fun `privacy codes are not retryable and use readable message`() {
        assertTrue(isPrivacyError(22115))
        assertTrue(isPrivacyError(22118))
        assertFalse(isPrivacyRetryable(22115))
        assertTrue(isPrivacyRetryable(-500))

        assertEquals(
            "对方设置了隐私，无法查看关注列表",
            relationErrorMessage(22115, null, fansPage = false),
        )
        assertEquals(
            "对方设置了隐私，无法查看粉丝列表",
            relationErrorMessage(22118, "请求失败 22118", fansPage = true),
        )
        assertEquals(
            "服务端说明",
            relationErrorMessage(22115, "服务端说明", fansPage = false),
        )
    }

    @Test
    fun `group entries put fixed groups first and skip whisper duplicate`() {
        val groups = listOf(
            RelationGroup(391L, "原神", 4),
            RelationGroup(0L, "默认分组", 10),
            RelationGroup(-10L, "特别关注", 3),
            RelationGroup(157L, "故事", 5),
            RelationGroup(-1L, "悄悄关注", 2),
        )
        val entries = buildGroupEntries(
            groups = groups,
            followingsTotal = 657,
            whisperCount = 2,
            whisperAvailable = true,
        )
        assertEquals(
            listOf("全部关注", "特别关注", "默认分组", "原神", "故事", "悄悄关注"),
            entries.map { it.name },
        )
        assertEquals(657L, entries[0].count)
    }

    @Test
    fun `page limit text uses count when known`() {
        assertEquals("仅可查看前 250 位", pageLimitText(RELATION_TYPE_FOLLOWINGS, 250))
        assertEquals("仅可查看部分粉丝", pageLimitText(RELATION_TYPE_FANS, null))
    }
}

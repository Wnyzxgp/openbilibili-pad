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
        assertEquals(RelationAction.FOLLOW, relationAction(0))
        assertEquals(RelationAction.FOLLOWED, relationAction(2))
        assertEquals(RelationAction.MUTUAL, relationAction(6))
        assertEquals(RelationAction.NONE, relationAction(null))
        assertEquals(RelationAction.NONE, relationAction(-1))
        assertEquals(RelationAction.NONE, relationAction(128))
        assertEquals("关注", relationActionLabel(RelationAction.FOLLOW, isOwnFansPage = false))
        assertEquals("回关", relationActionLabel(RelationAction.FOLLOW, isOwnFansPage = true))
        assertEquals("互相关注", relationActionLabel(RelationAction.MUTUAL, isOwnFansPage = true))
        assertEquals(null, relationActionLabel(RelationAction.NONE, isOwnFansPage = false))
    }

    @Test
    fun `displayed attribute prefers viewer relation for others`() {
        val user = RelationUser(mid = 9, name = "用户", attribute = 2)
        assertEquals(2, displayedAttribute(user, isSelf = true, viewerMid = 1, viewerRelation = emptyMap()))
        assertEquals(null, displayedAttribute(user.copy(mid = 1), isSelf = true, viewerMid = 1, viewerRelation = emptyMap()))
        assertEquals(6, displayedAttribute(user, isSelf = false, viewerMid = 1, viewerRelation = mapOf(9L to 6)))
        assertEquals(null, displayedAttribute(user, isSelf = false, viewerMid = 1, viewerRelation = emptyMap()))
    }

    @Test
    fun `following a known fan restores mutual`() {
        assertEquals(6, attributeAfterFollow(isFan = true))
        assertEquals(2, attributeAfterFollow(isFan = false))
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
    fun `can load more only without error end or in flight`() {
        val base = RelationListState(page = 2)
        assertTrue(canLoadMore(base))
        assertFalse(canLoadMore(base.copy(error = "加载失败")))
        assertFalse(canLoadMore(base.copy(listEnd = true)))
        assertFalse(canLoadMore(base.copy(page = 0)))
        assertFalse(canLoadMore(base.copy(loadingMore = true)))
    }

    @Test
    fun `special follow label reflects current state`() {
        assertEquals("设为特别关注", specialActionLabel(isSpecial = false))
        assertEquals("取消特别关注", specialActionLabel(isSpecial = true))
    }

    @Test
    fun `pending group ops override stale server list`() {
        val server = listOf(RelationGroup(0L, "默认分组", 10), RelationGroup(7L, "Old", 2))
        val created = RelationGroup(9L, "New", 0)
        val (withCreate, createPending) = applyPending(
            server,
            listOf(PendingGroupOp.Create(9, "New")),
        )
        assertEquals(listOf(0L, 7L, 9L), withCreate.map { it.tagId })
        assertEquals(1, createPending.size)

        val (confirmed, none) = applyPending(
            server + created,
            listOf(PendingGroupOp.Create(9, "New")),
        )
        assertTrue(none.isEmpty())
        assertEquals(3, confirmed.size)

        val (renamed, renamePending) = applyPending(
            server,
            listOf(PendingGroupOp.Rename(7, "NewName")),
        )
        assertEquals("NewName", renamed.first { it.tagId == 7L }.name)
        assertEquals(1, renamePending.size)

        val (deleted, deletePending) = applyPending(
            server,
            listOf(PendingGroupOp.Delete(7)),
        )
        assertFalse(deleted.any { it.tagId == 7L })
        assertEquals(1, deletePending.size)

        val (alreadyDeleted, cleared) = applyPending(
            listOf(RelationGroup(0L, "默认分组", 10)),
            listOf(PendingGroupOp.Delete(7)),
        )
        assertTrue(cleared.isEmpty())
        assertEquals(1, alreadyDeleted.size)
    }

    @Test
    fun `page limit text uses count when known`() {
        assertEquals("仅可查看前 250 位", pageLimitText(RELATION_TYPE_FOLLOWINGS, 250))
        assertEquals("仅可查看部分粉丝", pageLimitText(RELATION_TYPE_FANS, null))
    }
}

package com.openbili.pad.ui.relation

import com.openbili.pad.data.model.RelationGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RelationGroupRulesTest {

    @Test
    fun `fixed groups are not editable`() {
        assertTrue(RelationGroupRules.isFixedGroup(-10))
        assertTrue(RelationGroupRules.isFixedGroup(0))
        assertTrue(RelationGroupRules.isFixedGroup(-1))
        assertFalse(RelationGroupRules.isFixedGroup(123))
    }

    @Test
    fun `name validation rejects blank and too long and duplicate`() {
        assertEquals(GroupNameError.EMPTY, RelationGroupRules.validateName("  ", listOf("故事")))
        assertEquals(
            GroupNameError.TOO_LONG,
            RelationGroupRules.validateName("x".repeat(21), emptyList()),
        )
        assertEquals(
            GroupNameError.DUPLICATE,
            RelationGroupRules.validateName(" 故事 ", listOf("故事")),
        )
        assertNull(RelationGroupRules.validateName(" 新分组 ", listOf("故事")))
    }

    @Test
    fun `empty selection means default group`() {
        assertEquals(listOf(0L), RelationGroupRules.normalizeSelection(emptySet()))
        assertEquals(listOf(157L, 391L), RelationGroupRules.normalizeSelection(setOf(391L, 157L)))
    }

    @Test
    fun `move updates counts and never goes negative`() {
        val counts = mapOf(-10L to 2L, 0L to 10L, 157L to 3L)
            .mapValues { it.value.toInt() }
        val result = RelationGroupRules.applyMove(counts, from = 157L, to = listOf(391L, 0L))
        assertEquals(2, result[157L])
        assertEquals(1, result[391L])
        assertEquals(11, result[0L])

        val emptyFrom = RelationGroupRules.applyMove(mapOf(157L to 0), from = 157L, to = emptyList())
        assertEquals(0, emptyFrom[157L])
    }

    @Test
    fun `remains in current group only when tags contain it`() {
        assertTrue(RelationGroupRules.remainsInCurrentGroup(null, emptyMap()))
        assertTrue(RelationGroupRules.remainsInCurrentGroup(157L, mapOf(157L to "游戏")))
        assertFalse(RelationGroupRules.remainsInCurrentGroup(157L, mapOf(391L to "原神")))
        assertTrue(RelationGroupRules.remainsInCurrentGroup(0L, emptyMap()))
        assertFalse(RelationGroupRules.remainsInCurrentGroup(0L, mapOf(157L to "游戏")))
    }

    @Test
    fun `group order puts special and default first and whisper last`() {
        val groups = listOf(
            RelationGroup(-1L, "悄悄关注", 2),
            RelationGroup(391L, "原神", 4),
            RelationGroup(0L, "默认分组", 10),
            RelationGroup(-10L, "特别关注", 3),
            RelationGroup(157L, "故事", 5),
        )
        assertEquals(
            listOf(-10L, 0L, 391L, 157L, -1L),
            RelationGroupRules.orderGroups(groups).map { it.tagId },
        )
    }
}

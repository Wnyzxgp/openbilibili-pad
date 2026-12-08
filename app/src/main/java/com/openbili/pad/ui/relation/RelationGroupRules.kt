package com.openbili.pad.ui.relation

import com.openbili.pad.data.model.RelationGroup

/** 分组名不合法的原因；文案由 UI 映射 */
enum class GroupNameError { EMPTY, TOO_LONG, DUPLICATE }

/**
 * 关注分组管理的纯规则：固定分组、名称校验、选择转换、数量增减。
 *
 * tagid 约定（实测）：-10 特别关注、0 默认分组、-1 悄悄关注，其余为自定义分组。
 */
object RelationGroupRules {

    const val TAG_SPECIAL = -10L
    const val TAG_DEFAULT = 0L
    const val TAG_WHISPER = -1L
    const val MAX_NAME_LENGTH = 20

    fun isFixedGroup(tagId: Long): Boolean =
        tagId == TAG_SPECIAL || tagId == TAG_DEFAULT || tagId == TAG_WHISPER

    fun validateName(name: String, existing: List<String>): GroupNameError? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return GroupNameError.EMPTY
        if (trimmed.length > MAX_NAME_LENGTH) return GroupNameError.TOO_LONG
        if (existing.any { it.trim() == trimmed }) return GroupNameError.DUPLICATE
        return null
    }

    /** 弹窗里未勾选任何分组时，表示只放在默认分组 */
    fun normalizeSelection(tagIds: Set<Long>): List<Long> =
        if (tagIds.isEmpty()) listOf(TAG_DEFAULT) else tagIds.sorted()

    /** 左栏数量：从 [from] 移出、移入 [to]；只处理存在的分组，不产生负数 */
    fun applyMove(
        counts: Map<Long, Int>,
        from: Long?,
        to: List<Long>,
    ): Map<Long, Int> {
        val result = counts.toMutableMap()
        from?.let { tag ->
            result[tag] = ((result[tag] ?: 0) - 1).coerceAtLeast(0)
        }
        to.forEach { tag ->
            result[tag] = (result[tag] ?: 0) + 1
        }
        return result
    }

    /** 当前正在查看某个分组时，UP 被移出该分组后应从列表移除；移入其他分组则保留 */
    fun remainsInCurrentGroup(viewing: Long?, userTags: Map<Long, String>): Boolean {
        if (viewing == null) return true
        if (viewing == TAG_DEFAULT) return userTags.isEmpty()
        return userTags.containsKey(viewing)
    }

    /** 固定分组在前（特别关注、默认），自定义按原顺序，悄悄关注在末尾 */
    fun orderGroups(groups: List<RelationGroup>): List<RelationGroup> {
        val special = groups.firstOrNull { it.tagId == TAG_SPECIAL }
        val default = groups.firstOrNull { it.tagId == TAG_DEFAULT }
        val whisper = groups.firstOrNull { it.tagId == TAG_WHISPER }
        val custom = groups.filter { it.tagId > 0 }
        return listOfNotNull(special, default) + custom + listOfNotNull(whisper)
    }
}

/** 已提交、但服务端 tags 列表尚未确认的乐观变更 */
internal sealed interface PendingGroupOp {
    data class Create(val tagId: Long, val name: String) : PendingGroupOp
    data class Rename(val tagId: Long, val name: String) : PendingGroupOp
    data class Delete(val tagId: Long) : PendingGroupOp
}

/**
 * 把未确认的乐观变更叠加到服务端列表上。
 * 返回 (合并后的列表, 仍未确认的变更)；已被服务端结果确认的变更会从 pending 中移除。
 */
internal fun applyPending(
    server: List<RelationGroup>,
    pending: List<PendingGroupOp>,
): Pair<List<RelationGroup>, List<PendingGroupOp>> {
    var groups = server
    val stillPending = mutableListOf<PendingGroupOp>()
    for (op in pending) {
        when (op) {
            is PendingGroupOp.Create -> {
                if (groups.none { it.tagId == op.tagId }) {
                    groups = groups + RelationGroup(op.tagId, op.name, 0)
                    stillPending += op
                }
            }

            is PendingGroupOp.Rename -> {
                val target = groups.firstOrNull { it.tagId == op.tagId }
                if (target == null || target.name == op.name) {
                    // 服务端还没有这个分组（可能和 Create 同批），保留变更；或已生效
                    if (target == null) stillPending += op
                } else {
                    groups = groups.map {
                        if (it.tagId == op.tagId) it.copy(name = op.name) else it
                    }
                    stillPending += op
                }
            }

            is PendingGroupOp.Delete -> {
                if (groups.any { it.tagId == op.tagId }) {
                    groups = groups.filterNot { it.tagId == op.tagId }
                    stillPending += op
                }
            }
        }
    }
    return groups to stillPending
}

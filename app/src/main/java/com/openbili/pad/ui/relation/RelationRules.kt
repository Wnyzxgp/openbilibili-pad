package com.openbili.pad.ui.relation

import com.openbili.pad.data.model.RelationGroup
import com.openbili.pad.data.model.RelationUser

/**
 * 关注 / 粉丝页的纯逻辑：关系按钮、分页合并、隐私错误映射、分组栏条目。
 *
 * 这里不引用 Android，方便 JVM 单测；UI 与 ViewModel 都只用这里的规则，避免两处判断不一致。
 */

/** 路由与接口里使用的列表类型 */
const val RELATION_TYPE_FOLLOWINGS = "followings"
const val RELATION_TYPE_FANS = "fans"

/** 搜索输入防抖，毫秒 */
const val searchDebounceMs = 300L

/** x/relation/tags 里约定的分组 id：-10 特别关注，0 默认分组，-1 悄悄关注 */
const val SPECIAL_GROUP_ID = -10L
const val DEFAULT_GROUP_ID = 0L
const val WHISPER_GROUP_ID = -1L

/** 关注 / 粉丝列表的两个 tab */
enum class RelationTab(val type: String, val label: String) {
    FOLLOWINGS(RELATION_TYPE_FOLLOWINGS, "关注"),
    FANS(RELATION_TYPE_FANS, "粉丝"),
    ;

    companion object {
        /** 路由参数归一化：只认 fans，其余一律按关注处理 */
        fun fromType(type: String?): RelationTab =
            if (type == RELATION_TYPE_FANS) FANS else FOLLOWINGS
    }
}

/** 列表项右侧按钮要表达的关系 */
enum class RelationAction { FOLLOW, FOLLOWED, MUTUAL, NONE }

/**
 * 根据当前登录用户与对方的关系决定按钮。
 *
 * 0 未关注 → 「关注」；2 已关注 → 「已关注」；6 互相关注 → 「互相关注」；
 * null / 负数表示关系未知（查询失败），不显示按钮。
 */
fun relationAction(attribute: Int?): RelationAction = when {
    attribute == null || attribute < 0 -> RelationAction.NONE
    attribute == 0 -> RelationAction.FOLLOW
    attribute == 6 -> RelationAction.MUTUAL
    attribute == 128 -> RelationAction.NONE
    else -> RelationAction.FOLLOWED
}

/** 关系按钮文案；只有「我自己的粉丝页」才把关注说成「回关」 */
fun relationActionLabel(action: RelationAction, isOwnFansPage: Boolean): String? = when (action) {
    RelationAction.FOLLOW -> if (isOwnFansPage) "回关" else "关注"
    RelationAction.FOLLOWED -> "已关注"
    RelationAction.MUTUAL -> "互相关注"
    RelationAction.NONE -> null
}

/** 列表行该用哪个关系值：自己的列表用接口 attribute，他人列表用 viewerRelation */
fun displayedAttribute(
    user: RelationUser,
    isSelf: Boolean,
    viewerMid: Long,
    viewerRelation: Map<Long, Int>,
): Int? = when {
    user.mid == viewerMid -> null
    isSelf -> user.attribute
    else -> viewerRelation[user.mid]
}

/** 关注成功后写入的属性：对方关注了我就是互粉，否则是已关注 */
fun attributeAfterFollow(isFan: Boolean): Int = if (isFan) 6 else 2

/** 特别关注菜单项文案 */
fun specialActionLabel(isSpecial: Boolean): String = if (isSpecial) "取消特别关注" else "设为特别关注"

/** 设置分组对话框：空集合表示仅默认分组 */
fun toggleGroupSelection(current: Set<Long>, tagId: Long): Set<Long> =
    when {
        tagId <= 0L -> emptySet()
        tagId in current -> current - tagId
        else -> current + tagId
    }

/** 分页合并：按 mid 去重，保留先出现的顺序（旧列表在前） */
fun mergeRelationUsers(
    existing: List<RelationUser>,
    incoming: List<RelationUser>,
): List<RelationUser> {
    if (incoming.isEmpty()) return existing
    val seen = HashSet<Long>(existing.size + incoming.size)
    val merged = ArrayList<RelationUser>(existing.size + incoming.size)
    for (user in existing) {
        if (seen.add(user.mid)) merged.add(user)
    }
    for (user in incoming) {
        if (seen.add(user.mid)) merged.add(user)
    }
    return merged
}

// ---------------------------------------------------------------- 错误与上限

/** 对方设置了「关注列表隐私」 */
private const val CODE_FOLLOWINGS_PRIVACY = 22115

/** 对方设置了「粉丝列表隐私」 */
private const val CODE_FANS_PRIVACY = 22118

/** 隐私错误：属于「没有权限看」，重试没有意义 */
fun isPrivacyError(code: Int): Boolean =
    code == CODE_FOLLOWINGS_PRIVACY || code == CODE_FANS_PRIVACY

/** 隐私错误时是否值得让用户点重试（隐私一律 false） */
fun isPrivacyRetryable(code: Int): Boolean = !isPrivacyError(code)

/**
 * 把业务错误翻译成可读文案。
 *
 * 优先用服务端 message；[RelationApi] 在 message 为空时会填「请求失败 <code>」，
 * 这种占位文案要当成空处理，隐私错误才能显示我们自己的说明。
 */
fun relationErrorMessage(
    code: Int,
    serverMessage: String?,
    fansPage: Boolean,
): String {
    val raw = serverMessage?.trim().orEmpty()
    val usable = raw.takeIf {
        it.isNotBlank() && it != "请求失败 $code" && it != "请求失败（$code）"
    }
    if (isPrivacyError(code)) {
        return usable ?: if (fansPage) {
            "对方设置了隐私，无法查看粉丝列表"
        } else {
            "对方设置了隐私，无法查看关注列表"
        }
    }
    return usable ?: "请求失败（$code）"
}

/** 列表底部的上限文案；[limit] 是已加载到的条数 */
fun pageLimitText(type: String, limit: Int?): String {
    if (limit != null && limit > 0) return "仅可查看前 $limit 位"
    return if (type == RELATION_TYPE_FANS) "仅可查看部分粉丝" else "仅可查看部分关注"
}

/** 是否还能自动加载下一页：出错后不自动重试，只能点 footer 的「重试」 */
fun canLoadMore(list: RelationListState): Boolean =
    !list.loading && !list.loadingMore && !list.listEnd && list.page > 0 && list.error == null

// ---------------------------------------------------------------- 分组栏

/** 分组栏当前选中的过滤维度 */
enum class RelationGroupFilter { ALL, TAG, WHISPER }

/** 分组栏的一个选中项；[tagId] 只在 [RelationGroupFilter.TAG] 时有意义 */
data class RelationGroupSelection(
    val filter: RelationGroupFilter = RelationGroupFilter.ALL,
    val tagId: Long = 0L,
)

/** 分组栏的一行（横向 chips 复用同一份数据） */
data class RelationGroupEntry(
    val selection: RelationGroupSelection,
    val name: String,
    val count: Long,
)

/**
 * 组装分组栏：全部关注 / 特别关注 / 默认分组 / 自定义分组 / 悄悄关注。
 *
 * [followingsTotal] 是关注列表接口给的 total；[whisperAvailable] 为 false 时不显示悄悄关注
 * （接口不可用时不能留一个永远为空的分组）。
 */
fun buildGroupEntries(
    groups: List<RelationGroup>,
    followingsTotal: Long,
    whisperCount: Long?,
    whisperAvailable: Boolean,
): List<RelationGroupEntry> {
    val special = groups.firstOrNull { it.tagId == SPECIAL_GROUP_ID }
    val default = groups.firstOrNull { it.tagId == DEFAULT_GROUP_ID }
    val entries = ArrayList<RelationGroupEntry>(groups.size + 4)
    entries += RelationGroupEntry(
        RelationGroupSelection(),
        "全部关注",
        followingsTotal.coerceAtLeast(0L),
    )
    entries += RelationGroupEntry(
        RelationGroupSelection(RelationGroupFilter.TAG, SPECIAL_GROUP_ID),
        "特别关注",
        (special?.count ?: 0).toLong(),
    )
    entries += RelationGroupEntry(
        RelationGroupSelection(RelationGroupFilter.TAG, DEFAULT_GROUP_ID),
        "默认分组",
        (default?.count ?: 0).toLong(),
    )
    groups.asSequence()
        .filter {
            it.tagId != SPECIAL_GROUP_ID &&
                it.tagId != DEFAULT_GROUP_ID &&
                // -1 是悄悄关注，单独一行，不能让 tags 接口把它当自定义分组重复列出
                it.tagId != WHISPER_GROUP_ID &&
                it.name.isNotBlank()
        }
        .forEach { group ->
            entries += RelationGroupEntry(
                RelationGroupSelection(RelationGroupFilter.TAG, group.tagId),
                group.name,
                group.count.toLong(),
            )
        }
    if (whisperAvailable) {
        entries += RelationGroupEntry(
            RelationGroupSelection(RelationGroupFilter.WHISPER),
            "悄悄关注",
            (whisperCount ?: 0L).coerceAtLeast(0L),
        )
    }
    return entries
}

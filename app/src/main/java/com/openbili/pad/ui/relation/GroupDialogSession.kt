package com.openbili.pad.ui.relation

/**
 * 「设置分组」弹窗前要先拉取该 UP 的 userTags；响应回来时用户可能已经关闭弹窗或换了人。
 * 每次 open/close 递增 token，只有 token 与当前 mid 都匹配才允许写入弹窗状态。
 */
class GroupDialogSession {
    private var seq = 0
    private var mid: Long? = null

    fun open(targetMid: Long): Int {
        seq += 1
        mid = targetMid
        return seq
    }

    fun close() {
        seq += 1
        mid = null
    }

    fun isActive(token: Int, targetMid: Long): Boolean =
        token == seq && mid == targetMid
}

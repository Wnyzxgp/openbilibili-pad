package com.openbili.pad.ui.video

import com.openbili.pad.data.model.Comment

/**
 * 合并楼中楼：服务端结果为准，但保留当前列表里尚未被服务端回读的本地评论。
 * 服务端按时间正序返回（旧→新），合并后仍按时间正序，避免新发言跳到错误位置。
 */
internal fun mergeThreadReplies(server: List<Comment>, current: List<Comment>): List<Comment> {
    val serverIds = server.mapTo(HashSet()) { it.id }
    val pendingLocal = current.filter { it.local && it.id !in serverIds }
    return (server + pendingLocal).sortedWith(compareBy({ it.timeSec }, { it.id }))
}

/** 主评论：本地乐观评论固定在最前，其余保持服务端顺序。 */
internal fun mergeRootComments(server: List<Comment>, current: List<Comment>): List<Comment> {
    val serverIds = server.mapTo(HashSet()) { it.id }
    val pendingLocal = current.filter { it.local && it.id !in serverIds }
    return pendingLocal + server.filter { s -> pendingLocal.none { it.id == s.id } }
}

/**
 * 发送成功后的插入：只把刚发的评论放到最前，保留当前列表里的全部评论。
 * 不能用 [mergeRootComments]——它把第一个参数当作完整服务端结果，会丢掉已有评论。
 */
internal fun insertSentRootComment(sent: Comment, current: List<Comment>): List<Comment> =
    listOf(sent) + current.filter { it.id != sent.id }

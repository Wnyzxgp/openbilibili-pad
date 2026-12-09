package com.openbili.pad.ui.dynamics

/** 点赞乐观更新：返回 (是否已赞, 点赞数)，计数不为负 */
fun nextLike(current: Pair<Boolean, Int>): Pair<Boolean, Int> {
    val (liked, count) = current
    val next = !liked
    return next to (count + if (next) 1 else -1).coerceAtLeast(0)
}

/**
 * 在途请求集合：同一个 id 的请求未结束前，[tryAcquire] 返回 false。
 * 用于点赞防连点（R14-09）；只在主线程使用，不需要加锁。
 */
class InFlightSet {
    private val ids = mutableSetOf<String>()

    /** 成功占用返回 true；已在途返回 false */
    fun tryAcquire(id: String): Boolean = ids.add(id)

    fun release(id: String) {
        ids.remove(id)
    }

    fun isBusy(id: String): Boolean = id in ids
}

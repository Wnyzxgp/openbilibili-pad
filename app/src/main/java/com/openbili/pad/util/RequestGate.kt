package com.openbili.pad.util

import java.util.concurrent.atomic.AtomicInteger

/**
 * 请求令牌：每次发起新请求调用 [next] 并保存返回值，回调提交前用 [isCurrent] 校验。
 *
 * 用于「旧响应不得覆盖新选择」的场景（搜索、评论翻页、切分 P）。
 * 线程安全，可从任意线程调用。
 */
class RequestGate {

    private val current = AtomicInteger(0)

    fun next(): Int = current.incrementAndGet()

    fun isCurrent(token: Int): Boolean = token == current.get()

    fun currentToken(): Int = current.get()

    fun invalidate() {
        current.incrementAndGet()
    }
}

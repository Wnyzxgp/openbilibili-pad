package com.openbili.pad.util

import kotlin.coroutines.cancellation.CancellationException

/**
 * 与 [runCatching] 相同，但不吞协程取消：CancellationException 会原样重抛，
 * 避免页面离开后继续写错误状态或发下一个请求。
 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

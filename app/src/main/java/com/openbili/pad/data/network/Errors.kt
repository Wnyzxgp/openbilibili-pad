package com.openbili.pad.data.network

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** 把异常翻译成用户能看懂的话，避免把 `Unable to resolve host ...` 这种原文丢到界面上 */
object Errors {

    fun isOffline(error: Throwable?): Boolean {
        var e: Throwable? = error
        while (e != null) {
            if (e is UnknownHostException || e is ConnectException) return true
            val msg = e.message.orEmpty()
            if (msg.contains("Unable to resolve host", ignoreCase = true) ||
                msg.contains("Failed to connect", ignoreCase = true) ||
                msg.contains("Network is unreachable", ignoreCase = true)
            ) {
                return true
            }
            e = e.cause
        }
        return false
    }

    fun friendly(error: Throwable?, fallback: String = "网络异常，请稍后重试"): String {
        if (error == null) return fallback
        if (isOffline(error)) return "网络连接不可用"
        var e: Throwable? = error
        while (e != null) {
            if (e is SocketTimeoutException) return "连接超时，请重试"
            e = e.cause
        }
        val msg = error.message.orEmpty()
        if (msg.startsWith("HTTP ")) return "服务器开小差了（$msg）"
        return msg.ifBlank { fallback }
    }
}

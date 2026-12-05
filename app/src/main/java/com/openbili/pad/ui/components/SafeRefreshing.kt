package com.openbili.pad.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay

/**
 * 下拉刷新指示器的安全状态：
 * - 用户下拉时置 true，页面加载结束后自动收起（多留 250ms，避免只闪一下）
 * - 12 秒兜底：即使 ViewModel 的 loading 卡住，指示器也不会一直挂在屏幕上
 */
@Composable
fun rememberSafeRefreshing(isLoading: Boolean): MutableState<Boolean> {
    val refreshing = remember { mutableStateOf(false) }

    // 超时兜底
    LaunchedEffect(refreshing.value) {
        if (refreshing.value) {
            delay(12_000L)
            refreshing.value = false
        }
    }

    // 加载结束 → 延迟一点收起
    LaunchedEffect(isLoading, refreshing.value) {
        if (refreshing.value && !isLoading) {
            delay(250L)
            refreshing.value = false
        }
    }

    return refreshing
}

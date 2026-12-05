package com.openbili.pad.playback

import com.openbili.pad.data.local.DanmakuPrefsStore
import com.openbili.pad.data.model.DanmakuItem
import com.openbili.pad.ui.player.DanmakuSettings

/**
 * 小窗弹幕的数据源：播放页把当前视频的弹幕表放在这里，悬浮窗的弹幕层直接消费，
 * 避免在服务里重新请求（也保证和页内弹幕完全一致）。
 */
object FloatDanmakuStore {

    @Volatile
    var items: List<DanmakuItem> = emptyList()
        private set

    fun set(list: List<DanmakuItem>) {
        if (list === items) return
        // 接口返回的弹幕表不保证按时间排序，这里排一次，播放端才能顺序取用
        items = if (list.size <= 1) list else list.sortedBy { it.timeMs }
    }

    fun clear() {
        items = emptyList()
    }

    fun settings(): DanmakuSettings = DanmakuPrefsStore.state.value
}
package com.openbili.pad.ui.dynamics

import androidx.compose.runtime.Immutable
import com.openbili.pad.data.model.DynamicOrig

/**
 * 动态相关的全部跳转；由 AppRoot 构造一次，首页动态、我的动态、UP 主页、动态详情共用。
 * 只持有 lambda，不依赖 Android，可以直接做 JVM 单测。
 */
@Immutable
class DynamicNav(
    val openDynamic: (String) -> Unit,
    val openSpace: (Long, String) -> Unit,
    val openVideo: (String) -> Unit,
    val openBangumi: (Long, String) -> Unit,
    val openLiveRoom: (Long, String) -> Unit,
) {
    /** 按目标分发；空 id、None 都不跳 */
    fun open(target: OrigTarget) {
        when (target) {
            is OrigTarget.Dynamic -> if (target.id.isNotBlank()) openDynamic(target.id)
            is OrigTarget.Bangumi -> openBangumi(target.seasonId, target.title)
            is OrigTarget.LiveRoom -> openLiveRoom(target.roomId, target.title)
            OrigTarget.None -> Unit
        }
    }

    /** 原卡片点击 */
    fun openOrig(orig: DynamicOrig) = open(origTarget(orig))

    companion object {
        /** 预览和测试用；正式页面必须传入 AppRoot 构造的实例 */
        val Noop = DynamicNav({}, { _, _ -> }, {}, { _, _ -> }, { _, _ -> })
    }
}

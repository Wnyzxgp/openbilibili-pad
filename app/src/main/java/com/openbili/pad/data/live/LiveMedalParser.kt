package com.openbili.pad.data.live

import com.google.gson.JsonArray

/** 直播弹幕里的粉丝牌信息（来自 DANMU_MSG.info[3]） */
data class LiveMedalInfo(
    val name: String = "",
    val level: Int = 0,
    val colorStart: Int = 0,
    val colorEnd: Int = 0,
    val colorBorder: Int = 0,
    val iconId: Long = 0L,
    val guardLevel: Int = 0,
)

/**
 * 解析 `DANMU_MSG.info[3]`。
 *
 * 字段顺序（官方）：0 等级 / 1 名称 / 7 边框色 / 8 渐变起 / 9 渐变止 / 10 大航海。
 * 该数组可能是空数组或短数组，必须先判长度，否则整条弹幕会被异常吞掉。
 */
object LiveMedalParser {

    fun parse(medal: JsonArray?): LiveMedalInfo {
        fun at(index: Int) = medal?.takeIf { it.size() > index }?.get(index)
        fun str(index: Int): String =
            at(index)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        fun int(index: Int): Int =
            at(index)?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
        return LiveMedalInfo(
            name = str(1),
            level = int(0),
            colorBorder = int(7),
            colorStart = int(8),
            colorEnd = int(9),
            iconId = int(6).toLong(),
            guardLevel = int(10),
        )
    }
}

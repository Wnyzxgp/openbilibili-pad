package com.openbili.pad.data.model

/** 二维码生成结果 */
data class QrTicket(
    val key: String,
    val url: String,
)

/** 二维码轮询状态 */
sealed interface QrPoll {
    /** 还没扫码 */
    data object Waiting : QrPoll

    /** 已扫码，等待手机端确认 */
    data object Scanned : QrPoll

    /** 二维码过期 */
    data object Expired : QrPoll

    /** 登录成功，Cookie 已写入 */
    data object Success : QrPoll

    data class Failure(val message: String) : QrPoll
}

/** 当前登录账号 */
data class Account(
    val mid: Long,
    val name: String,
    val face: String,
    val level: Int,
    val vipStatus: Int,
) {
    val isVip: Boolean get() = vipStatus == 1
}

data class NavData(
    val isLogin: Boolean = false,
    val mid: Long = 0,
    val uname: String = "",
    val face: String = "",
    val level_info: LevelInfo? = null,
    val vipStatus: Int = 0,
    /** 硬币数在接口里可能是小数（如 350.8），必须用 Double */
    val money: Double = 0.0,
)

data class LevelInfo(val current_level: Int = 0)

data class QrGenerateData(
    val url: String = "",
    val qrcode_key: String = "",
)

data class QrPollData(
    val url: String = "",
    val refresh_token: String = "",
    val timestamp: Long = 0,
    val code: Int = 0,
    val message: String = "",
)

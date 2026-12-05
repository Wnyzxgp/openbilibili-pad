package com.openbili.pad.data.model

import com.google.gson.annotations.SerializedName

/** TV 端扫码登录：申请二维码 */
data class TvQrData(
    val url: String = "",
    @SerializedName("auth_code") val authCode: String = "",
)

/** TV 端扫码登录：轮询结果 */
data class TvPollData(
    val code: Int = 0,
    val message: String = "",
    @SerializedName("access_token") val accessToken: String = "",
    @SerializedName("refresh_token") val refreshToken: String = "",
    @SerializedName("mid") val mid: Long = 0,
)

/** 弹幕服务器端点 */
data class DanmuEndpoint(
    val host: String,
    val port: Int,
    val wssPort: Int,
    val token: String,
)

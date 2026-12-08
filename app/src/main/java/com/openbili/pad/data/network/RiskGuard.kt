package com.openbili.pad.data.network

import java.io.IOException

/**
 * 统一的接口风控检查：登录失效、请求过于频繁。
 *
 * 放在这里而不是 BiliRepository 的私有方法里，是为了让 RelationApi 等新仓库
 * 复用同一套冷却逻辑（R12-07 / 关系页风控要求）。
 */
internal fun guardRisk(client: BiliClient, code: Int) {
    if (code == -101) throw IOException("登录已失效，请重新扫码登录")
    if (code == -352 || code == -412) {
        client.coolDown(BiliClient.RISK_COOLDOWN_MS)
        throw RiskControlException("请求过于频繁，已自动暂停 30 秒，请稍后再试")
    }
}

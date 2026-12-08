package com.openbili.pad.data.prefs

import android.content.Context
import android.content.SharedPreferences

/**
 * App 授权相关偏好。
 *
 * [appAuthOptOut] 记录用户是否在设置里主动取消过 App 授权：为 true 时不再用网页
 * Cookie 自动换回 access_key，直到用户重新扫码授权（或重新登录后手动授权）。
 */
object AuthPrefs {

    private const val PREFS = "auth_prefs"
    private const val KEY_APP_AUTH_OPT_OUT = "app_auth_opt_out"

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    /** 用户主动取消 App 授权后为 true，默认 false */
    var appAuthOptOut: Boolean
        get() = prefs?.getBoolean(KEY_APP_AUTH_OPT_OUT, false) ?: false
        set(value) {
            prefs?.edit()?.putBoolean(KEY_APP_AUTH_OPT_OUT, value)?.apply()
        }
}

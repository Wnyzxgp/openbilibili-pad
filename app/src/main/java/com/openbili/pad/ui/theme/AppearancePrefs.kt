package com.openbili.pad.ui.theme

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 外观模式：跟随系统 / 浅色 / 深色，不锁定系统。 */
enum class AppearanceMode { SYSTEM, LIGHT, DARK }

object AppearancePrefs {

    private const val PREFS = "appearance_prefs"
    private const val KEY_MODE = "mode"

    private var prefs: SharedPreferences? = null

    private val _mode = MutableStateFlow(AppearanceMode.SYSTEM)
    val mode: StateFlow<AppearanceMode> = _mode.asStateFlow()

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _mode.value = runCatching {
                AppearanceMode.valueOf(prefs?.getString(KEY_MODE, null) ?: "")
            }.getOrDefault(AppearanceMode.SYSTEM)
        }
    }

    fun setMode(context: Context, mode: AppearanceMode) {
        init(context)
        _mode.value = mode
        prefs?.edit()?.putString(KEY_MODE, mode.name)?.apply()
    }

    fun resolveDark(mode: AppearanceMode, systemDark: Boolean): Boolean = when (mode) {
        AppearanceMode.SYSTEM -> systemDark
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
    }
}

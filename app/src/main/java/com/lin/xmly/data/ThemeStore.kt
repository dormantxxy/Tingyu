package com.lin.xmly.data

import android.content.Context

/** 外观模式：跟随系统 / 浅色 / 深色，本机持久化。 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

class ThemeStore(context: Context) {
    private val prefs = context.getSharedPreferences("xmly_theme", Context.MODE_PRIVATE)

    var mode: ThemeMode
        get() = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY, ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)
        set(value) = prefs.edit().putString(KEY, value.name).apply()

    private companion object { const val KEY = "theme_mode" }
}

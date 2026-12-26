package com.lin.xmly.data

import android.content.Context
import android.content.SharedPreferences

/** 登录 Cookie 只存本机。扫码登录为主，粘贴 Cookie 为备用。 */
class CookieStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("xmly_account", Context.MODE_PRIVATE)

    var cookie: String?
        get() = prefs.getString(KEY_COOKIE, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrBlank()) remove(KEY_COOKIE) else putString(KEY_COOKIE, normalize(value))
            }.apply()
        }

    val isLoggedIn: Boolean get() = cookie != null

    fun uid(): String? {
        val c = cookie ?: return null
        val m = Regex("""1&_token=(\d+)&""").find(c) ?: Regex("""(?:^|;\s*)uid=(\d+)""").find(c)
        return m?.groupValues?.get(1)
    }

    fun clear() = prefs.edit().clear().apply()

    companion object {
        private const val KEY_COOKIE = "cookie"

        /** 容忍用户粘贴整段请求头、换行或 `Cookie:` 前缀。 */
        fun normalize(raw: String): String {
            var text = raw.trim()
            text = text.replace(Regex("(?im)^cookie:\\s*"), "")
            // 如果粘贴了整段 headers，只取包含 token 的行；否则把换行拼成分号。
            val tokenLine = text.lines().firstOrNull { it.contains("1&_token=") }
            if (tokenLine != null) text = tokenLine
            return text.replace(Regex("\\s*\\n\\s*"), "; ")
                .replace(Regex(";{2,}"), ";")
                .trim().trim(';').trim()
        }

        fun looksValid(raw: String): Boolean {
            val c = normalize(raw)
            return c.contains("1&_token=") || Regex("""(?:^|;\s*)uid=\d+""").containsMatchIn(c)
        }
    }
}

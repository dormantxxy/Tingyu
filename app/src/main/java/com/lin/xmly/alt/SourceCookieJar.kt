package com.lin.xmly.alt

/** 沙箱 HTTP 的可选 Cookie 存储；备用音源匿名访问，默认不需要。 */
fun interface SourceCookieJar {
    fun get(url: String): String
    fun store(url: String, cookies: List<String>)
}

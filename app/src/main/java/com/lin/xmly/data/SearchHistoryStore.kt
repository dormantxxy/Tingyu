package com.lin.xmly.data

import android.content.Context
import org.json.JSONArray

/**
 * 搜索历史本机持久化：最近搜过的关键词，新的在前。
 * 只存用户在搜索框主动提交的词（点主播名跳转的搜索不记，
 * 那不是用户打的词，记了只会污染历史）。
 */
class SearchHistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("xmly_search_history", Context.MODE_PRIVATE)

    fun list(): List<String> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    normalize(arr.optString(i))?.let { add(it) }
                }
            }.distinctBy { it.lowercase() }.take(MAX)
        }.getOrDefault(emptyList())
    }

    /** 记录一次搜索并返回最新列表；重复词移到最前，不产生副本。 */
    fun record(keyword: String): List<String> {
        val term = normalize(keyword) ?: return list()
        val next = merge(list(), term)
        save(next)
        return next
    }

    fun remove(keyword: String): List<String> {
        val next = list().filterNot { it.equals(keyword, ignoreCase = true) }
        save(next)
        return next
    }

    fun clear(): List<String> {
        prefs.edit().remove(KEY).apply()
        return emptyList()
    }

    private fun save(items: List<String>) {
        val arr = JSONArray()
        items.take(MAX).forEach { arr.put(it) }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    companion object {
        const val MAX = 12
        private const val MAX_LENGTH = 50
        private const val KEY = "search_history_json"

        /** 去首尾空白、压连续空白、截断过长词；空白词不记。 */
        fun normalize(keyword: String): String? =
            keyword.trim().replace(Regex("\\s+"), " ")
                .take(MAX_LENGTH).trim().ifBlank { null }

        /** 新词置顶，同词（忽略大小写）旧记录去掉，总数封顶。 */
        fun merge(existing: List<String>, keyword: String): List<String> {
            val term = normalize(keyword) ?: return existing
            return (listOf(term) + existing.filterNot {
                it.equals(term, ignoreCase = true)
            }).take(MAX)
        }
    }
}

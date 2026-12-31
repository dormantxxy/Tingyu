package com.lin.xmly.alt

import android.content.Context
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/**
 * 备用音源解析器：把喜马拉雅的一集（专辑名 + 集序号）映射到第三方音频直链。
 *
 * 降级链：番茄畅听（fanqie_pro）→ 懒人听书（l）→ 返回 null，由调用方回落到喜马拉雅官方。
 * 番茄失败时自动切懒人；番茄成功一次后，后续集优先继续用番茄（避免每集都试错）。
 *
 * 匹配策略：专辑标题归一化后精确匹配 > 包含匹配且集数最多 > 搜索第一条。
 * 章节按 `order`（集序号）对齐；越界取最后一集兜底。
 */
class AltSourceResolver(private val context: Context) {

    private suspend fun getEngine(): AltSourceEngine = AltSourceEngine.get(context)

    /** 缓存每个源每本书的章节列表，避免每集都重新拉全量目录。 */
    private val chapterCache = mutableMapOf<Pair<String, String>, List<AltChapter>>()
    private val bookCache = mutableMapOf<Pair<String, String>, AltBook>()

    /** 上次成功的源：成功一次后后续集优先用它，减少无谓切换。 */
    @Volatile
    private var preferredSource: String = "fanqie_pro"

    suspend fun resolve(albumTitle: String?, order: Int): String? {
        if (albumTitle.isNullOrBlank() || order <= 0) return null
        val sources = listOf(preferredSource, "fanqie_pro", "l").distinct()
        for (sourceId in sources) {
            val url = runCatching { resolveFrom(sourceId, albumTitle, order) }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    android.util.Log.w("AltSource", "[$sourceId] 解析失败: ${e.message}")
                }
                .getOrNull()
            if (!url.isNullOrBlank()) {
                preferredSource = sourceId
                return url
            }
        }
        return null
    }

    private suspend fun resolveFrom(sourceId: String, albumTitle: String, order: Int): String? {
        val engine = getEngine()
        val cacheKey = sourceId to albumTitle
        val book = bookCache[cacheKey] ?: pickBook(engine, sourceId, albumTitle).also {
            if (it != null) bookCache[cacheKey] = it
        } ?: return null
        val chaptersKey = sourceId to book.id
        val chapters = chapterCache[chaptersKey] ?: invokeChapters(engine, sourceId, book.id).also {
            chapterCache[chaptersKey] = it
        }
        if (chapters.isEmpty()) return null
        val target = chapters.firstOrNull { it.order == order }
            ?: chapters.getOrNull(order - 1)
            ?: chapters.lastOrNull()
            ?: return null
        val audioParams = JSONObject()
            .put("bookId", book.id)
            .put("chapterId", target.id)
            .put("order", target.order)
        val raw = engine.invokeStage(sourceId, "audio", audioParams.toString())
        return parseAudio(raw)
    }

    private suspend fun pickBook(
        engine: AltSourceEngine,
        sourceId: String,
        albumTitle: String,
    ): AltBook? {
        val keyword = normalize(albumTitle)
        val params = JSONObject().put("keyword", keyword).put("page", 1).put("limit", 20)
        val raw = engine.invokeStage(sourceId, "search", params.toString())
        val books = parseBooks(raw)
        if (books.isEmpty()) return null
        val exact = books.firstOrNull { normalize(it.title) == keyword }
        if (exact != null) return exact
        val contained = books
            .filter { normalize(it.title).contains(keyword) || keyword.contains(normalize(it.title)) }
            .maxByOrNull { it.count }
        return contained ?: books.first()
    }

    private suspend fun invokeChapters(
        engine: AltSourceEngine,
        sourceId: String,
        bookId: String,
    ): List<AltChapter> {
        val params = JSONObject().put("bookId", bookId).put("page", 1).put("size", 0)
        return parseChapters(engine.invokeStage(sourceId, "chapters", params.toString()))
    }

    private fun normalize(s: String): String {
        val noBracket = s.replace(Regex("[（(【\\[].*?[）)】\\]]"), "")
        return noBracket.replace(Regex("[^\\u4e00-\\u9fa5a-zA-Z0-9]"), "").lowercase()
    }

    private fun parseBooks(raw: String): List<AltBook> {
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank()) continue
                add(
                    AltBook(
                        id = id,
                        title = o.optString("bookTitle"),
                        anchor = o.optString("bookAnchor"),
                        image = o.optString("bookImage"),
                        desc = o.optString("bookDesc"),
                        count = o.optString("count").toIntOrNull()
                            ?: o.optString("count").toDoubleOrNull()?.toInt() ?: 0,
                    )
                )
            }
        }
    }

    private fun parseChapters(raw: String): List<AltChapter> {
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("chapter_id")
                if (id.isBlank()) continue
                add(
                    AltChapter(
                        id = id,
                        title = o.optString("title"),
                        order = o.optInt("order", i + 1),
                        durationSec = o.optInt("duration", 0),
                    )
                )
            }
        }
    }

    private fun parseAudio(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) {
            val o = JSONObject(trimmed)
            return o.optString("url").takeIf { it.startsWith("http") }
                ?: throw IllegalStateException("未返回音频地址: ${trimmed.take(120)}")
        }
        val s = if (trimmed.startsWith("\"")) {
            JSONArray("[$trimmed]").optString(0)
        } else trimmed
        if (!s.startsWith("http")) throw IllegalStateException("未返回音频地址")
        return s
    }

    fun clearCache() {
        chapterCache.clear()
        bookCache.clear()
        preferredSource = "fanqie_pro"
    }
}

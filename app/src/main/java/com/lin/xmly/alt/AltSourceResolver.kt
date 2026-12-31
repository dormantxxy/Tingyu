package com.lin.xmly.alt

import android.content.Context
import kotlinx.coroutines.CancellationException

/**
 * 备用音源解析器：把喜马拉雅的一集（专辑名 + 集序号）映射到番茄畅听的音频直链。
 *
 * 匹配策略（越靠前越可信）：
 * 1. 用专辑标题搜番茄，书名归一化后完全相同的取第一条；
 * 2. 没有完全相同的，取标题包含关系且集数最多的一本；
 * 3. 都没有就直接用搜索第一条（番茄搜索本身按相关性排）。
 *
 * 章节对齐按 `order`（集序号）：喜马拉雅第 N 集 ↔ 番茄第 N 集。
 * 番茄集数与喜马拉雅不一致时越界取最后一集兜底。
 */
class AltSourceResolver(private val context: Context) {

    private suspend fun getEngine(): AltSourceEngine = AltSourceEngine.get(context)

    /** 解析结果缓存：同一本书的章节列表只拉一次。 */
    private val chapterCache = mutableMapOf<String, List<AltChapter>>()
    private val bookCache = mutableMapOf<String, AltBook>()

    /**
     * 解析一集的播放地址。
     * @param albumTitle 喜马拉雅专辑标题（用来搜同名书）
     * @param order 集序号（从 1 开始）
     * @return 音频直链，失败返回 null
     */
    suspend fun resolve(albumTitle: String?, order: Int): String? {
        if (albumTitle.isNullOrBlank() || order <= 0) return null
        return try {
            val engine = getEngine()
            val book = bookCache[albumTitle] ?: pickBook(engine, albumTitle).also {
                if (it != null) bookCache[albumTitle] = it
            } ?: return null
            val chapters = chapterCache[book.id] ?: engine.chapters(book.id).also {
                chapterCache[book.id] = it
            }
            if (chapters.isEmpty()) return null
            val target = chapters.firstOrNull { it.order == order }
                ?: chapters.getOrNull(order - 1)
                ?: chapters.lastOrNull()
                ?: return null
            engine.audio(book.id, target.id, target.order)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("AltSource", "解析失败: ${e.message}")
            null
        }
    }

    /** 搜同名书：先精确匹配，再包含匹配，最后退回第一条。 */
    private suspend fun pickBook(engine: AltSourceEngine, albumTitle: String): AltBook? {
        val keyword = normalize(albumTitle)
        val books = engine.search(keyword, page = 1, limit = 20)
        if (books.isEmpty()) return null
        val exact = books.firstOrNull { normalize(it.title) == keyword }
        if (exact != null) return exact
        val contained = books
            .filter { normalize(it.title).contains(keyword) || keyword.contains(normalize(it.title)) }
            .maxByOrNull { it.count }
        return contained ?: books.first()
    }

    /** 归一化：去掉括号里的补充说明与标点，只留汉字数字字母。 */
    private fun normalize(s: String): String {
        val noBracket = s.replace(Regex("[（(【\\[].*?[）)】\\]]"), "")
        return noBracket.replace(Regex("[^\\u4e00-\\u9fa5a-zA-Z0-9]"), "").lowercase()
    }

    fun clearCache() {
        chapterCache.clear()
        bookCache.clear()
    }
}

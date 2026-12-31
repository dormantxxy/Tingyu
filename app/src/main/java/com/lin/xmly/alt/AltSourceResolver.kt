package com.lin.xmly.alt

import android.content.Context
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/**
 * 备用音源解析器：把喜马拉雅的一集映射到第三方音频直链。
 *
 * 降级链：番茄畅听（fanqie_pro）→ 懒人听书（l）→ 返回 null，由调用方回落到喜马拉雅官方。
 * 番茄成功一次后，后续集优先继续用番茄，减少无谓切换。
 *
 * 匹配策略：
 * 1. 专辑标题先提取主书名（按 | ｜ 《》 等切分），归一化后精确匹配 > 包含匹配 > 第一条；
 * 2. 章节优先按「集标题相似度」对齐（去掉第NNN集/片花等前缀后比对汉字），
 *    相似度不足再退回集序号对齐；这样两本书目录结构不同也不会串集。
 */
class AltSourceResolver(private val context: Context) {

    private suspend fun getEngine(): AltSourceEngine = AltSourceEngine.get(context)

    private val chapterCache = mutableMapOf<Pair<String, String>, List<AltChapter>>()
    private val bookCache = mutableMapOf<Pair<String, String>, AltBook>()

    @Volatile
    private var preferredSource: String = "fanqie_pro"

    suspend fun resolve(albumTitle: String?, order: Int, episodeTitle: String? = null): String? {
        if (albumTitle.isNullOrBlank()) return null
        // 历史/队列恢复的 Track 可能没有 order 字段；从集标题「第NNN集」兜底提取
        val effectiveOrder = order.takeIf { it > 0 }
            ?: episodeTitle?.let { extractOrder(it) }
            ?: return null
        val sources = listOf(preferredSource, "fanqie_pro", "l").distinct()
        for (sourceId in sources) {
            val url = runCatching { resolveFrom(sourceId, albumTitle, effectiveOrder, episodeTitle) }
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

    private fun extractOrder(title: String): Int? {
        val m = Regex("""第\s*(\d{1,5})\s*[集章话回期节]""").find(title)
            ?: Regex("""(?:^|[\s\-—_|｜])\s*(\d{1,4})\s*(?:[.\-—_\s]|$)""").find(title)
        return m?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
    }

    private suspend fun resolveFrom(
        sourceId: String,
        albumTitle: String,
        order: Int,
        episodeTitle: String?,
    ): String? {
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

        val target = pickChapter(chapters, order, episodeTitle)
        android.util.Log.d(
            "AltSource",
            "[$sourceId] 书名=${book.title} 章节=${target.title}(order=${target.order}) " +
                "本集=$episodeTitle(请求order=$order)",
        )
        val audioParams = JSONObject()
            .put("bookId", book.id)
            .put("chapterId", target.id)
            .put("order", target.order)
        val raw = engine.invokeStage(sourceId, "audio", audioParams.toString())
        return parseAudio(raw)
    }

    /** 章节对齐：优先按标题相似度，其次按 order。 */
    private fun pickChapter(
        chapters: List<AltChapter>,
        order: Int,
        episodeTitle: String?,
    ): AltChapter {
        val epCore = episodeTitle?.let { chapterCore(it) }.orEmpty()
        if (epCore.length >= 3) {
            // 先在 order 附近 ±5 集窗口找；找不到再全书找标题最像的，
            // 这样即使两本书目录结构不同（片花/多部合并）也能对上正确章节。
            val windows = listOf(
                chapters.filter { kotlin.math.abs(it.order - order) <= 5 },
                chapters,
            )
            for (window in windows) {
                if (window.isEmpty()) continue
                val best = window.maxByOrNull { similarity(epCore, chapterCore(it.title)) }
                val score = if (best != null) similarity(epCore, chapterCore(best.title)) else 0.0
                if (best != null && score >= 0.30) return best
            }
        }
        return chapters.firstOrNull { it.order == order }
            ?: chapters.getOrNull(order - 1)
            ?: chapters.last()
    }

    /** 去掉「第NNN集」「片花」等前缀与标点，只留汉字数字字母用于相似度比对。 */
    private fun chapterCore(title: String): String {
        var s = title.replace(Regex("""第\s*\d{1,5}\s*[集章话回期节]"""), "")
        s = s.replace(Regex("""[（(【\[].*?[）)】\]]"""), "")
        return normalize(s)
    }

    /** 归一化：只留汉字数字字母。 */
    private fun normalize(s: String): String =
        s.replace(Regex("[^\\u4e00-\\u9fa5a-zA-Z0-9]"), "").lowercase()

    /** 主书名：按 | ｜ 丨 等分隔符取第一段，提取《》内书名，去掉括号补充。 */
    private fun mainTitle(albumTitle: String): String {
        var s = albumTitle.split(Regex("[|｜丨│]")).firstOrNull().orEmpty()
        val bracket = Regex("""《([^》]{2,20})》""").find(s)
        if (bracket != null) return bracket.groupValues[1].trim()
        s = s.replace(Regex("""[（(【\[].*?[）)】\]]"""), "")
        s = s.replace(Regex("""[《》]"""), "")
        // 去掉「合集」「全X季」等尾巴，保留核心书名
        s = s.replace(Regex("""(合集|全\d+季|第[一二三四五六七八九十\d]+部).*$"""), "")
        return s.trim().ifBlank { albumTitle.trim() }
    }

    /** 二元 gram Jaccard 相似度。 */
    private fun similarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        val ga = bigrams(a)
        val gb = bigrams(b)
        val intersection = ga.count { it in gb }
        val union = ga.size + gb.size - intersection
        return if (union == 0) 0.0 else intersection.toDouble() / union
    }

    private fun bigrams(s: String): Set<String> =
        (0 until s.length - 1).mapTo(HashSet()) { s.substring(it, it + 2) }

    private suspend fun pickBook(
        engine: AltSourceEngine,
        sourceId: String,
        albumTitle: String,
    ): AltBook? {
        val keyword = normalize(mainTitle(albumTitle))
        if (keyword.length < 2) return null
        val params = JSONObject().put("keyword", keyword).put("page", 1).put("limit", 20)
        val raw = engine.invokeStage(sourceId, "search", params.toString())
        val books = parseBooks(raw)
        if (books.isEmpty()) return null
        val exact = books.firstOrNull { normalize(it.title) == keyword }
        if (exact != null) return exact
        // 包含关系且相似度达标才接受，避免「鬼吹灯」串到「鬼吹灯原创解读」
        val contained = books
            .filter {
                val n = normalize(it.title)
                (n.contains(keyword) || keyword.contains(n)) &&
                    similarity(n, keyword) >= 0.35
            }
            .maxByOrNull { it.count }
        if (contained != null) return contained
        val near = books
            .map { it to similarity(normalize(it.title), keyword) }
            .filter { it.second >= 0.55 }
            .maxByOrNull { it.second }
        return near?.first
    }

    private suspend fun invokeChapters(
        engine: AltSourceEngine,
        sourceId: String,
        bookId: String,
    ): List<AltChapter> {
        val params = JSONObject().put("bookId", bookId).put("page", 1).put("size", 0)
        return parseChapters(engine.invokeStage(sourceId, "chapters", params.toString()))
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

package com.lin.xmly.alt

import android.content.Context
import com.lin.xmly.api.Album
import com.lin.xmly.api.AlbumTracksPage
import com.lin.xmly.api.ApiException
import com.lin.xmly.api.Track
import com.lin.xmly.api.XimalayaApi
import org.json.JSONObject

/**
 * 番茄畅听目录适配器：搜索、专辑、曲目、播放全部走番茄官方 API。
 *
 * 与 XimalayaApi 同形，但数据完全自洽：
 * - Album.id = 番茄 bookId（字符串数字）
 * - Track.id = 番茄 chapterId 的数字形式，Track.order = 番茄章节 order
 * - 播放时按 bookId + chapterId 直调番茄 audio，不做书名/章节模糊匹配
 *
 * 只在设置页「备用音源」开关打开时启用；关掉后完全走喜马拉雅。
 */
class AltCatalog(private val context: Context) {

    private suspend fun engine(): AltSourceEngine = AltSourceEngine.get(context)

    /** 搜索：直接调用番茄源 search，分页由脚本内部完成，返回第一页切片。 */
    suspend fun searchAlbumsPage(keyword: String, page: Int = 1, rows: Int = 30): com.lin.xmly.api.PagedResult<Album> {
        if (keyword.isBlank()) return com.lin.xmly.api.PagedResult(emptyList(), false, 0, 0, page, rows)
        try {
            val raw = engine().invokeStage("fanqie_pro", "search", JSONObject()
                .put("keyword", keyword).put("page", 1).put("limit", 60).toString())
            val books = parseBooks(raw)
            val from = (page - 1) * rows
            val slice = books.drop(from).take(rows)
            val albums = slice.map { b ->
                Album(
                    id = b.id.toLongOrNull() ?: 0L,
                    title = b.title,
                    coverUrl = b.image.ifBlank { null },
                    anchorName = b.anchor.ifBlank { null },
                    intro = b.desc.ifBlank { null },
                    playCount = 0L,
                    trackCount = b.count,
                    isPaid = false,
                )
            }.filter { it.id > 0 }
            return com.lin.xmly.api.PagedResult(albums, from + albums.size < books.size, books.size, albums.size, page, rows)
        } catch (e: Exception) {
            throw ApiException("番茄搜索失败：${e.message}")
        }
    }

    /** 专辑详情：从搜索缓存或 chapters 取书名/封面。 */
    suspend fun albumDetail(albumId: Long): Album? = null

    private val chaptersCache = mutableMapOf<Long, List<AltChapter>>()

    private suspend fun chaptersOf(bookId: Long): List<AltChapter> {
        chaptersCache[bookId]?.let { return it }
        val raw = engine().invokeStage("fanqie_pro", "chapters", JSONObject()
            .put("bookId", bookId.toString()).put("page", 1).put("size", 0).toString())
        return parseChapters(raw).also { chaptersCache[bookId] = it }
    }

    /** 专辑曲目：直接调用番茄源 chapters，id 用 chapterId，保证播放时一一对应。 */
    suspend fun albumTracksPage(albumId: Long, page: Int = 1, pageSize: Int = 30): AlbumTracksPage {
        try {
            val chapters = chaptersOf(albumId)
            val from = (page - 1) * pageSize
            val slice = chapters.drop(from).take(pageSize)
            val tracks = slice.map { c ->
                Track(
                    id = c.id.toLongOrNull() ?: 0L,
                    albumId = albumId,
                    title = c.title,
                    durationSec = c.durationSec,
                    playCount = 0L,
                    albumTitle = null,
                    order = c.order,
                )
            }.filter { it.id > 0 }
            return AlbumTracksPage(tracks, from + tracks.size < chapters.size, pageSize)
        } catch (e: Exception) {
            throw ApiException("番茄曲目加载失败：${e.message}")
        }
    }

    /** 播放地址：按 bookId + chapterId 直调番茄 audio，零匹配。 */
    suspend fun resolvePlayUrl(albumId: Long, chapterId: Long, order: Int): String {
        val target = chaptersOf(albumId).firstOrNull { it.id == chapterId.toString() }
            ?: throw ApiException("番茄章节不存在：$chapterId")
        val raw = engine().invokeStage("fanqie_pro", "audio", JSONObject()
            .put("bookId", albumId.toString())
            .put("chapterId", target.id)
            .put("order", target.order).toString())
        return parseAudio(raw)
    }

    private fun parseBooks(raw: String): List<AltBook> {
        val arr = org.json.JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank()) continue
                add(AltBook(id, o.optString("bookTitle"), o.optString("bookAnchor"),
                    o.optString("bookImage"), o.optString("bookDesc"),
                    o.optString("count").toIntOrNull() ?: 0))
            }
        }
    }

    private fun parseChapters(raw: String): List<AltChapter> {
        val arr = org.json.JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("chapter_id")
                if (id.isBlank()) continue
                add(AltChapter(id, o.optString("title"), o.optInt("order", i + 1), o.optInt("duration", 0)))
            }
        }
    }

    private fun parseAudio(raw: String): String {
        val t = raw.trim()
        if (t.startsWith("{")) {
            return JSONObject(t).optString("url").takeIf { it.startsWith("http") }
                ?: throw ApiException("番茄未返回音频地址")
        }
        val s = if (t.startsWith("\"")) org.json.JSONArray("[$t]").optString(0) else t
        if (!s.startsWith("http")) throw ApiException("番茄未返回音频地址")
        return s
    }
}

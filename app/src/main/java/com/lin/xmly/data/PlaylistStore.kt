package com.lin.xmly.data

import android.content.Context
import com.lin.xmly.api.Track
import org.json.JSONArray
import org.json.JSONObject

/** 播放列表里的一集：曲目自带专辑名/封面，跨专辑连播时标题封面跟着切。 */
data class PlaylistItem(
    val track: Track,
    val addedAtMs: Long,
)

/** 本机自建播放列表（官方无公开的列表同步接口，只存这台手机）。 */
data class Playlist(
    val id: Long,
    val name: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val items: List<PlaylistItem> = emptyList(),
) {
    val totalDurationSec: Int get() = items.sumOf { it.track.durationSec.coerceAtLeast(0) }
}

/**
 * 播放列表本机存储：多列表、加集去重、上下移排序、重命名/删除。
 * 只存曲目元信息，播放地址点播时现解析（地址会过期，不能存）。
 */
class PlaylistStore(context: Context) {
    private val prefs = context.getSharedPreferences("xmly_playlists", Context.MODE_PRIVATE)

    fun list(): List<Playlist> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return decodePlaylists(raw)
    }

    fun create(name: String): Playlist? {
        val current = list()
        if (current.size >= MAX_PLAYLISTS) return null
        val now = System.currentTimeMillis()
        val playlist = Playlist(
            id = now.coerceAtLeast((current.maxOfOrNull { it.id } ?: 0L) + 1),
            name = cleanName(name, current.size + 1),
            createdAtMs = now,
            updatedAtMs = now,
        )
        save(current + playlist)
        return playlist
    }

    fun rename(playlistId: Long, name: String): Boolean {
        val cleaned = name.trim().take(MAX_NAME_LENGTH)
        if (cleaned.isBlank()) return false
        return mutate(playlistId) { it.copy(name = cleaned) }
    }

    fun delete(playlistId: Long): Boolean {
        val current = list()
        if (current.none { it.id == playlistId }) return false
        save(current.filterNot { it.id == playlistId })
        return true
    }

    /**
     * 加一集到列表。albumTitle/cover 是入口页的专辑信息，曲目自身
     * 缺失时补上，跨专辑播放时播放页/通知才不会串专辑名和封面。
     * 返回 false = 已在列表里（去重，不重复加）或列表不存在/已满。
     */
    fun addTrack(
        playlistId: Long,
        track: Track,
        albumTitle: String? = null,
        coverUrl: String? = null,
    ): Boolean {
        if (track.id <= 0) return false
        val enriched = track.copy(
            playUrl = null,
            coverUrl = track.coverUrl?.takeIf { it.isNotBlank() } ?: coverUrl,
            albumTitle = track.albumTitle?.takeIf { it.isNotBlank() }
                ?: albumTitle?.takeIf { it.isNotBlank() },
        )
        var added = false
        val ok = mutate(playlistId) { playlist ->
            if (playlist.items.any { it.track.id == track.id } ||
                playlist.items.size >= MAX_ITEMS
            ) {
                playlist
            } else {
                added = true
                playlist.copy(
                    items = playlist.items + PlaylistItem(enriched, System.currentTimeMillis()),
                )
            }
        }
        return ok && added
    }

    fun removeTrack(playlistId: Long, trackId: Long): Boolean {
        var removed = false
        val ok = mutate(playlistId) { playlist ->
            val next = playlist.items.filterNot { it.track.id == trackId }
            removed = next.size != playlist.items.size
            playlist.copy(items = next)
        }
        return ok && removed
    }

    /** 上移/下移一集（delta = -1 / +1），到头到尾返回 false 不动。 */
    fun moveTrack(playlistId: Long, trackId: Long, delta: Int): Boolean {
        if (delta == 0) return false
        var moved = false
        val ok = mutate(playlistId) { playlist ->
            val index = playlist.items.indexOfFirst { it.track.id == trackId }
            val target = index + delta
            if (index < 0 || target !in playlist.items.indices) {
                playlist
            } else {
                moved = true
                val items = playlist.items.toMutableList()
                val item = items.removeAt(index)
                items.add(target, item)
                playlist.copy(items = items)
            }
        }
        return ok && moved
    }

    fun contains(playlistId: Long, trackId: Long): Boolean =
        list().firstOrNull { it.id == playlistId }
            ?.items?.any { it.track.id == trackId } == true

    fun clear() = prefs.edit().remove(KEY).apply()

    private fun mutate(playlistId: Long, change: (Playlist) -> Playlist): Boolean {
        val current = list()
        if (current.none { it.id == playlistId }) return false
        val now = System.currentTimeMillis()
        save(current.map {
            if (it.id == playlistId) change(it).copy(updatedAtMs = now) else it
        })
        return true
    }

    private fun save(playlists: List<Playlist>) {
        prefs.edit().putString(KEY, encodePlaylists(playlists)).apply()
    }

    private companion object {
        const val KEY = "playlists_json"
        const val MAX_PLAYLISTS = 50
        const val MAX_ITEMS = 1000
        const val MAX_NAME_LENGTH = 30
    }
}

private fun cleanName(name: String, fallbackIndex: Int): String =
    name.trim().take(30).ifBlank { "我的播放列表 $fallbackIndex" }

internal fun encodePlaylists(playlists: List<Playlist>): String {
    val arr = JSONArray()
    playlists.forEach { playlist ->
        val items = JSONArray()
        playlist.items.forEach { item ->
            val t = item.track
            items.put(
                JSONObject()
                    .put("trackId", t.id)
                    .put("albumId", t.albumId)
                    .put("title", t.title)
                    .put("durationSec", t.durationSec)
                    .put("playCount", t.playCount)
                    .put("isPaid", t.isPaid)
                    .put("coverUrl", t.coverUrl ?: "")
                    .put("albumTitle", t.albumTitle ?: "")
                    .put("anchorName", t.anchorName ?: "")
                    .put("addedAtMs", item.addedAtMs)
            )
        }
        arr.put(
            JSONObject()
                .put("id", playlist.id)
                .put("name", playlist.name)
                .put("createdAtMs", playlist.createdAtMs)
                .put("updatedAtMs", playlist.updatedAtMs)
                .put("items", items)
        )
    }
    return arr.toString()
}

internal fun decodePlaylists(raw: String): List<Playlist> = runCatching {
    val arr = JSONArray(raw)
    buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optLong("id")
            if (id <= 0) continue
            val itemsArr = o.optJSONArray("items") ?: JSONArray()
            val items = buildList {
                for (j in 0 until itemsArr.length()) {
                    val io = itemsArr.optJSONObject(j) ?: continue
                    val trackId = io.optLong("trackId")
                    val title = io.optString("title")
                    if (trackId <= 0 || title.isBlank()) continue
                    add(
                        PlaylistItem(
                            track = Track(
                                id = trackId,
                                albumId = io.optLong("albumId"),
                                title = title,
                                durationSec = io.optInt("durationSec"),
                                playCount = io.optLong("playCount"),
                                isPaid = io.optBoolean("isPaid", false),
                                coverUrl = io.optString("coverUrl").ifBlank { null },
                                albumTitle = io.optString("albumTitle").ifBlank { null },
                                anchorName = io.optString("anchorName").ifBlank { null },
                            ),
                            addedAtMs = io.optLong("addedAtMs"),
                        )
                    )
                }
            }.distinctBy { it.track.id }
            add(
                Playlist(
                    id = id,
                    name = o.optString("name").ifBlank { "我的播放列表" },
                    createdAtMs = o.optLong("createdAtMs"),
                    updatedAtMs = o.optLong("updatedAtMs"),
                    items = items,
                )
            )
        }
    }.distinctBy { it.id }
}.getOrDefault(emptyList())

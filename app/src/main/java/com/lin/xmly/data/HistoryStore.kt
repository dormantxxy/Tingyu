package com.lin.xmly.data

import android.content.Context
import com.lin.xmly.api.CloudHistoryItem
import com.lin.xmly.api.Track
import org.json.JSONArray
import org.json.JSONObject

data class HistoryItem(
    val track: Track,
    val albumTitle: String,
    val coverUrl: String?,
    val positionMs: Long,
    val updatedAtMs: Long,
)

/**
 * 本机收听历史与断点。账号云端历史另走 XimalayaApi.myCloudHistory 只读同步，
 * 点云端记录播放时把云端断点种进这里续播。
 */
class HistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("xmly_history", Context.MODE_PRIVATE)

    @Synchronized
    fun list(): List<HistoryItem> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        HistoryItem(
                            track = Track(
                                id = o.optLong("trackId"),
                                albumId = o.optLong("albumId"),
                                title = o.optString("title"),
                                durationSec = o.optInt("durationSec"),
                                playCount = 0,
                                coverUrl = o.optString("coverUrl").ifBlank { null },
                                albumTitle = o.optString("albumTitle").ifBlank { null },
                            ),
                            albumTitle = o.optString("albumTitle"),
                            coverUrl = o.optString("coverUrl").ifBlank { null },
                            positionMs = o.optLong("positionMs"),
                            updatedAtMs = o.optLong("updatedAtMs"),
                        )
                    )
                }
            }.filter { it.track.id > 0 }
        }.getOrDefault(emptyList())
    }

    fun record(track: Track, albumTitle: String, coverUrl: String?, positionMs: Long = 0) =
        synchronized(LOCK) { recordLocked(track, albumTitle, coverUrl, positionMs) }

    private fun recordLocked(track: Track, albumTitle: String, coverUrl: String?, positionMs: Long = 0) {
        val existing = list().firstOrNull { it.track.id == track.id }
        val item = HistoryItem(
            track = track,
            albumTitle = albumTitle.ifBlank { track.albumTitle.orEmpty() },
            coverUrl = coverUrl ?: track.coverUrl,
            positionMs = if (positionMs > 0) positionMs else existing?.positionMs ?: 0,
            updatedAtMs = System.currentTimeMillis(),
        )
        save(listOf(item) + list().filterNot { it.track.id == track.id })
    }

    /**
     * 云端断点种入本机：同一集本机已经听得更远时不回退。
     * 云端记录可能比本机旧（官方 App 上次同步前的位置），直接覆盖会
     * 让继续收听倒退；取两者较远者，贴近结尾仍由 positionFor 归零。
     */
    fun recordCloud(track: Track, albumTitle: String, coverUrl: String?, positionMs: Long) =
        synchronized(LOCK) { recordCloudLocked(track, albumTitle, coverUrl, positionMs) }

    private fun recordCloudLocked(track: Track, albumTitle: String, coverUrl: String?, positionMs: Long) {
        val existing = list().firstOrNull { it.track.id == track.id }
        val merged = maxOf(positionMs, existing?.positionMs ?: 0)
        recordLocked(track, albumTitle, coverUrl, merged)
    }

    fun updatePosition(trackId: Long, positionMs: Long, durable: Boolean = false) =
        synchronized(LOCK) { updatePositionLocked(trackId, positionMs, durable) }

    private fun updatePositionLocked(trackId: Long, positionMs: Long, durable: Boolean = false) {
        if (positionMs < 0) return
        val items = list()
        if (items.none { it.track.id == trackId }) return
        // 显式拖回 0 / 重播开头也要落盘，旧版 <=0 直接返回会续播旧断点。
        save(items.map {
            if (it.track.id == trackId) it.copy(
                positionMs = positionMs,
                updatedAtMs = System.currentTimeMillis(),
            ) else it
        }, durable = durable)
    }

    @Synchronized
    fun positionFor(trackId: Long): Long {
        val item = list().firstOrNull { it.track.id == trackId } ?: return 0
        val durationMs = item.track.durationSec * 1000L
        // 已听完/贴近结尾的断点不再续播，否则点开就跳下一集。
        if (durationMs > 0 && item.positionMs >= durationMs - 10_000) return 0
        return item.positionMs
    }

    fun clear() = synchronized(LOCK) { prefs.edit().remove(KEY).apply() }

    /**
     * 云端历史同步成功后合并进本机断点：更新后/重开 App 时即使云端
     * 还没拉回来、或从专辑页直接点这一集，也能按云端断点续播，
     * 不再只在点「继续收听」卡片时才种入。同集取较远断点不倒退；
     * 本机显式拖回 0 且比云端记录新时尊重本机（重听意图）。
     */
    fun mergeCloud(items: List<CloudHistoryItem>) = synchronized(LOCK) { mergeCloudLocked(items) }

    private fun mergeCloudLocked(items: List<CloudHistoryItem>) {
        if (items.isEmpty()) return
        val merged = list().associateBy { it.track.id }.toMutableMap()
        for (cloud in items) {
            val local = merged[cloud.track.id]
            val cloudPos = cloud.breakSecond * 1000L
            val position = when {
                local == null -> cloudPos
                local.positionMs == 0L && local.updatedAtMs > cloud.startedAtMs -> 0L
                else -> maxOf(local.positionMs, cloudPos)
            }
            merged[cloud.track.id] = HistoryItem(
                track = cloud.track,
                albumTitle = cloud.albumTitle.ifBlank { local?.albumTitle.orEmpty() },
                coverUrl = cloud.coverUrl ?: local?.coverUrl,
                positionMs = position,
                updatedAtMs = maxOf(local?.updatedAtMs ?: 0L, cloud.startedAtMs),
            )
        }
        save(merged.values.sortedByDescending { it.updatedAtMs })
    }

    /** 云端历史本机缓存：更新/重开后先显示上次同步结果，不等网络。 */
    fun saveCloudHistory(items: List<CloudHistoryItem>) =
        synchronized(LOCK) { saveCloudHistoryLocked(items) }

    private fun saveCloudHistoryLocked(items: List<CloudHistoryItem>) {
        val arr = JSONArray()
        items.take(90).forEach { item ->
            arr.put(
                JSONObject()
                    .put("trackId", item.track.id)
                    .put("albumId", item.track.albumId)
                    .put("title", item.track.title)
                    .put("durationSec", item.track.durationSec)
                    .put("isPaid", item.track.isPaid)
                    .put("albumTitle", item.albumTitle)
                    .put("coverUrl", item.coverUrl ?: "")
                    .put("breakSecond", item.breakSecond)
                    .put("startedAtMs", item.startedAtMs)
                    .put("group", item.group)
            )
        }
        prefs.edit().putString(CLOUD_KEY, arr.toString()).apply()
    }

    @Synchronized
    fun cloudHistoryCache(): List<CloudHistoryItem> {
        val raw = prefs.getString(CLOUD_KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val albumTitle = o.optString("albumTitle")
                    val cover = o.optString("coverUrl").ifBlank { null }
                    add(
                        CloudHistoryItem(
                            track = Track(
                                id = o.optLong("trackId"),
                                albumId = o.optLong("albumId"),
                                title = o.optString("title"),
                                durationSec = o.optInt("durationSec"),
                                playCount = 0,
                                isPaid = o.optBoolean("isPaid", false),
                                coverUrl = cover,
                                albumTitle = albumTitle.ifBlank { null },
                            ),
                            albumTitle = albumTitle,
                            coverUrl = cover,
                            breakSecond = o.optInt("breakSecond").coerceAtLeast(0),
                            startedAtMs = o.optLong("startedAtMs"),
                            group = o.optString("group").ifBlank { "更早" },
                        )
                    )
                }
            }.filter { it.track.id > 0 }
        }.getOrDefault(emptyList())
    }

    fun clearCloudHistory() = synchronized(LOCK) { prefs.edit().remove(CLOUD_KEY).apply() }

    private fun save(items: List<HistoryItem>, durable: Boolean = false) {
        val arr = JSONArray()
        items.take(100).forEach { item ->
            arr.put(
                JSONObject()
                    .put("trackId", item.track.id)
                    .put("albumId", item.track.albumId)
                    .put("title", item.track.title)
                    .put("durationSec", item.track.durationSec)
                    .put("albumTitle", item.albumTitle)
                    .put("coverUrl", item.coverUrl ?: "")
                    .put("positionMs", item.positionMs)
                    .put("updatedAtMs", item.updatedAtMs)
            )
        }
        val edit = prefs.edit().putString(KEY, arr.toString())
        // 暂停/切集/服务销毁时同步落盘：覆盖更新会杀进程，
        // 只 apply 的异步写可能还没刷到磁盘就被杀，断点回退。
        if (durable) edit.commit() else edit.apply()
    }

    private companion object {
        const val KEY = "history_json"
        const val CLOUD_KEY = "cloud_history_json"
        // Activity 与 PlaybackService 各持一个 HistoryStore 实例，
        // 读-改-写必须跨实例互斥，否则后台存进度会盖掉界面刚写的断点。
        private val LOCK = Any()
    }
}

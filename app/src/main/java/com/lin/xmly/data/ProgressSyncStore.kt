package com.lin.xmly.data

import android.content.Context
import com.lin.xmly.api.Track
import org.json.JSONArray
import org.json.JSONObject

/**
 * 一条待回写到喜马拉雅云端历史的播放进度。
 *
 * 只保存回写所需的最小字段，不保存 Cookie、播放地址或账号信息。
 * 同一集只保留最新一条，旧位置没有回写价值。
 */
data class PendingCloudProgress(
    val trackId: Long,
    val albumId: Long,
    val title: String,
    val albumTitle: String,
    val coverUrl: String?,
    val durationSec: Int,
    val positionMs: Long,
    val updatedAtMs: Long,
    val attempts: Int = 0,
    val nextRetryAtMs: Long = 0L,
) {
    fun toTrack(): Track = Track(
        id = trackId,
        albumId = albumId,
        title = title,
        durationSec = durationSec,
        playCount = 0,
        coverUrl = coverUrl,
        albumTitle = albumTitle.ifBlank { null },
    )
}

/** 设置页展示用的回写状态。 */
data class CloudProgressSyncStatus(
    val pendingCount: Int = 0,
    val lastSuccessAtMs: Long = 0L,
    val lastError: String? = null,
    val unsupportedUntilMs: Long = 0L,
)

/**
 * 进度回写待同步队列与状态（本机持久化）。
 *
 * 开关默认开（SettingsStore.cloudProgressWritebackEnabled）：关时
 * 调用方不入队、不发请求。打开后播放进度先落到这里再异步回写，
 * 进程被杀、断网、接口失败都不丢；成功才删除。接口明确不支持
 * （404/405）时记录冷却期，避免每 5 秒拿已知失败的请求打平台。
 */
class ProgressSyncStore(context: Context) {
    private val prefs =
        context.getSharedPreferences("xmly_progress_sync", Context.MODE_PRIVATE)

    @Synchronized
    fun enqueue(
        track: Track,
        albumTitle: String,
        coverUrl: String?,
        positionMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (track.id <= 0 || positionMs < 0) return false
        val item = PendingCloudProgress(
            trackId = track.id,
            albumId = track.albumId,
            title = track.title,
            albumTitle = albumTitle.ifBlank { track.albumTitle.orEmpty() },
            coverUrl = coverUrl ?: track.coverUrl,
            durationSec = track.durationSec,
            positionMs = positionMs,
            updatedAtMs = nowMs,
        )
        val merged = mergePending(pending(), item)
        savePending(merged)
        return true
    }

    @Synchronized
    fun pending(): List<PendingCloudProgress> {
        val raw = runCatching { prefs.getString(KEY_PENDING, null) }.getOrNull()
            ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val trackId = o.optLong("trackId")
                if (trackId <= 0) continue
                add(
                    PendingCloudProgress(
                        trackId = trackId,
                        albumId = o.optLong("albumId"),
                        title = o.optString("title"),
                        albumTitle = o.optString("albumTitle"),
                        coverUrl = o.optString("coverUrl").ifBlank { null },
                        durationSec = o.optInt("durationSec").coerceAtLeast(0),
                        positionMs = o.optLong("positionMs").coerceAtLeast(0),
                        updatedAtMs = o.optLong("updatedAtMs"),
                        attempts = o.optInt("attempts").coerceAtLeast(0),
                        nextRetryAtMs = o.optLong("nextRetryAtMs").coerceAtLeast(0),
                    )
                )
            }
        }.sortedByDescending { it.updatedAtMs }
    }

    /** 到期可重试的一条（最新优先）；冷却期内不返回。 */
    @Synchronized
    fun nextDue(nowMs: Long = System.currentTimeMillis()): PendingCloudProgress? {
        if (status().unsupportedUntilMs > nowMs) return null
        return pending().firstOrNull { it.nextRetryAtMs <= nowMs }
    }

    /**
     * 回写成功后删除。只删与本次上报同一版本：上报期间用户又听了
     * 新位置时，新条目 updatedAt 更新，必须留下来继续回写。
     */
    @Synchronized
    fun markSuccess(item: PendingCloudProgress, nowMs: Long = System.currentTimeMillis()) {
        savePending(pending().filterNot {
            it.trackId == item.trackId && it.updatedAtMs <= item.updatedAtMs
        })
        prefs.edit()
            .putLong(KEY_LAST_SUCCESS, nowMs)
            .remove(KEY_LAST_ERROR)
            .remove(KEY_UNSUPPORTED_UNTIL)
            .commit()
    }

    @Synchronized
    fun markFailure(
        item: PendingCloudProgress,
        error: String,
        unsupported: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val attempts = item.attempts + 1
        val updated = pending().map {
            if (it.trackId == item.trackId && it.updatedAtMs == item.updatedAtMs) {
                it.copy(
                    attempts = attempts,
                    nextRetryAtMs = nowMs + retryDelayMs(attempts),
                )
            } else it
        }
        savePending(updated)
        prefs.edit().apply {
            putString(KEY_LAST_ERROR, error.take(160))
            if (unsupported) {
                putLong(KEY_UNSUPPORTED_UNTIL, nowMs + UNSUPPORTED_COOLDOWN_MS)
            }
        }.commit()
    }

    @Synchronized
    fun status(): CloudProgressSyncStatus = CloudProgressSyncStatus(
        pendingCount = pending().size,
        lastSuccessAtMs = runCatching { prefs.getLong(KEY_LAST_SUCCESS, 0L) }
            .getOrDefault(0L),
        lastError = runCatching { prefs.getString(KEY_LAST_ERROR, null) }
            .getOrNull()?.ifBlank { null },
        unsupportedUntilMs = runCatching { prefs.getLong(KEY_UNSUPPORTED_UNTIL, 0L) }
            .getOrDefault(0L),
    )

    /** 用户重新打开开关时清掉不支持冷却，允许立刻再试一次。 */
    @Synchronized
    fun clearUnsupportedCooldown() {
        val now = System.currentTimeMillis()
        savePending(pending().map { it.copy(nextRetryAtMs = minOf(it.nextRetryAtMs, now)) })
        prefs.edit().remove(KEY_UNSUPPORTED_UNTIL).commit()
    }

    /** 退出登录/换账号：待回写的是旧账号进度，必须清掉。 */
    @Synchronized
    fun clear() {
        prefs.edit().clear().commit()
    }

    private fun savePending(items: List<PendingCloudProgress>) {
        val arr = JSONArray()
        items.take(MAX_PENDING).forEach { item ->
            arr.put(
                JSONObject()
                    .put("trackId", item.trackId)
                    .put("albumId", item.albumId)
                    .put("title", item.title)
                    .put("albumTitle", item.albumTitle)
                    .put("coverUrl", item.coverUrl.orEmpty())
                    .put("durationSec", item.durationSec)
                    .put("positionMs", item.positionMs)
                    .put("updatedAtMs", item.updatedAtMs)
                    .put("attempts", item.attempts)
                    .put("nextRetryAtMs", item.nextRetryAtMs)
            )
        }
        prefs.edit().putString(KEY_PENDING, arr.toString()).commit()
    }

    companion object {
        private const val KEY_PENDING = "pending_json"
        private const val KEY_LAST_SUCCESS = "last_success_at"
        private const val KEY_LAST_ERROR = "last_error"
        private const val KEY_UNSUPPORTED_UNTIL = "unsupported_until"
        const val MAX_PENDING = 50
        const val UNSUPPORTED_COOLDOWN_MS = 24 * 60 * 60 * 1000L

        /** 同集只留最新，整体按更新时间倒序并封顶。 */
        internal fun mergePending(
            existing: List<PendingCloudProgress>,
            item: PendingCloudProgress,
        ): List<PendingCloudProgress> =
            (existing.filterNot { it.trackId == item.trackId } + item)
                .sortedByDescending { it.updatedAtMs }
                .take(MAX_PENDING)

        /** 失败退避：30 秒起翻倍，封顶 30 分钟，不高频打平台。 */
        internal fun retryDelayMs(attempts: Int): Long {
            val shift = (attempts - 1).coerceIn(0, 6)
            return minOf(30_000L shl shift, 30 * 60 * 1000L)
        }

        /**
         * 是否值得回写：开关开、已登录、位置有效。
         * 位置为 0 也回写（用户拖回开头，官方端应同步回开头）。
         */
        internal fun shouldEnqueue(
            enabled: Boolean,
            loggedIn: Boolean,
            trackId: Long,
            positionMs: Long,
        ): Boolean = enabled && loggedIn && trackId > 0 && positionMs >= 0
    }
}

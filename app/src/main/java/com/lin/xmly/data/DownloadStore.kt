package com.lin.xmly.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lin.xmly.api.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class CachedTrack(
    val track: Track,
    val albumTitle: String,
    val coverUrl: String?,
    val sizeBytes: Long,
    val cachedAtMs: Long,
    /** 缓存时的音质档；设置改档后播放优先在线新档，离线再兜底旧缓存。 */
    val quality: AudioQuality = AudioQuality.HIGH,
)

/**
 * 单集离线缓存：点哪集缓存哪集，不做整专辑批量下载。
 * 音频文件存 filesDir/downloads/<trackId>.audio，元数据存 prefs；
 * 播放时 PlayerController 先问这里，命中走本地文件，断网可播。
 * 只缓存服务端按账号权限下发的地址（resolvePlayUrl 已做授权判断），
 * 试听片段/无权限集会在解析阶段被拒，不会落盘。
 */
class DownloadStore(
    context: Context,
    private val qualityProvider: () -> AudioQuality = { AudioQuality.HIGH },
) {
    private val prefs = context.getSharedPreferences("xmly_downloads", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "downloads").apply { mkdirs() }
    private val scope = CoroutineScope(Dispatchers.Main)
    private val jobs = mutableMapOf<Long, Job>()
    /** 每次下载一个代次：取消后立刻重下，旧协程不能删新文件/清新进度。 */
    private val generations = mutableMapOf<Long, Long>()
    private var nextGeneration = 0L

    var items by mutableStateOf<List<CachedTrack>>(emptyList()); private set
    /** trackId -> 0f..1f，未知总长时为 -1f。 */
    val progress = mutableStateMapOf<Long, Float>()
    var lastError by mutableStateOf<String?>(null); private set

    init {
        items = load()
        reconcileFiles()
    }

    /** 启动对账：删孤儿 .part/.audio，元数据只保留文件真实存在的集。 */
    private fun reconcileFiles() {
        val keep = items.map { it.track.id }.toSet()
        dir.listFiles()?.forEach { file ->
            val id = file.name.substringBefore('.').toLongOrNull()
            when {
                file.name.endsWith(".part") -> file.delete()
                file.name.endsWith(".audio") && id !in keep -> file.delete()
            }
        }
        save()
    }

    fun fileFor(trackId: Long): File = File(dir, "$trackId.audio")

    fun isCached(trackId: Long): Boolean =
        items.any { it.track.id == trackId } && fileFor(trackId).let { it.exists() && it.length() > 0 }

    fun isDownloading(trackId: Long): Boolean = progress.containsKey(trackId)

    /** 本地播放地址（file://），未缓存返回 null。 */
    fun localUri(trackId: Long): String? =
        if (isCached(trackId)) fileFor(trackId).toURI().toString() else null

    fun cachedQuality(trackId: Long): AudioQuality? =
        items.firstOrNull { it.track.id == trackId }?.quality

    fun totalBytes(): Long = items.sumOf { it.sizeBytes }

    fun download(
        track: Track,
        albumTitle: String,
        coverUrl: String?,
        resolveUrl: suspend (Track) -> String,
    ) {
        if (isCached(track.id) || isDownloading(track.id)) return
        lastError = null
        val generation = ++nextGeneration
        generations[track.id] = generation
        progress[track.id] = -1f
        lateinit var job: Job
        job = scope.launch {
            try {
                val url = resolveUrl(track)
                if (generations[track.id] != generation) {
                    throw CancellationException("download superseded")
                }
                val size = withContext(Dispatchers.IO) {
                    fetchToFile(url, track.id, generation)
                }
                if (generations[track.id] != generation) {
                    fileFor(track.id).delete()
                    throw CancellationException("download superseded")
                }
                val item = CachedTrack(
                    track = track,
                    albumTitle = albumTitle.ifBlank { track.albumTitle.orEmpty() },
                    coverUrl = coverUrl ?: track.coverUrl,
                    sizeBytes = size,
                    cachedAtMs = System.currentTimeMillis(),
                    quality = qualityProvider(),
                )
                items = listOf(item) + items.filterNot { it.track.id == track.id }
                save()
            } catch (e: CancellationException) {
                // 用户取消/清空不是失败，不报错误；part 文件由 fetch 清理。
                throw e
            } catch (e: Exception) {
                if (generations[track.id] == generation) {
                    lastError = e.message ?: "缓存失败，检查网络后重试"
                }
            } finally {
                // 只清自己这一代的进度/job，取消后重下的新任务不受影响。
                if (generations[track.id] == generation) {
                    generations.remove(track.id)
                    progress.remove(track.id)
                }
                if (jobs[track.id] === job) jobs.remove(track.id)
            }
        }
        jobs[track.id] = job
    }

    fun cancel(trackId: Long) {
        // 先作废代次再发取消信号：阻塞读循环会 ensureActive 停下并删
        // 自己那份 part；即使取消后立刻重下，旧协程也不能落盘复活。
        generations.remove(trackId)
        progress.remove(trackId)
        jobs[trackId]?.cancel()
    }

    fun delete(trackId: Long) {
        cancel(trackId)
        fileFor(trackId).delete()
        items = items.filterNot { it.track.id == trackId }
        save()
    }

    fun clearAll() {
        // 正在下载的也要取消（旧版只清已缓存，下载完又冒出来）。
        val ids = (items.map { it.track.id } + jobs.keys + progress.keys).distinct()
        ids.forEach { cancel(it); fileFor(it).delete() }
        items = emptyList()
        save()
    }

    /** 已缓存 + 正在下载的集数，设置页计数用。 */
    fun activeCount(): Int =
        (items.map { it.track.id } + progress.keys).distinct().size

    private suspend fun fetchToFile(url: String, trackId: Long, generation: Long): Long {
        val part = File(dir, "$trackId.$generation.part")
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0 Mobile Safari/537.36",
        )
        conn.setRequestProperty("Referer", "https://www.ximalaya.com/")
        try {
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("缓存失败（HTTP ${conn.responseCode}），地址可能已失效，稍后再试")
            }
            val contentType = conn.contentType?.lowercase().orEmpty()
            if (contentType.startsWith("text/") || contentType.contains("json")) {
                throw IllegalStateException("缓存失败：服务器返回的不是音频，稍后再试")
            }
            val total = conn.contentLengthLong
            var done = 0L
            var lastProgressAt = 0L
            var lastProgressFraction = -1f
            try {
            conn.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0 && generations[trackId] == generation) {
                            val f = (done.toFloat() / total).coerceIn(0f, 1f)
                            // 每 64KB 一块就切主线程刷进度会让界面高频重组；
                            // 节流到 250ms / 变化 1% 才报，完成必报。
                            val now = System.currentTimeMillis()
                            if (f >= 1f || now - lastProgressAt >= 250 ||
                                f - lastProgressFraction >= 0.01f
                            ) {
                                lastProgressAt = now
                                lastProgressFraction = f
                                withContext(Dispatchers.Main) {
                                    if (generations[trackId] == generation) {
                                        progress[trackId] = f
                                    }
                                }
                            }
                        }
                    }
                }
            }
            } catch (e: CancellationException) {
                part.delete()
                throw e
            }
            currentCoroutineContext().ensureActive()
            if (generations[trackId] != generation) {
                part.delete()
                throw CancellationException("download superseded")
            }
            if (done <= 0) throw IllegalStateException("缓存失败：没有下载到音频")
            if (!looksLikeAudio(part)) {
                part.delete()
                throw IllegalStateException("缓存失败：服务器返回的不是音频，稍后再试")
            }
            if (total > 0 && done < total) {
                part.delete()
                throw IllegalStateException("缓存中断：只下载到一部分，检查网络后重试")
            }
            val target = fileFor(trackId)
            target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            return target.length()
        } finally {
            conn.disconnect()
        }
    }

    private fun looksLikeAudio(file: File): Boolean {
        val head = ByteArray(16)
        val read = file.inputStream().use { it.read(head) }
        if (read <= 0) return false
        return isAudioHeader(head.copyOf(read))
    }

    companion object {
        private const val KEY = "downloads_json"

        /** 常见音频文件头；HTML/JSON 错误页即使 Content-Type 伪装也会被拦。 */
        internal fun isAudioHeader(head: ByteArray): Boolean {
            if (head.size < 4) return false
            val text = String(head, Charsets.US_ASCII)
            return when {
                text.startsWith("ID3") -> true // MP3
                head[0] == 0xFF.toByte() && (head[1].toInt() and 0xE0) == 0xE0 -> true // MP3/AAC frame
                text.startsWith("OggS") -> true
                text.startsWith("fLaC") -> true
                text.startsWith("RIFF") -> true // WAV
                head.size >= 8 && String(head.copyOfRange(4, 8), Charsets.US_ASCII) == "ftyp" -> true // M4A/MP4
                else -> false
            }
        }
    }

    private fun load(): List<CachedTrack> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optLong("trackId")
                    val file = fileFor(id)
                    if (id <= 0 || !file.exists() || file.length() <= 0) continue
                    add(
                        CachedTrack(
                            track = Track(
                                id = id,
                                albumId = o.optLong("albumId"),
                                title = o.optString("title"),
                                durationSec = o.optInt("durationSec"),
                                playCount = 0,
                                coverUrl = o.optString("coverUrl").ifBlank { null },
                                albumTitle = o.optString("albumTitle").ifBlank { null },
                                anchorName = o.optString("anchorName").ifBlank { null },
                            ),
                            albumTitle = o.optString("albumTitle"),
                            coverUrl = o.optString("coverUrl").ifBlank { null },
                            sizeBytes = file.length(),
                            cachedAtMs = o.optLong("cachedAtMs"),
                            quality = runCatching {
                                AudioQuality.valueOf(o.optString("quality", AudioQuality.HIGH.name))
                            }.getOrDefault(AudioQuality.HIGH),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun save() {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("trackId", item.track.id)
                    .put("albumId", item.track.albumId)
                    .put("title", item.track.title)
                    .put("durationSec", item.track.durationSec)
                    .put("albumTitle", item.albumTitle)
                    .put("coverUrl", item.coverUrl ?: "")
                    .put("anchorName", item.track.anchorName ?: "")
                    .put("cachedAtMs", item.cachedAtMs)
                    .put("quality", item.quality.name)
            )
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.1f GB".format(bytes / 1024.0 / 1024 / 1024)
    bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024)
    bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

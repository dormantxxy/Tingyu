package com.lin.xmly.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import com.lin.xmly.feedback.DiagnosticsLog
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.lin.xmly.api.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** UI 侧播放状态：连 PlaybackService 的 MediaController，状态镜像成 Compose state。 */
class PlayerController(context: Context, connectService: Boolean = true) {
    var currentTrack by mutableStateOf<Track?>(null); private set
    var currentAlbumTitle by mutableStateOf(""); private set
    var currentCoverUrl by mutableStateOf<String?>(null); private set
    var isPlaying by mutableStateOf(false); private set
    /** 用户意图：缓冲中 isPlaying=false 但 playWhenReady=true，点按应暂停而不是再 play。 */
    var playWhenReady by mutableStateOf(false); private set
    var isLoading by mutableStateOf(false); private set
    var errorMessage by mutableStateOf<String?>(null); private set
    var positionMs by mutableLongStateOf(0L); private set
    var durationMs by mutableLongStateOf(0L); private set
    var speed by mutableFloatStateOf(1.0f); private set
    var sleepTimerMinutes by mutableIntStateOf(0); private set
    /** 睡眠定时剩余毫秒；播放页据此显示倒计时，而不是只显示设定档位。 */
    var sleepRemainingMs by mutableLongStateOf(0L); private set
    /** 正在解析播放地址/等待服务连接；此时点播放只翻转意图，不重启解析。 */
    var isResolving by mutableStateOf(false); private set

    private var controller: MediaController? = null
    private var queue: List<Track> = emptyList()
    var queueIndex by mutableIntStateOf(-1); private set
    var queueSize by mutableIntStateOf(0); private set
    /** 从历史/喜欢/缓存单集进入时，正在后台补齐同专辑队列。 */
    var queueContextLoading by mutableStateOf(false); private set
    /** 队列后面还有未加载的专辑分页，点下一集/播完可继续接上。 */
    var queueHasMore by mutableStateOf(false); private set
    val hasPrev: Boolean get() = queueIndex > 0
    val hasNext: Boolean get() = queueIndex >= 0 && queueIndex + 1 < queueSize
    private var pendingSkip: Int = 0
    private var albumCoverUrl: String? = null
    private var pendingSeekMs: Long? = null
    private var lastResolvedUrl: String? = null
    private var localErrorRetryTrackId: Long? = null
    private var sleepEndsAtMs: Long = 0L
    private var ticker: Job? = null
    private var playJob: Job? = null
    private var sleepJob: Job? = null
    private var playToken: Int = 0
    private var released = false
    private var reconnectJob: Job? = null
    private var reconnectDelayMs = 1_000L
    /** 界面在前台才需要每秒刷新进度状态；后台断点由 PlaybackService 存。 */
    @Volatile private var uiActive = true
    private val appContext = context.applicationContext
    private val connectServiceEnabled = connectService
    private val scope = CoroutineScope(Dispatchers.Main)

    /** 由 UI 注入：点播/切集时现解析播放地址（地址会过期）。 */
    var resolveUrl: (suspend (Track) -> String)? = null
    var onError: ((String) -> Unit)? = null
    var onTrackStarted: ((Track, String, String?) -> Unit)? = null
    var onProgress: ((Track, Long) -> Unit)? = null
    /** 暂停/seek/切集/释放时立即落断点，不等每秒 ticker 的节流保存。 */
    var onPositionFlush: ((Track, Long) -> Unit)? = null
    /** 本地缓存文件播坏时通知上层删除缓存，随后自动改走在线地址重试一次。 */
    var onCachedFileError: ((Track) -> Unit)? = null
    /** Activity 重建后从仍在运行的 MediaSession 恢复出当前集时回调上层补队列。 */
    var onSessionRestored: ((Track) -> Unit)? = null
    var resumePositionFor: ((Track) -> Long)? = null
    /** 当前集接近已加载队列末尾时，由 UI 层加载专辑下一页并 appendQueue。 */
    var onQueueNearEnd: (() -> Unit)? = null

    init {
        // 通知/超级岛的上一集下一集经桥回调到队列（服务里只有单集 MediaItem，
        // 不接的话系统按钮点了没反应）。
        PlayerQueueBridge.onNext = { playNext() }
        PlayerQueueBridge.onPrev = { playPrev() }
        PlayerQueueBridge.canNext = {
            hasNext || queueContextLoading || queueHasMore
        }
        PlayerQueueBridge.canPrev = { hasPrev || queueContextLoading }
        if (connectService) connect()
        ticker = scope.launch {
            while (true) {
                // 耗电审计（2026-12-26）：旧版无论前后台/暂停都每秒醒一次
                // 写 Compose 状态，后台听书时界面 ticker 与服务存断点重复
                // 干活。后台只低频待命（断点由服务每 5 秒存、睡眠定时有
                // 独立 job）；前台暂停且无定时也降到 5 秒，外部点播放有
                // onIsPlayingChanged 回调把状态顶起来、下一轮恢复每秒。
                val active = uiActive &&
                    (isPlaying || playWhenReady || isResolving || sleepEndsAtMs > 0)
                if (!active) {
                    delay(5_000)
                    continue
                }
                if (sleepEndsAtMs > 0) {
                    sleepRemainingMs = (sleepEndsAtMs - System.currentTimeMillis())
                        .coerceAtLeast(0)
                }
                controller?.let { c ->
                    // 解析新集期间旧集可能还没停：只认 mediaId 与当前集一致的
                    // 位置/时长，避免把旧集进度写进新集历史。
                    val mediaId = c.currentMediaItem?.mediaId?.toLongOrNull()
                    if (mediaId != null && mediaId == currentTrack?.id) {
                        positionMs = c.currentPosition.coerceAtLeast(0)
                        if (c.duration > 0) durationMs = c.duration
                        // 解析新集期间位置可能被 setMediaItem 重置为 0，
                        // 这时存进度会把历史断点覆盖成开头（剩19分钟
                        // 点播放却重新开始）。解析完成前只显示不落盘。
                        if (!isResolving && c.isPlaying) currentTrack?.let { track ->
                            onProgress?.invoke(track, positionMs)
                        }
                    }
                }
                delay(1000)
            }
        }
    }

    private fun connect() {
        if (released || !connectServiceEnabled || controller != null) return
        val token = SessionToken(
            appContext,
            ComponentName(appContext, PlaybackService::class.java),
        )
        val future = MediaController.Builder(appContext, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    if (this@PlayerController.controller === controller) {
                        this@PlayerController.controller = null
                    }
                    isPlaying = false
                    playWhenReady = false
                    isLoading = false
                    if (!released && reconnectJob?.isActive != true) {
                        reconnectJob = scope.launch {
                            // 服务连不上时指数退避，别每秒重试耗电刷日志。
                            delay(reconnectDelayMs)
                            reconnectDelayMs = (reconnectDelayMs * 2).coerceAtMost(30_000)
                            connect()
                        }
                    }
                }
            })
            .buildAsync()
        future.addListener({
            if (released) {
                runCatching { future.get().release() }
                return@addListener
            }
            val connected = runCatching { future.get() }.getOrNull()
            if (connected == null) {
                if (reconnectJob?.isActive != true) {
                    reconnectJob = scope.launch {
                        delay(reconnectDelayMs)
                        reconnectDelayMs = (reconnectDelayMs * 2).coerceAtMost(30_000)
                        connect()
                    }
                }
                return@addListener
            }
            reconnectDelayMs = 1_000L
            controller = connected.also { c ->
                c.addListener(object : Player.Listener {
                    private fun isCurrentMedia(): Boolean {
                        val mediaId = c.currentMediaItem?.mediaId?.toLongOrNull()
                        return mediaId != null && mediaId == currentTrack?.id
                    }

                    override fun onIsPlayingChanged(playing: Boolean) {
                        if (isCurrentMedia()) isPlaying = playing
                    }

                    override fun onPlayWhenReadyChanged(
                        playWhenReady: Boolean,
                        reason: Int,
                    ) {
                        // 解析窗口内用户意图优先，旧集的回调不能把它盖回去。
                        if (!isResolving && isCurrentMedia()) {
                            this@PlayerController.playWhenReady = playWhenReady
                        }
                    }

                    override fun onPlaybackParametersChanged(
                        playbackParameters: androidx.media3.common.PlaybackParameters,
                    ) {
                        speed = playbackParameters.speed
                    }

                    override fun onPlaybackStateChanged(state: Int) {
                        if (!isCurrentMedia()) return
                        if (c.duration > 0) durationMs = c.duration
                        isLoading = state == Player.STATE_BUFFERING
                        if (state == Player.STATE_READY) {
                            errorMessage = null
                            localErrorRetryTrackId = null
                        }
                        if (state == Player.STATE_ENDED) {
                            isPlaying = false
                            flushPosition()
                            playNext()
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        if (!isCurrentMedia()) return
                        val track = currentTrack
                        // 缓存文件损坏/截断时删掉它并改走在线地址重试一次，
                        // 不要每次点播都撞同一个坏文件。
                        if (track != null && lastResolvedUrl?.startsWith("file:") == true &&
                            localErrorRetryTrackId != track.id
                        ) {
                            localErrorRetryTrackId = track.id
                            onCachedFileError?.invoke(track)
                            errorMessage = "本地缓存已损坏，正在改走在线播放…"
                            if (queueIndex in queue.indices) {
                                playAt(queueIndex, preserveDesired = true)
                            }
                            return
                        }
                        isPlaying = false
                        playWhenReady = false
                        isLoading = false
                        isResolving = false
                        fail(humanPlaybackError(error))
                    }
                })
                syncFromController(c)
            }
        }, MoreExecutors.directExecutor())
    }

    private fun flushPosition() {
        val track = currentTrack ?: return
        onPositionFlush?.invoke(track, positionMs.coerceAtLeast(0))
    }

    /**
     * 连接/重连后把服务里的真实状态同步回来。划掉任务再打开时服务可能
     * 还在播，旧版 UI 当前集为空、迷你播放器消失、系统切集也无队列；
     * 这里从 MediaItem 元数据恢复当前集，再通知上层补齐同专辑队列。
     */
    private fun syncFromController(c: MediaController) {
        speed = c.playbackParameters.speed
        val item = c.currentMediaItem ?: return
        val mediaId = item.mediaId.toLongOrNull() ?: return
        if (currentTrack?.id == mediaId) {
            isPlaying = c.isPlaying
            if (!isResolving) playWhenReady = c.playWhenReady
            positionMs = c.currentPosition.coerceAtLeast(0)
            if (c.duration > 0) durationMs = c.duration
            seekToBreakpointIfAtStart(c, currentTrack)
            return
        }
        if (currentTrack != null || isResolving) return
        val metadata = item.mediaMetadata
        val extras = metadata.extras
        val restored = Track(
            id = mediaId,
            albumId = extras?.getLong("albumId", 0L) ?: 0L,
            title = metadata.title?.toString().orEmpty().ifBlank { "正在播放" },
            durationSec = extras?.getInt("durationSec", 0)
                ?: if (c.duration > 0) (c.duration / 1000).toInt() else 0,
            playCount = 0,
            coverUrl = metadata.artworkUri?.toString(),
            albumTitle = metadata.albumTitle?.toString(),
            anchorName = metadata.artist?.toString(),
        )
        queue = listOf(restored)
        queueIndex = 0
        queueSize = 1
        queueContextLoading = restored.albumId > 0
        queueHasMore = false
        currentTrack = restored
        currentAlbumTitle = restored.albumTitle.orEmpty()
        albumCoverUrl = restored.coverUrl
        currentCoverUrl = restored.coverUrl
        positionMs = c.currentPosition.coerceAtLeast(0)
        durationMs = if (c.duration > 0) c.duration
            else restored.durationSec * 1000L
        isPlaying = c.isPlaying
        playWhenReady = c.playWhenReady
        // 更新/重开后服务里这一集停在 0，但历史断点还在：
        // 先把暂停位置对齐断点，点播放才不会从头开始。
        seekToBreakpointIfAtStart(c, restored)
        isLoading = c.playbackState == Player.STATE_BUFFERING
        if (restored.albumId > 0) onSessionRestored?.invoke(restored)
        else queueContextLoading = false
    }

    /** 历史断点归一化：贴近结尾视为听完；5 秒内不值得续播。 */
    private fun breakpointFor(track: Track): Long {
        val raw = resumePositionFor?.invoke(track) ?: 0L
        return normalizeResume(raw, track.durationSec * 1000L, explicit = false)
    }

    /**
     * 播放器停在开头、历史却有断点时对齐到断点。显式拖回 0 会先
     * flush 把历史写成 0，所以这里不会把用户重听意图顶回去。
     */
    private fun seekToBreakpointIfAtStart(c: MediaController, track: Track?) {
        if (track == null || isResolving || c.playWhenReady) return
        val target = toggleResumeTarget(
            c.currentPosition.coerceAtLeast(0), breakpointFor(track),
            if (c.duration > 0) c.duration else track.durationSec * 1000L,
        ) ?: return
        c.seekTo(target)
        positionMs = target
    }

    fun playQueue(
        tracks: List<Track>,
        index: Int,
        albumTitle: String,
        coverUrl: String?,
        contextLoading: Boolean = false,
        hasMore: Boolean = false,
        startPositionMs: Long? = null,
    ) {
        val distinct = tracks.distinctBy { it.id }
        val selectedId = tracks.getOrNull(index)?.id
        val selectedIndex = distinct.indexOfFirst { it.id == selectedId }
            .takeIf { it >= 0 } ?: index.coerceIn(0, (distinct.size - 1).coerceAtLeast(0))
        queue = distinct
        queueSize = distinct.size
        queueContextLoading = contextLoading
        queueHasMore = hasMore
        pendingSkip = 0
        pendingSeekMs = null
        albumCoverUrl = coverUrl
        currentAlbumTitle = albumTitle
        currentCoverUrl = distinct.getOrNull(selectedIndex)?.coverUrl ?: coverUrl
        playAt(selectedIndex, startPositionMs = startPositionMs)
    }

    /**
     * 单集先播、专辑曲目后到时，把完整队列接回当前集，不打断播放。
     * 历史/继续收听曾只传 listOf(track)，队列长度为 1，上一/下一集
     * 必然无反应（2026-12-26 lin 真机反馈）。
     */
    fun attachQueue(tracks: List<Track>, expectedTrackId: Long, hasMore: Boolean): Boolean {
        if (currentTrack?.id != expectedTrackId) return false
        val distinct = tracks.distinctBy { it.id }
        val index = distinct.indexOfFirst { it.id == expectedTrackId }
        if (index < 0) return false
        queue = distinct
        queueIndex = index
        queueSize = distinct.size
        queueContextLoading = false
        queueHasMore = hasMore
        currentCoverUrl = distinct[index].coverUrl?.takeIf { it.isNotBlank() }
            ?: albumCoverUrl
        applyPendingSkip()
        maybeLoadMoreQueue()
        return true
    }

    /** 专辑下一页回来后接在现有队列后面，同样不打断当前播放。 */
    fun appendQueue(more: List<Track>, hasMore: Boolean) {
        val currentId = currentTrack?.id ?: return
        val merged = (queue + more).distinctBy { it.id }
        val index = merged.indexOfFirst { it.id == currentId }
        if (index < 0) return
        queue = merged
        queueIndex = index
        queueSize = merged.size
        queueContextLoading = false
        queueHasMore = hasMore
        applyPendingSkip()
    }

    fun setQueueAvailability(contextLoading: Boolean? = null, hasMore: Boolean? = null) {
        contextLoading?.let { queueContextLoading = it }
        hasMore?.let { queueHasMore = it }
        if (!queueContextLoading && !queueHasMore) pendingSkip = 0
    }

    private fun applyPendingSkip() {
        if (pendingSkip == 0 || queue.isEmpty()) return
        val target = queueIndex + pendingSkip
        when {
            target in queue.indices -> {
                pendingSkip = 0
                if (target != queueIndex) playAt(target, preserveDesired = true)
            }
            // 还没加载到目标集：保留意图并继续补页，不能钳到末尾播错集
            //（专辑正好 100 集时下一页为空，旧逻辑会把末集重播一遍）。
            target >= queue.size && (queueHasMore || queueContextLoading) -> {
                if (queueHasMore) onQueueNearEnd?.invoke()
            }
            target < 0 && queueContextLoading -> Unit
            else -> pendingSkip = 0
        }
    }

    private fun maybeLoadMoreQueue() {
        if (queueHasMore && queueIndex >= queueSize - 2) onQueueNearEnd?.invoke()
    }

    fun retry() {
        if (queueIndex in queue.indices) playAt(queueIndex)
    }

    private fun fail(message: String) {
        DiagnosticsLog.recordError("播放", message)
        errorMessage = message
        onError?.invoke(message)
    }

    private fun playAt(
        index: Int,
        preserveDesired: Boolean = false,
        startPositionMs: Long? = null,
    ) {
        val track = queue.getOrNull(index) ?: return
        val previousTrack = currentTrack
        if (previousTrack != null && previousTrack.id != track.id) {
            flushPosition()
            // 立即停旧集：解析新地址期间不能让旧集继续播、继续写断点，
            // 它的 ENDED/错误也不能误伤新集（监听器另有 mediaId 校验）。
            controller?.let { c ->
                if (c.currentMediaItem?.mediaId?.toLongOrNull() == previousTrack.id) {
                    c.pause()
                }
            }
        }
        queueIndex = index
        currentTrack = track
        // 播放列表跨专辑连播：专辑名/封面跟着曲目切，不能一直挂着
        // 队列入口那张专辑；曲目自带信息缺失时才用队列兜底值。
        track.albumTitle?.takeIf { it.isNotBlank() }?.let { currentAlbumTitle = it }
        currentCoverUrl = track.coverUrl?.takeIf { it.isNotBlank() }
            ?: if (track.albumTitle.isNullOrBlank()) albumCoverUrl else null
        errorMessage = null
        isLoading = true
        isResolving = true
        isPlaying = false
        if (!preserveDesired) playWhenReady = true
        // 断点必须在异步解析地址之前同步捕获：旧版解析完才回读历史，
        // 解析窗口里位置先归零，服务暂停落盘/ticker 可能把 0 写回
        // 历史，读回来就只剩开头（卡片剩19分钟、点播放重新开始）。
        // 继续收听卡片传来的显式断点优先，其次解析前排队的 seek，
        // 最后历史断点。
        val explicitStart = startPositionMs ?: pendingSeekMs
        val capturedResume = normalizeResume(
            explicitStart ?: resumePositionFor?.invoke(track) ?: 0L,
            track.durationSec * 1000L,
            explicit = explicitStart != null,
        )
        positionMs = capturedResume
        // 先用曲目自带时长占位，解析/缓冲期间不再显示 --:--
        durationMs = if (track.durationSec > 0) track.durationSec * 1000L else 0L
        maybeLoadMoreQueue()
        val token = ++playToken
        playJob?.cancel()
        playJob = scope.launch {
            try {
                val url = resolveUrl?.invoke(track)
                    ?: throw IllegalStateException("播放地址解析未注入")
                if (token != playToken) return@launch
                lastResolvedUrl = url
                // 服务刚启动时 controller 可能还没连上，等它连上再播，
                // 不把第一次点播直接报失败。
                var c = controller
                var waited = 0
                while (c == null && waited < 50) {
                    delay(100); waited++; c = controller
                    if (token != playToken) return@launch
                }
                c ?: throw IllegalStateException("播放服务连接超时，点播放重试")
                // 元数据写全：HyperOS 超级岛/锁屏/通知中心靠它渲染
                // 封面、标题、专辑与主播，缺封面岛上只剩占位图。
                // extras 带 albumId/时长，Activity 重建后能恢复当前集并补队列。
                val coverUrl = track.coverUrl?.takeIf { it.isNotBlank() }
                    ?: if (track.albumTitle.isNullOrBlank()) albumCoverUrl else null
                currentCoverUrl = coverUrl
                val albumTitle = track.albumTitle?.takeIf { it.isNotBlank() }
                    ?: currentAlbumTitle
                val anchorName = track.anchorName?.takeIf { it.isNotBlank() }
                val item = MediaItem.Builder()
                    .setUri(url)
                    .setMediaId(track.id.toString())
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(track.title)
                            .setDisplayTitle(track.title)
                            .setSubtitle(albumTitle.ifBlank { anchorName })
                            .setArtist(anchorName ?: albumTitle.ifBlank { null })
                            .setAlbumTitle(albumTitle.ifBlank { null })
                            .setAlbumArtist(anchorName)
                            .setArtworkUri(coverUrl?.let { Uri.parse(it) })
                            .setExtras(Bundle().apply {
                                putLong("albumId", track.albumId)
                                putInt("durationSec", track.durationSec)
                            })
                            .setIsPlayable(true)
                            .build()
                    )
                    .build()
                // 解析期间用户拖过进度则以拖动目标为准，否则用解析前
                // 捕获的断点。用 setMediaItem 的起始位置原子起播，
                // 不再 prepare 后补 seek（缓冲窗口里 seek 可能被吞，
                // 播起来就是从头，进度保存再把断点覆盖掉）。
                val resume = normalizeResume(
                    pendingSeekMs ?: capturedResume,
                    durationMs,
                    explicit = pendingSeekMs != null,
                )
                pendingSeekMs = null
                c.setMediaItem(item, resume)
                c.setPlaybackSpeed(speed)
                c.prepare()
                positionMs = resume
                isResolving = false
                // 解析期间用户点过暂停就保持暂停，不能解析完又擅自开播。
                if (playWhenReady) c.play() else c.pause()
                onTrackStarted?.invoke(track, currentAlbumTitle, currentCoverUrl)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token != playToken) return@launch
                isLoading = false
                isResolving = false
                isPlaying = false
                playWhenReady = false
                fail(e.message ?: "播放失败，点播放重试")
            }
        }
    }

    fun toggle() {
        // 解析地址期间点按只翻转用户意图，不重启解析、不丢暂停操作。
        if (isResolving) {
            playWhenReady = !playWhenReady
            if (!playWhenReady) flushPosition()
            return
        }
        val c = controller
        // 出错/未就绪时点播放 = 重新解析地址重试，而不是对空播放器 play()
        if (c == null || errorMessage != null ||
            c.playbackState == Player.STATE_IDLE || c.currentMediaItem == null ||
            c.currentMediaItem?.mediaId?.toLongOrNull() != currentTrack?.id
        ) {
            retry()
            return
        }
        if (c.playbackState == Player.STATE_ENDED) {
            // 最后一集播完后点播放应从头重播；直接 play() 在 ENDED 态无反应。
            pendingSkip = 0
            c.seekTo(0)
            positionMs = 0
            flushPosition()
            c.play()
            playWhenReady = true
            return
        }
        // 缓冲中 isPlaying=false，但用户意图是播放：此时点按必须能暂停。
        if (c.playWhenReady) {
            positionMs = c.currentPosition.coerceAtLeast(0)
            c.pause()
            playWhenReady = false
            isPlaying = false
            flushPosition()
        } else {
            // 迷你播放器/播放页点播放也要续播：更新后播放器停在 0、
            // 历史断点还在时，先对齐断点再播，不能直接从头开始。
            seekToBreakpointIfAtStart(c, currentTrack)
            c.play()
            playWhenReady = true
        }
    }

    fun playNext() {
        when {
            hasNext -> playAt(queueIndex + 1)
            // 队列还在补齐/下一页未到：先记下意图，队列接上后立即执行，
            // 不让用户在加载窗口里点了个寂寞。
            queueContextLoading || queueHasMore -> {
                pendingSkip = (pendingSkip + 1).coerceAtMost(20)
                if (queueHasMore) onQueueNearEnd?.invoke()
            }
            else -> {
                // 已是最后一集：手动点下一集不打断正在播的音频；
                // 自然播完触发时才把意图置为停止。
                if (controller?.playbackState == Player.STATE_ENDED) {
                    playWhenReady = false
                    isPlaying = false
                }
            }
        }
    }

    fun playPrev() {
        when {
            hasPrev -> playAt(queueIndex - 1)
            queueContextLoading -> pendingSkip = (pendingSkip - 1).coerceAtLeast(-20)
            // 第一集点上一集/系统上一集：回到本集开头，而不是毫无反应。
            currentTrack != null -> seekTo(0)
        }
    }

    fun seekTo(ms: Long) {
        // 手动 seek 取代之前排队的切集意图，避免补队列后突然跳走。
        pendingSkip = 0
        val upper = when {
            durationMs > 1_000 -> durationMs - 500
            durationMs > 0 -> durationMs
            else -> Long.MAX_VALUE
        }
        val target = ms.coerceIn(0, upper)
        positionMs = target
        if (isResolving || controller == null ||
            controller?.currentMediaItem?.mediaId?.toLongOrNull() != currentTrack?.id
        ) {
            // 解析/出错窗口里的 seek 先记下，地址就绪后落到目标位置。
            pendingSeekMs = target
        } else {
            controller?.seekTo(target)
        }
        flushPosition()
    }

    fun seekBy(deltaMs: Long) {
        val c = controller
        val base = if (c?.currentMediaItem?.mediaId?.toLongOrNull() == currentTrack?.id) {
            c!!.currentPosition.takeIf { it > 0 } ?: positionMs
        } else positionMs
        seekTo(base + deltaMs)
    }

    fun cycleSpeed() {
        val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val next = speeds[(speeds.indexOf(speed) + 1).mod(speeds.size)]
        speed = next
        controller?.setPlaybackSpeed(next)
    }

    /** 睡眠定时：关→15→30→45→60→关，到点暂停。 */
    fun cycleSleepTimer() {
        val options = listOf(0, 15, 30, 45, 60)
        val next = options[(options.indexOf(sleepTimerMinutes) + 1).mod(options.size)]
        sleepTimerMinutes = next
        sleepJob?.cancel()
        sleepEndsAtMs = if (next > 0) {
            System.currentTimeMillis() + next * 60_000L
        } else 0L
        sleepRemainingMs = next * 60_000L
        if (next > 0) {
            sleepJob = scope.launch {
                delay(next * 60_000L)
                controller?.let { c ->
                    if (c.currentMediaItem?.mediaId?.toLongOrNull() == currentTrack?.id) {
                        positionMs = c.currentPosition.coerceAtLeast(0)
                        c.pause()
                    }
                }
                playWhenReady = false
                isPlaying = false
                sleepTimerMinutes = 0
                sleepEndsAtMs = 0L
                sleepRemainingMs = 0L
                flushPosition()
            }
        }
    }

    private fun humanPlaybackError(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "网络连接失败，检查网络后点播放重试"
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
            "播放地址已失效或无权限，点播放重新获取"
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
            "这一集的音频不存在或已下架"
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
            "这一集的音频格式暂不支持"
        else -> "播放失败（${error.errorCode}），点播放重试"
    }

    /** Activity onStart/onStop 调用；回前台立即对齐一次真实位置。 */
    fun setUiActive(active: Boolean) {
        uiActive = active
        if (active) controller?.let { c ->
            if (c.currentMediaItem?.mediaId?.toLongOrNull() == currentTrack?.id) {
                positionMs = c.currentPosition.coerceAtLeast(0)
                if (c.duration > 0) durationMs = c.duration
                isPlaying = c.isPlaying
                if (!isResolving) playWhenReady = c.playWhenReady
            }
        }
    }

    fun release() {
        flushPosition()
        released = true
        isResolving = false
        ticker?.cancel()
        playJob?.cancel()
        sleepJob?.cancel()
        reconnectJob?.cancel()
        PlayerQueueBridge.onNext = null
        PlayerQueueBridge.onPrev = null
        PlayerQueueBridge.canNext = null
        PlayerQueueBridge.canPrev = null
        controller?.release()
        controller = null
    }

    companion object {
        /**
         * 起播位置归一化：贴近结尾（10 秒内）视为已听完从头播；
         * 历史断点 5 秒内不续播，显式指定位置（卡片断点/拖动）照用。
         */
        internal fun normalizeResume(rawMs: Long, durationMs: Long, explicit: Boolean): Long {
            if (rawMs <= 0) return 0L
            if (durationMs > 0 && rawMs >= durationMs - 10_000) return 0L
            if (!explicit && rawMs <= 5_000) return 0L
            return rawMs
        }

        /** 点播放时是否需要先跳到历史断点；不需要返回 null。 */
        internal fun toggleResumeTarget(
            currentMs: Long,
            breakpointMs: Long,
            durationMs: Long,
        ): Long? {
            if (currentMs > 5_000) return null
            val target = normalizeResume(breakpointMs, durationMs, explicit = false)
            return target.takeIf { it > 5_000 }
        }
    }
}

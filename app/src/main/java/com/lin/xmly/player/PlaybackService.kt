package com.lin.xmly.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import android.os.Handler
import android.os.Looper
import com.lin.xmly.MainActivity
import com.lin.xmly.api.Track
import com.lin.xmly.data.HistoryStore

/**
 * Media3 后台播放服务。
 *
 * HyperOS 适配：标准 MediaSession + 媒体通知即超级岛媒体形态的
 * 接入方式（见 HyperOsMediaNotificationProvider 说明）。要点：
 * - setMediaNotificationProvider 用带岛上拖拽分享 extras 的 provider；
 * - setSessionActivity 让点通知/岛展开卡回到 App；
 * - 元数据（标题/专辑/主播/封面）在 PlayerController 写进 MediaItem，
 *   系统据此渲染岛摘要态与展开态。
 */
@UnstableApi
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private val historyStore by lazy { HistoryStore(this) }
    private val handler = Handler(Looper.getMainLooper())

    // 进度保存不能只靠 Activity 的 PlayerController ticker：界面被系统
    // 回收/划掉后后台还在播时没人存断点，覆盖更新杀进程后进度回退到
    // 界面最后一次存的位置（2026-12-26 lin 反馈更新后进度没同步）。
    // 服务自己每 5 秒存一次，暂停/销毁时同步落盘。
    private val saveProgress = object : Runnable {
        override fun run() {
            // 只在真播放时周期存；暂停态反复 record 会把 updatedAt
            // 一直刷成最新，盖掉官方 App 后来同步进来的云端进度。
            // 耗电审计：暂停/待机时不再每 5 秒醒主线程空转，
            // onIsPlayingChanged 负责启停这个轮询。
            if (exoPlayer?.isPlaying == true) {
                persistPosition(durable = false)
                handler.postDelayed(this, 5_000)
            }
        }
    }

    private fun startProgressSaver() {
        handler.removeCallbacks(saveProgress)
        handler.postDelayed(saveProgress, 5_000)
    }

    private fun stopProgressSaver() {
        handler.removeCallbacks(saveProgress)
    }

    private fun persistPosition(durable: Boolean) {
        val player = exoPlayer ?: return
        val item = player.currentMediaItem ?: return
        val trackId = item.mediaId.toLongOrNull() ?: return
        val position = player.currentPosition.coerceAtLeast(0)
        val metadata = item.mediaMetadata
        val albumTitle = metadata.albumTitle?.toString().orEmpty()
        val cover = metadata.artworkUri?.toString()
        if (durable) {
            // 暂停/销毁：精确位置同步落盘。显式拖回 0 已由
            // PlayerController.seekTo 先 flush 写成 0；这里位置为 0
            // 而历史还有断点，只可能是 setMediaItem 重置/更新重启，
            // 写回去会把断点清掉（剩19分钟点播放重新开始），跳过。
            val existing = historyStore.list().firstOrNull { it.track.id == trackId }
            if (existing != null) {
                if (position > 0 || existing.positionMs <= 5_000) {
                    historyStore.updatePosition(trackId, position, durable = true)
                }
                return
            }
        }
        if (position <= 0) return
        historyStore.record(
            Track(
                id = trackId,
                albumId = metadata.extras?.getLong("albumId", 0L) ?: 0L,
                title = metadata.title?.toString().orEmpty(),
                durationSec = metadata.extras?.getInt("durationSec", 0)
                    ?: if (player.duration > 0) (player.duration / 1000).toInt() else 0,
                playCount = 0,
                coverUrl = cover,
                albumTitle = albumTitle.ifBlank { null },
            ),
            albumTitle, cover, position,
        )
    }

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(HyperOsMediaNotificationProvider(this))
        val exoPlayer = ExoPlayer.Builder(this)
            .setHandleAudioBecomingNoisy(true)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                true, // 抢/让音频焦点：来电、其他 App 播放时自动暂停或压低
            )
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(15_000)
            .setSeekForwardIncrementMs(15_000)
            .build()
        this.exoPlayer = exoPlayer
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) startProgressSaver()
                else {
                    stopProgressSaver()
                    persistPosition(durable = true)
                }
            }
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                // 本地缓存播放不需要 Wi-Fi 锁，只保 CPU；在线播放才
                // WAKE_MODE_NETWORK（CPU + Wi-Fi），避免离线听书也
                // 把 Wi-Fi 一直唤醒（2026-12-26 耗电审计）。
                val scheme = mediaItem?.localConfiguration?.uri?.scheme
                exoPlayer.setWakeMode(
                    if (scheme == "file") C.WAKE_MODE_LOCAL else C.WAKE_MODE_NETWORK
                )
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    stopProgressSaver()
                    persistPosition(durable = true)
                }
            }
        })
        val player = QueueForwardingPlayer(exoPlayer)
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // 通知/超级岛封面与 App 内封面同款请求头：xmcdn 无 UA/Referer
        // 偶尔 403，默认 bitmap loader 会让岛上只剩占位图。
        val bitmapLoader = CacheBitmapLoader(
            DataSourceBitmapLoader.Builder(this)
                .setDataSourceFactory(
                    DefaultHttpDataSource.Factory()
                        .setUserAgent(
                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                                "AppleWebKit/537.36 (KHTML, like Gecko) " +
                                "Chrome/128.0.0.0 Safari/537.36"
                        )
                        .setDefaultRequestProperties(
                            mapOf("Referer" to "https://www.ximalaya.com/")
                        )
                )
                .build()
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .setBitmapLoader(bitmapLoader)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // 划掉任务且没在播：停服务释放通知/会话，别让空服务常驻；
        // 正在播则继续后台播放（Media3 官方口径）。
        if (exoPlayer?.playWhenReady != true) stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(saveProgress)
        persistPosition(durable = true)
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}

/** UI 队列与播放服务的桥：系统媒体控件切集时回调 PlayerController。 */
object PlayerQueueBridge {
    @Volatile var onNext: (() -> Unit)? = null
    @Volatile var onPrev: (() -> Unit)? = null
    @Volatile var canNext: (() -> Boolean)? = null
    @Volatile var canPrev: (() -> Boolean)? = null
}

/**
 * 队列在 UI 层逐集解析地址，ExoPlayer 里永远只有当前一集；
 * 不包装的话通知/超级岛/锁屏的上一集下一集是灰的或点了没反应。
 */
@UnstableApi
private class QueueForwardingPlayer(player: Player) : ForwardingPlayer(player) {
    override fun getAvailableCommands(): Player.Commands =
        super.getAvailableCommands().buildUpon()
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()

    override fun isCommandAvailable(command: Int): Boolean = when (command) {
        Player.COMMAND_SEEK_TO_NEXT,
        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ->
            PlayerQueueBridge.canNext?.invoke() ?: super.isCommandAvailable(command)
        Player.COMMAND_SEEK_TO_PREVIOUS,
        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ->
            PlayerQueueBridge.canPrev?.invoke() ?: super.isCommandAvailable(command)
        else -> super.isCommandAvailable(command)
    }

    override fun hasNextMediaItem(): Boolean =
        PlayerQueueBridge.canNext?.invoke() ?: super.hasNextMediaItem()

    override fun hasPreviousMediaItem(): Boolean =
        PlayerQueueBridge.canPrev?.invoke() ?: super.hasPreviousMediaItem()

    override fun seekToNext() { PlayerQueueBridge.onNext?.invoke() }
    override fun seekToNextMediaItem() { PlayerQueueBridge.onNext?.invoke() }
    override fun seekToPrevious() { PlayerQueueBridge.onPrev?.invoke() }
    override fun seekToPreviousMediaItem() { PlayerQueueBridge.onPrev?.invoke() }
}

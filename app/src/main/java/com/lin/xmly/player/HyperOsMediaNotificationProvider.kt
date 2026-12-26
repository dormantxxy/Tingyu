package com.lin.xmly.player

import android.content.Context
import android.os.Bundle
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.lin.xmly.R
import org.json.JSONObject

/**
 * HyperOS 超级岛媒体通知适配。
 *
 * 路线说明（2026-12-26 调研小米官方文档）：
 * - 媒体播放上岛走「媒体通知」：标准 MediaStyle 通知 + MediaSession，
 *   HyperOS 3 系统自动把正在播放的媒体通知放上超级岛（摘要态封面/
 *   播放状态、展开态控制），不需要焦点通知白名单审核。
 * - 自定义焦点通知/超级岛模板（miui.focus.param）是另一条线：要注册
 *   小米开发者、应用在架、场景预审+方案审核、设备白名单联调、上线
 *   验证拿正式权限，学习测试包拿不到，所以不在这里伪造。
 * - 本类只做官方媒体通知的增量：给通知 extras 加
 *   `miui.focus.param.media` 的 shareData，支持岛上拖拽分享
 *   （小米《媒体通知岛上拖拽分享适配说明》pId=2162）。
 *   非小米设备上该 extras 被系统忽略，无副作用。
 */
@UnstableApi
class HyperOsMediaNotificationProvider(context: Context) : MediaNotification.Provider {

    private val delegate = DefaultMediaNotificationProvider(
        context,
        { NOTIFICATION_ID },
        CHANNEL_ID,
        R.string.notification_channel_playback,
    )

    override fun createNotification(
        mediaSession: MediaSession,
        mediaButtonPreferences: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification {
        // 封面异步加载完 delegate 会通过 callback 重发通知，同样要注入 extras。
        val wrappedCallback = MediaNotification.Provider.Callback { mediaNotification ->
            onNotificationChangedCallback.onNotificationChanged(
                mediaNotification.withHyperOsIslandExtras(mediaSession)
            )
        }
        return delegate.createNotification(
            mediaSession,
            mediaButtonPreferences,
            actionFactory,
            wrappedCallback,
        ).withHyperOsIslandExtras(mediaSession)
    }

    override fun handleCustomCommand(
        session: MediaSession,
        action: String,
        extras: Bundle,
    ): Boolean = delegate.handleCustomCommand(session, action, extras)


    private fun MediaNotification.withHyperOsIslandExtras(
        mediaSession: MediaSession,
    ): MediaNotification {
        val player = mediaSession.player
        val metadata = player.mediaMetadata
        val title = metadata.title?.toString()?.takeIf { it.isNotBlank() } ?: return this
        val trackId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
        val albumTitle = metadata.albumTitle?.toString().orEmpty()
        val shareData = JSONObject()
            .put("title", title)
            .put("content", albumTitle.ifBlank { title })
        if (trackId != null) {
            shareData.put("shareContent", "https://www.ximalaya.com/sound/$trackId")
        }
        val islandParams = JSONObject()
            .put(
                "param_v2",
                JSONObject().put(
                    "param_island",
                    JSONObject().put("shareData", shareData),
                ),
            )
            .toString()
        notification.extras.putString("miui.focus.param.media", islandParams)
        return this
    }

    companion object {
        const val CHANNEL_ID = "playback"
        const val NOTIFICATION_ID = 1001
    }
}

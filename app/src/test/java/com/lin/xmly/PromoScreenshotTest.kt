package com.lin.xmly

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.lin.xmly.api.Album
import com.lin.xmly.api.Anchor
import com.lin.xmly.api.CloudHistoryItem
import com.lin.xmly.api.Track
import com.lin.xmly.api.UserProfile
import com.lin.xmly.data.HistoryItem
import com.lin.xmly.player.PlayerController
import com.lin.xmly.ui.AlbumScreen
import com.lin.xmly.ui.HomeScreen
import com.lin.xmly.ui.MineScreen
import com.lin.xmly.ui.PlayerScreen
import com.lin.xmly.ui.XmlyColors
import com.lin.xmly.ui.XmlyTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 宣传图素材：真实界面代码 + 真实专辑数据/封面渲染（非效果图）。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "zh-rCN-w360dp-h800dp-xxhdpi")
class PromoScreenshotTest {
    private val w = 1080
    private val h = 2400

    private fun render(view: View, name: String) {
        // 等封面网络加载
        repeat(24) { Thread.sleep(500); shadowOf(Looper.getMainLooper()).idle() }
        repeat(2) {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, w, h)
            shadowOf(Looper.getMainLooper()).idle()
        }
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(242, 243, 246))
        view.draw(canvas)
        val dir = File(System.getProperty("xmly.screenshot.dir") ?: "build/screenshots")
        dir.mkdirs()
        FileOutputStream(File(dir, name)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun promoScreens() {
        val controller = Robolectric.buildActivity(
            androidx.activity.ComponentActivity::class.java
        ).create().start().visible()
        val activity = controller.get()
        com.lin.xmly.ui.forceGlassFallback = true
        android.provider.Settings.Global.putFloat(
            activity.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f,
        )
        val decor = activity.window.decorView

        val qing = Album(38160002, "庆余年", "http://127.0.0.1:8899/qing.jpg", "梁小渔Yilia", "全3季无删改，CV全明星配音", 1704174241, 1490, true)
        val jianlai = Album(126221828, "剑来广播剧", "http://127.0.0.1:8899/jianlai.jpg", "TME有声剧场", "马正阳领衔演播", 1230753, 244, false)
        val deyun = Album(81517053, "德云社相声精选", "http://127.0.0.1:8899/deyun.jpg", "德云社郭德纲相声", "郭德纲于谦海外专场", 7434238, 43, false)
        val albums = listOf(qing, jianlai, deyun)
        val history = listOf(
            CloudHistoryItem(Track(1, qing.id, "庆余年 第128集", 1453, 0), "庆余年", qing.coverUrl, 474, 0, "今天"),
            CloudHistoryItem(Track(2, jianlai.id, "剑来 第36集", 1800, 0), "剑来广播剧", jianlai.coverUrl, 83, 0, "昨天"),
            CloudHistoryItem(Track(3, deyun.id, "德云社相声 第12集", 2400, 0), "德云社相声精选", deyun.coverUrl, 0, 0, "更早"),
        )

        // 首页浅色
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    HomeScreen(albums, false, null, {}, {}, cloudHistory = history, onPlayHistory = { _, _, _, _ -> })
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "promo-home-light.png")

        // 首页深色
        activity.setContent {
            XmlyTheme(dark = true) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    HomeScreen(albums, false, null, {}, {}, cloudHistory = history, onPlayHistory = { _, _, _, _ -> })
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "promo-home-dark.png")

        // 专辑页
        val tracks = (126..133).map {
            Track(it.toLong(), qing.id, "庆余年 第${it}集", 1400 + it, 1234567)
        }
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    AlbumScreen(qing, tracks, false, null, currentTrackId = 128,
                        isPlaying = true,
                        onBack = {}, onPlayTrack = {}, onLoadMore = {}, canLoadMore = true,
                        cachedIds = setOf(126L, 127L), onToggleDownload = {}, onOpenComments = {})
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "promo-album.png")

        // 播放页（当前玻璃面板版式）
        val player = PlayerController(activity, connectService = false)
        player.resolveUrl = { kotlinx.coroutines.delay(120_000); "http://127.0.0.1:8899/qing.jpg" }
        player.playQueue(
            listOf(Track(128, qing.id, "庆余年 第128集", 1453, 1234567, coverUrl = qing.coverUrl)),
            0, "庆余年", qing.coverUrl, startPositionMs = 474_000,
        )
        activity.setContent {
            XmlyTheme(dark = true) {
                PlayerScreen(player, onBack = {}, onOpenComments = {},
                    onToggleCacheCurrent = {}, onOpenAlbum = {}, onAddCurrentToPlaylist = {})
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        // 宣传素材不要「正在加载」：反射清加载态（界面代码不变）
        val f = player.javaClass.getDeclaredField("isLoading\$delegate")
        f.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        (f.get(player) as androidx.compose.runtime.MutableState<Boolean>).value = false
        val f2 = player.javaClass.getDeclaredField("isPlaying\$delegate")
        f2.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        (f2.get(player) as androidx.compose.runtime.MutableState<Boolean>).value = true
        render(decor, "promo-player.png")

        // 我的
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    MineScreen(
                        loggedIn = true,
                        profile = UserProfile(123456, "听友", null, true, 0),
                        uid = "123456", qrImageBase64 = null, qrMessage = null,
                        onRefreshQr = {}, cookieDraft = "", onCookieDraftChange = {},
                        onSaveCookie = {}, onClearCookie = {}, onSync = {}, syncing = false,
                        subscriptions = albums,
                        likedTracks = tracks.take(2),
                        following = listOf(Anchor(1, "梁小渔Yilia", qing.coverUrl, null, 12, 34567)),
                        history = listOf(HistoryItem(tracks[2], "庆余年", qing.coverUrl, 474000, 0)),
                        cloudHistory = history,
                        onOpenAlbum = {}, onPlayTrack = { _, _, _, _ -> },
                        onClearHistory = {}, message = null,
                        themeMode = com.lin.xmly.data.ThemeMode.SYSTEM, onThemeMode = {},
                        downloads = listOf(com.lin.xmly.data.CachedTrack(tracks[0], "庆余年", qing.coverUrl, 12_000_000, 0)),
                        downloadsTotalBytes = 12_000_000,
                        onPlayCached = {}, onDeleteCached = {}, onClearDownloads = {},
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "promo-mine.png")
    }
}

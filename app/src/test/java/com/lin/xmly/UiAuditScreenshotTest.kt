package com.lin.xmly

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import com.lin.xmly.api.Album
import com.lin.xmly.api.Anchor
import com.lin.xmly.api.CloudHistoryItem
import com.lin.xmly.api.CommentItem
import com.lin.xmly.api.Track
import com.lin.xmly.api.UserProfile
import com.lin.xmly.data.HistoryItem
import com.lin.xmly.data.Playlist
import com.lin.xmly.data.PlaylistItem
import com.lin.xmly.player.PlayerController
import com.lin.xmly.ui.AddToPlaylistOverlay
import com.lin.xmly.ui.AlbumScreen
import com.lin.xmly.ui.CommentsScreen
import com.lin.xmly.ui.HomeScreen
import com.lin.xmly.ui.SearchHistoryPanel
import com.lin.xmly.ui.MineScreen
import com.lin.xmly.ui.PlayerScreen
import com.lin.xmly.ui.PlaylistDetailScreen
import com.lin.xmly.ui.AboutScreen
import com.lin.xmly.ui.DonateScreen
import com.lin.xmly.ui.FeedbackScreen
import com.lin.xmly.ui.SettingsScreen
import com.lin.xmly.ui.SubscriptionScreen
import com.lin.xmly.ui.XmlyColors
import com.lin.xmly.ui.XmlyTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 渲染夹具：生产首页已走真推荐流/真分类，示例只留给界面复检。 */
private val SampleAlbums = listOf(
    Album(4896956, "尹笑声专辑", null, "评书相声大全", "天津著名相声演员尹笑声经典段子", 2052894, 71, false),
    Album(46075005, "刘文斌京东大鼓专辑", null, "京东大鼓", "传统曲艺精选", 90571, 8, false),
    Album(80414917, "春节专辑", null, "cv雪菲", "谨以此专辑，祝听友们新年快乐", 1013, 9, false),
)

/**
 * 全界面复检渲染（lin 要求每个界面每个弹窗都查）：真启动 MainActivity
 * 渲染首页/订阅/我的（含玻璃底栏），再逐屏渲染专辑/播放/登录态等
 * 状态。本 App 无 Dialog/弹窗，扫码与 Cookie 均为内嵌卡片，一并覆盖。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "zh-rCN-w360dp-h800dp-xxhdpi")
class UiAuditScreenshotTest {

    private val w = 1080
    private val h = 2400

    private fun render(view: View, name: String): Bitmap {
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
        return bitmap
    }

    private fun swipeUp(view: View) {
        val t = android.os.SystemClock.uptimeMillis()
        view.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 540f, 1900f, 0))
        for (i in 1..10) {
            view.dispatchTouchEvent(
                MotionEvent.obtain(t, t + i * 30L, MotionEvent.ACTION_MOVE, 540f, 1900f - i * 140f, 0)
            )
        }
        view.dispatchTouchEvent(MotionEvent.obtain(t, t + 360, MotionEvent.ACTION_UP, 540f, 500f, 0))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun tap(view: View, x: Float, y: Float) {
        val t = android.os.SystemClock.uptimeMillis()
        view.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        view.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0))
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** 底栏区域平均亮度：深灰大块回归时明显偏暗。 */
    private fun bottomBarBrightness(bmp: Bitmap): Double {
        var sum = 0L; var n = 0
        for (y in h - 260 until h - 60 step 8) for (x in 80 until w - 80 step 8) {
            val c = bmp.getPixel(x, y)
            sum += (Color.red(c) + Color.green(c) + Color.blue(c)) / 3; n++
        }
        return sum.toDouble() / n
    }

    @Test
    fun auditAllScreens() {
        // Robolectric bindService 直连回调会让 MediaController 内部 NPE，
        // 渲染测试不需要真连播放服务。
        // 不真启动 MainActivity：MediaController 在 Robolectric 下 bind
        // 服务会 NPE。改用不连服务的 PlayerController 直接渲染 AppRoot，
        // 界面代码与真机完全同一套。
        val controller = Robolectric.buildActivity(
            androidx.activity.ComponentActivity::class.java
        ).create().start().visible()
        val activity = controller.get()
        com.lin.xmly.ui.forceGlassFallback = true
        // 关动画：无限均衡器/转场会让 shadow looper 永不 idle，渲染测试挂死
        android.provider.Settings.Global.putFloat(
            activity.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f,
        )
        // 清掉其他测试留下的队列快照，避免恢复态触发真网络补队列。
        com.lin.xmly.data.QueueStore(activity).clear()
        val player = PlayerController(activity, connectService = false)
        val cookieStore = com.lin.xmly.data.CookieStore(activity)
        activity.setContent {
            XmlyTheme {
                AppRoot(
                    com.lin.xmly.api.XimalayaApi(cookieProvider = { cookieStore.cookie }),
                    cookieStore,
                    com.lin.xmly.data.HistoryStore(activity),
                    player,
                )
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val decor = activity.window.decorView

        val home = render(decor, "audit-01-home.png")
        val brightness = bottomBarBrightness(home)
        println("bottom bar brightness=$brightness")
        assertTrue("玻璃底栏不应是深灰大块，亮度=$brightness", brightness > 170)

        tap(decor, 540f, h - 150f) // 订阅 tab
        render(decor, "audit-02-subscriptions-logged-out.png")
        tap(decor, 900f, h - 150f) // 我的 tab
        render(decor, "audit-03-mine-logged-out.png")
        tap(decor, 180f, h - 150f) // 首页 tab
        render(decor, "audit-04-home-back.png")

        // 迷你播放器 + 底栏同屏，再点进播放页
        player.playQueue(
            listOf(Track(1, 1, "示例节目：玻璃底栏复检", 1800, 12345)),
            0, "示例专辑", null,
        )
        shadowOf(Looper.getMainLooper()).idle()
        val withMini = render(decor, "audit-04b-home-miniplayer.png")
        assertTrue("迷你播放器+底栏不应深灰", bottomBarBrightness(withMini) > 170)
        tap(decor, 540f, h - 330f) // 迷你播放器
        render(decor, "audit-04c-player-from-mini.png")
        // 播放页点「节目列表」进专辑页（2026-12-29 用户反馈此步闪退：
        // 专辑页在 backdrop 捕获层内又 drawBackdrop 同一层自引用）。
        tap(decor, 210f, h - 80f) // 节目列表格
        render(decor, "audit-04d-album-from-player.png")

        val tracks = (1..8).map {
            Track(it.toLong(), 1, "第${it}集 示例节目标题", 1800 + it * 60, 12345, isPaid = it == 3)
        }
        activity.setContent {
            XmlyTheme {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    AlbumScreen(SampleAlbums[0], tracks, false, null, currentTrackId = 2,
                        onBack = {}, onPlayTrack = {}, onLoadMore = {}, canLoadMore = true,
                        cachedIds = setOf(1L), downloadProgress = mapOf(3L to 0.45f),
                        onToggleDownload = {}, onBatchDownload = {}, onOpenComments = {})
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-05-album.png")

        activity.setContent {
            XmlyTheme {
                PlayerScreen(
                    PlayerController(activity, connectService = false),
                    onBack = {},
                    onOpenComments = {},
                    onToggleCacheCurrent = {},
                    onOpenAlbum = {},
                    onAddCurrentToPlaylist = {},
                    skipIntroSec = 47,
                    onSkipIntroSec = {},
                    skipOutroSec = 15,
                    onSkipOutroSec = {},
                )
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-06-player.png")

        // 播放页跳过片头片尾展开态（每本专辑独立，入口在功能面板下方）
        activity.setContent {
            XmlyTheme {
                PlayerScreen(
                    PlayerController(activity, connectService = false),
                    onBack = {},
                    onOpenComments = {},
                    onToggleCacheCurrent = {},
                    onOpenAlbum = {},
                    onAddCurrentToPlaylist = {},
                    skipIntroSec = 47,
                    onSkipIntroSec = {},
                    skipOutroSec = 15,
                    onSkipOutroSec = {},
                    skipInitiallyExpanded = true,
                )
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        swipeUp(decor)
        render(decor, "audit-06b-player-skip-expanded.png")

        activity.setContent {
            XmlyTheme {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    SubscriptionScreen(true, SampleAlbums, false, null, {}, {}, {})
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-07-subscriptions-logged-in.png")

        activity.setContent {
            XmlyTheme {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    MineScreen(
                        loggedIn = true,
                        profile = UserProfile(123456, "示例听友", null, true,
                            System.currentTimeMillis() + 23L * 24 * 3600 * 1000),
                        uid = "123456", qrImageBase64 = null, qrMessage = null,
                        onRefreshQr = {}, cookieDraft = "", onCookieDraftChange = {},
                        onSaveCookie = {}, onClearCookie = {}, onSync = {}, syncing = false,
                        subscriptions = SampleAlbums,
                        likedTracks = tracks.take(2),
                        following = listOf(Anchor(1, "示例主播", null, null, 12, 34567)),
                        history = listOf(HistoryItem(tracks[0], "示例专辑", null, 125000, 0)),
                        cloudHistory = listOf(
                            CloudHistoryItem(tracks[0], "示例专辑", null, 83, 0, "今天"),
                            CloudHistoryItem(tracks[1], "另一专辑", null, 3661, 0, "昨天"),
                        ),
                        onOpenAlbum = {}, onPlayTrack = { _, _, _, _ -> },
                        onClearHistory = {}, message = null,
                        themeMode = com.lin.xmly.data.ThemeMode.DARK, onThemeMode = {},
                        downloads = listOf(com.lin.xmly.data.CachedTrack(tracks[0], "示例专辑", null, 12_000_000, 0)),
                        downloadsTotalBytes = 12_000_000,
                        onPlayCached = {}, onDeleteCached = {}, onClearDownloads = {},
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-08-mine-logged-in.png")

        activity.setContent {
            XmlyTheme {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    HomeScreen(emptyList(), true, "搜索失败示例提示", {}, {})
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-09-home-loading-error.png")

        // 首页正在听/连续在听横滑卡（云端历史，不同专辑各一张）
        activity.setContent {
            XmlyTheme {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    HomeScreen(
                        SampleAlbums, false, null, {}, {},
                        cloudHistory = listOf(
                            CloudHistoryItem(
                                Track(11, 101, "我在风花雪月里等你 第277集", 720, 0),
                                "我在风花雪月里等你", null, 600, 0, "今天"),
                            CloudHistoryItem(
                                Track(12, 102, "明朝那些事儿 第16集", 5400, 0),
                                "明朝那些事儿(当年明月著 王更新播讲)", null, 83, 0, "昨天"),
                            CloudHistoryItem(
                                Track(13, 103, "大奉打更人 第1集", 1800, 0),
                                "大奉打更人", null, 0, 0, "更早"),
                        ),
                        onPlayHistory = { _, _, _, _ -> },
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-10-home-listening.png")

        // 搜索历史面板（聚焦搜索框且输入为空时展示；Robolectric 点按
        // 不聚焦 BasicTextField，直接渲染面板组件查词条换行/溢出）
        activity.setContent {
            XmlyTheme {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    androidx.compose.foundation.layout.Column(
                        Modifier.padding(horizontal = 20.dp)
                    ) {
                        SearchHistoryPanel(
                            history = listOf(
                                "明朝那些事儿", "三体广播剧", "郭德纲相声",
                                "一个很长很长的搜索词条用来检查换行", "BBC",
                                "大奉打更人", "盗墓笔记",
                            ),
                            onPick = {}, onRemove = {}, onClear = {},
                        )
                    }
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-10b-home-search-history.png")

        // 评论页
        val sampleComments = (1..6).map {
            CommentItem(it.toLong(), "听友$it", null,
                "这集讲得真好，细节拉满，听完还想再听一遍。", System.currentTimeMillis() - it * 3600_000L,
                likes = it * 128, replyCount = it * 3, region = "福建",
                isHighQuality = it == 1)
        }
        activity.setContent {
            XmlyTheme {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    CommentsScreen("示例专辑", sampleComments, 1234, false, null, true, {}, {})
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-11-comments.png")

        // 深色模式：首页 + 我的
        activity.setContent {
            XmlyTheme(dark = true) {
                AppRoot(
                    com.lin.xmly.api.XimalayaApi(cookieProvider = { cookieStore.cookie }),
                    cookieStore,
                    com.lin.xmly.data.HistoryStore(activity),
                    player,
                    themeMode = com.lin.xmly.data.ThemeMode.DARK,
                    onThemeMode = {},
                    downloadStore = com.lin.xmly.data.DownloadStore(activity),
                )
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val darkHome = render(decor, "audit-12-home-dark.png")
        val darkBrightness = bottomBarBrightness(darkHome)
        println("dark bottom bar brightness=$darkBrightness")
        assertTrue("深色底栏应为深色，亮度=$darkBrightness", darkBrightness < 110)
        tap(decor, 900f, h - 150f)
        render(decor, "audit-13-mine-dark.png")

        // 设置页（深色）：外观/音质/缓存/关于/检查更新/反馈
        activity.setContent {
            XmlyTheme(dark = true) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    SettingsScreen(
                        themeMode = com.lin.xmly.data.ThemeMode.DARK,
                        onThemeMode = {},
                        quality = com.lin.xmly.data.AudioQuality.HIGH,
                        onQuality = {},
                        downloadsCount = 2,
                        downloadsTotalBytes = 24_000_000,
                        onClearDownloads = {},
                        historyCount = 6,
                        onClearHistory = {},
                        versionName = "0.4.0",
                        onCheckUpdate = {},
                        onOpenFeedback = {},
                        cloudWritebackEnabled = true,
                        onCloudWritebackEnabled = {},
                        cloudWritebackStatus = "已同步到官方云端历史 · 上次 12-28 11:58",
                        onBack = {},
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-14-settings-dark.png")

        // 更新弹窗：模拟服务器有新版，渲染后点「以后再说」，
        // 再手动检查应能重新打开（推迟过的版本不能装不上）。
        val fakeUpdate = com.lin.xmly.update.TingyuUpdate.Info(
            versionCode = 9,
            versionName = "0.4.1",
            apkUrl = "http://47.96.86.180/api/v1/tingyu/download/tingyu-9.apk",
            changelog = "修复上一集下一集与自动下一集，基础功能全查。",
            force = false,
            sha256 = null,
            sizeBytes = 3_600_000,
        )
        XmlyColors.dark = false
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    com.lin.xmly.update.UpdateCheckOverlay(
                        manualCheckKey = 1,
                        fetchLatest = { fakeUpdate },
                        installedVersionCode = { 8L },
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle() // 先让 LaunchedEffect 跑起来
        Thread.sleep(500) // isDownloaded 走 IO 线程，shadow idle 等不到
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-15-update-available.png")
        tap(decor, 300f, 1370f) // 以后再说（左按钮）
        render(decor, "audit-15b-update-dismissed.png")
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    com.lin.xmly.update.UpdateCheckOverlay(
                        manualCheckKey = 2,
                        fetchLatest = { fakeUpdate },
                        installedVersionCode = { 8L },
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(500)
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-15c-update-manual-reopen.png")
        XmlyColors.dark = false

        // 设置页浅色（深色已在 audit-14）
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    SettingsScreen(
                        themeMode = com.lin.xmly.data.ThemeMode.LIGHT,
                        onThemeMode = {},
                        quality = com.lin.xmly.data.AudioQuality.STANDARD,
                        onQuality = {},
                        audioEffect = com.lin.xmly.data.AudioEffectPreset.VOCAL,
                        onAudioEffect = {},
                        downloadsCount = 0,
                        downloadsTotalBytes = 0,
                        onClearDownloads = {},
                        historyCount = 0,
                        onClearHistory = {},
                        versionName = "0.4.0",
                        onCheckUpdate = {},
                        onOpenFeedback = {},
                        onBack = {},
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-16-settings-light.png")

        // 评论加载失败：错误 + 重新加载入口必须可见
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    CommentsScreen(
                        "示例专辑", emptyList(), 0, false,
                        "评论加载失败，检查网络后重试", false, {}, {},
                        onRetry = {},
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-17-comments-error.png")

        // 评论加载更多失败：已有评论时错误与重试也不能藏起来
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    CommentsScreen(
                        "示例专辑", sampleComments, 1234, false,
                        "加载更多失败，检查网络后重试", true, {}, {},
                        onRetry = {},
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-17b-comments-loadmore-error.png")

        // 二维码过期：占位明确写已过期，不再假装生成中/可扫
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    MineScreen(
                        loggedIn = false,
                        profile = null,
                        uid = null,
                        qrImageBase64 = null,
                        qrMessage = "二维码已过期，点刷新重新生成",
                        qrExpired = true,
                        onRefreshQr = {}, cookieDraft = "", onCookieDraftChange = {},
                        onSaveCookie = {}, onClearCookie = {}, onSync = {}, syncing = false,
                        subscriptions = emptyList(),
                        likedTracks = emptyList(),
                        following = emptyList(),
                        history = emptyList(),
                        onOpenAlbum = {}, onPlayTrack = { _, _, _, _ -> },
                        onClearHistory = {}, message = null,
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-18-mine-qr-expired.png")
        XmlyColors.dark = false

        // 设置页滚到底：帮助与反馈入口 + 诊断日志开关（默认关）不能被浮层盖住
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    SettingsScreen(
                        themeMode = com.lin.xmly.data.ThemeMode.LIGHT,
                        onThemeMode = {},
                        quality = com.lin.xmly.data.AudioQuality.HIGH,
                        onQuality = {},
                        downloadsCount = 2,
                        downloadsTotalBytes = 24_000_000,
                        onClearDownloads = {},
                        historyCount = 6,
                        onClearHistory = {},
                        versionName = "0.4.0",
                        onCheckUpdate = {},
                        onOpenFeedback = {},
                        diagnosticsLogEnabled = false,
                        onDiagnosticsLogEnabled = {},
                        bottomInset = 220.dp,
                        onBack = {},
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        repeat(4) { swipeUp(decor) }
        render(decor, "audit-19-settings-light-bottom.png")

        // 反馈页（合并页，诊断日志记录中）：表单在上、我的反馈四态在下
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    FeedbackScreen(
                        feedbackDraft = "",
                        onSaveFeedback = {},
                        diagnosticsLogEnabled = true,
                        onDiagnosticsLogEnabled = {},
                        diagnosticsLogLines = 12,
                        initialMyFeedback = listOf(
                            com.lin.xmly.feedback.MyFeedback(9, "播放页点下一集没反应，重启后才好", "processing", 1798264800, 1798264900),
                            com.lin.xmly.feedback.MyFeedback(8, "首页封面加载不出来", "pending", 1798264700, 1798264700),
                            com.lin.xmly.feedback.MyFeedback(7, "深色模式底栏发灰", "fixed", 1798264600, 1798264650),
                            com.lin.xmly.feedback.MyFeedback(6, "希望加倍速到 3 倍", "rejected", 1798264500, 1798264550),
                        ),
                        bottomInset = 220.dp,
                        onBack = {},
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-19b-feedback-page.png")
        repeat(4) { swipeUp(decor) }
        render(decor, "audit-19c-feedback-my-feedback.png")

        // 反馈页我的反馈空状态（诊断日志默认关态一并看）
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    FeedbackScreen(
                        feedbackDraft = "",
                        onSaveFeedback = {},
                        diagnosticsLogEnabled = false,
                        onDiagnosticsLogEnabled = {},
                        initialMyFeedback = emptyList(),
                        bottomInset = 220.dp,
                        onBack = {},
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        repeat(4) { swipeUp(decor) }
        render(decor, "audit-19d-feedback-my-feedback-empty.png")

        // 小高度播放页：内容可滚动，底部功能面板等分格不溢出
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(
                    Modifier.fillMaxWidth().height(1400.dp)
                        .background(XmlyColors.Bg)
                ) {
                    PlayerScreen(
                        PlayerController(activity, connectService = false),
                        onBack = {},
                        onOpenComments = {},
                        onToggleCacheCurrent = {},
                        onOpenAlbum = {},
                        onAddCurrentToPlaylist = {},
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-20-player-compact.png")

        // 播放列表详情（跨专辑两集 + 正在播放高亮）与加入列表弹层
        val samplePlaylist = Playlist(
            id = 1, name = "睡前听", createdAtMs = 0, updatedAtMs = 0,
            items = listOf(
                PlaylistItem(
                    Track(11, 99, "明朝那些事儿 第21集", 1453, 0,
                        albumTitle = "明朝那些事儿"), 0,
                ),
                PlaylistItem(
                    Track(12, 100, "郭德纲相声精选", 1800, 0,
                        albumTitle = "德云社相声"), 0,
                ),
                PlaylistItem(
                    Track(13, 101, "三体 第一集", 1500, 0,
                        albumTitle = "三体全集"), 0,
                ),
            ),
        )
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    PlaylistDetailScreen(
                        playlist = samplePlaylist,
                        currentTrackId = 12,
                        onBack = {}, onPlayAll = {}, onPlayItem = {},
                        onRemoveItem = {}, onMoveItem = { _, _ -> },
                        onRename = {}, onDelete = {},
                        bottomInset = 220.dp,
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-21-playlist-detail.png")

        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    AddToPlaylistOverlay(
                        trackTitle = "明朝那些事儿 第21集",
                        playlists = listOf(
                            samplePlaylist,
                            Playlist(2, "通勤听", 0, 0, emptyList()),
                        ),
                        containsIds = setOf(1L),
                        message = null,
                        onPick = {}, onCreate = {}, onDismiss = {},
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-22-add-to-playlist.png")
        XmlyColors.dark = false

        // 关于页（仿 bdFun）：深色大图标版式 + 浅色滚到底
        activity.setContent {
            XmlyTheme(dark = true) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    AboutScreen(
                        versionName = "0.5.0", versionCode = 10,
                        updatedAtText = "2026年12月26日 12:26",
                        onCheckUpdate = {}, onOpenFeedback = {}, onBack = {},
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-23-about-dark.png")

        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    AboutScreen(
                        versionName = "0.5.0", versionCode = 10,
                        updatedAtText = "2026年12月26日 12:26",
                        onCheckUpdate = {}, onOpenFeedback = {},
                        bottomInset = 220.dp, onBack = {},
                    )
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        repeat(4) { swipeUp(decor) }
        render(decor, "audit-24-about-light-bottom.png")
        XmlyColors.dark = false

        // 赞赏页：浅色 + 深色（白卡保扫码对比度，码图整幅不裁）
        activity.setContent {
            XmlyTheme(dark = false) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    DonateScreen(bottomInset = 220.dp, onBack = {})
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-25-donate-light.png")

        activity.setContent {
            XmlyTheme(dark = true) {
                Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
                    DonateScreen(bottomInset = 220.dp, onBack = {})
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        render(decor, "audit-26-donate-dark.png")
        XmlyColors.dark = false
    }
}

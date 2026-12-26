package com.lin.xmly

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin.xmly.api.Album
import com.lin.xmly.api.Track
import com.lin.xmly.api.XimalayaApi
import com.lin.xmly.api.Anchor
import com.lin.xmly.api.CloudHistoryItem
import com.lin.xmly.api.QrLoginSession
import com.lin.xmly.api.UserProfile
import com.lin.xmly.data.CookieStore
import com.lin.xmly.data.DownloadStore
import com.lin.xmly.data.ThemeMode
import com.lin.xmly.data.ThemeStore
import com.lin.xmly.data.HistoryItem
import com.lin.xmly.data.LaunchReporter
import com.lin.xmly.data.HistoryStore
import com.lin.xmly.data.Playlist
import com.lin.xmly.data.PlaylistStore
import com.lin.xmly.data.SearchHistoryStore
import com.lin.xmly.data.SettingsStore
import com.lin.xmly.feedback.DiagnosticsLog
import com.lin.xmly.feedback.FeedbackClient
import com.lin.xmly.feedback.collectDiagnostics
import com.lin.xmly.player.PlayerController
import com.lin.xmly.update.UpdateCheckOverlay
import com.lin.xmly.ui.AlbumScreen
import com.lin.xmly.ui.CommentsScreen
import com.lin.xmly.ui.CoverImage
import com.lin.xmly.ui.GlassBar
import com.lin.xmly.ui.HomeScreen
import com.lin.xmly.ui.PlayPauseGlyph
import com.lin.xmly.ui.SkipGlyph
import com.lin.xmly.ui.pressClickable
import com.lin.xmly.ui.AddToPlaylistOverlay
import com.lin.xmly.ui.MineScreen
import com.lin.xmly.ui.PlayerScreen
import com.lin.xmly.ui.PlaylistDetailScreen
import com.lin.xmly.ui.AboutScreen
import com.lin.xmly.ui.DonateScreen
import com.lin.xmly.ui.FeedbackScreen
import com.lin.xmly.ui.SettingsScreen
import com.lin.xmly.ui.RouteMotion
import com.lin.xmly.ui.RouteTransition
import com.lin.xmly.ui.XmlyMotion
import com.lin.xmly.ui.SubscriptionScreen
import com.lin.xmly.api.Category
import com.lin.xmly.ui.XmlyColors
import com.lin.xmly.ui.XmlyRadius
import com.lin.xmly.ui.XmlyTheme
import com.lin.xmly.ui.XmlyType
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ContactsCircle
import top.yukonga.miuix.kmp.icon.extended.Favorites
import top.yukonga.miuix.kmp.icon.extended.Home

class MainActivity : ComponentActivity() {
    private lateinit var player: PlayerController
    /** AppRoot 注册：切回前台时重同步云端进度（节流在 AppRoot 内）。 */
    internal var foregroundSync: (() -> Unit)? = null

    override fun onResume() {
        super.onResume()
        foregroundSync?.invoke()
    }

    override fun onStart() {
        super.onStart()
        if (::player.isInitialized) player.setUiActive(true)
    }

    override fun onStop() {
        // 后台听书断点由 PlaybackService 存，界面 ticker 降频待命，
        // 不再每秒写 Compose 状态（2026-12-26 耗电审计）。
        if (::player.isInitialized) player.setUiActive(false)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settingsStore = SettingsStore(this)
        // 诊断日志开关默认关：关时不记录、不生成日志文件（旧残留清掉）；
        // 用户遇 Bug 打开后复现，提交反馈自动附带本次日志。
        DiagnosticsLog.init(this, settingsStore.diagnosticsLogEnabled)
        DiagnosticsLog.record("启动", "App 冷启动")
        // 媒体通知/超级岛需要通知权限（Android 13+ 运行时申请）；
        // 不申请的话后台播放没有通知卡，岛上也不会出现。
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        val cookieStore = CookieStore(this)
        val historyStore = HistoryStore(this)
        val themeStore = ThemeStore(this)
        val searchHistoryStore = SearchHistoryStore(this)
        val playlistStore = PlaylistStore(this)
        val downloadStore = DownloadStore(this, qualityProvider = { settingsStore.quality })
        val api = XimalayaApi(
            cookieProvider = { cookieStore.cookie },
            qualityProvider = { settingsStore.quality },
        )
        val packageInfo = runCatching {
            packageManager.getPackageInfo(packageName, 0)
        }.getOrNull()
        val appVersionName = packageInfo?.versionName.orEmpty()
        val appVersionCode = packageInfo?.longVersionCode ?: 0L
        val appUpdatedAt = packageInfo?.lastUpdateTime?.takeIf { it > 0 }?.let {
            java.text.SimpleDateFormat("yyyy年M月d日 HH:mm", java.util.Locale.CHINA)
                .format(java.util.Date(it))
        }.orEmpty()
        // 启动上报：冷启动报一次匿名 install_id + 版本 + 机型统计使用人数，
        // 失败静默不打扰（LaunchReporter 内部吞错）。旋转重建不重复报。
        if (savedInstanceState == null) {
            lifecycleScope.launch {
                LaunchReporter.report(
                    installId = settingsStore.feedbackInstallId,
                    versionName = appVersionName,
                    versionCode = appVersionCode,
                    model = android.os.Build.MODEL.orEmpty(),
                )
            }
        }
        player = PlayerController(this)
        // 离线缓存优先：命中本地文件直接播，断网也能听
        player.resolveUrl = { track ->
            val local = downloadStore.localUri(track.id)
            when {
                local == null -> api.resolvePlayUrl(track)
                downloadStore.cachedQuality(track.id) == settingsStore.quality -> local
                // 缓存是旧音质档：优先在线新档，断网/失败再兜底旧缓存。
                else -> try {
                    api.resolvePlayUrl(track)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    local
                }
            }
        }
        player.resumePositionFor = { track -> historyStore.positionFor(track.id) }
        player.onTrackStarted = { track, albumTitle, cover ->
            historyStore.record(track, albumTitle, cover)
        }
        var lastProgressSave = 0L
        player.onProgress = { track, position ->
            val now = System.currentTimeMillis()
            // 服务已每 5 秒存断点，界面这份只作兜底，降到 15 秒，
            // 避免两处同时解析/序列化整份历史 JSON 写 prefs。
            if (now - lastProgressSave > 15_000) {
                lastProgressSave = now
                historyStore.updatePosition(track.id, position)
            }
        }
        player.onPositionFlush = { track, position ->
            lastProgressSave = System.currentTimeMillis()
            // 暂停/seek/切集同步落盘，覆盖更新杀进程不丢断点。
            historyStore.updatePosition(track.id, position, durable = true)
        }
        player.onCachedFileError = { track -> downloadStore.delete(track.id) }
        setContent {
            var themeMode by remember { mutableStateOf(themeStore.mode) }
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // 状态栏图标随深浅切换，避免深色底上黑图标看不见
            val view = androidx.compose.ui.platform.LocalView.current
            androidx.compose.runtime.SideEffect {
                val window = (view.context as? android.app.Activity)?.window
                if (window != null) {
                    val controller = androidx.core.view.WindowCompat
                        .getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !dark
                    controller.isAppearanceLightNavigationBars = !dark
                }
            }
            XmlyTheme(dark = dark) {
                AppRoot(api, cookieStore, historyStore, player, themeMode,
                    onThemeMode = { themeMode = it; themeStore.mode = it },
                    downloadStore = downloadStore,
                    settingsStore = settingsStore,
                    searchHistoryStore = searchHistoryStore,
                    playlistStore = playlistStore,
                    appVersionName = appVersionName,
                    appVersionCode = appVersionCode,
                    appUpdatedAt = appUpdatedAt)
            }
        }
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}

private sealed interface Route {
    data object Home : Route
    data object Subscriptions : Route
    data object Mine : Route
    data class AlbumDetail(val album: Album, val returnTo: Route = Home) : Route
    data class Player(val returnTo: Route = Home) : Route
    data object Settings : Route
    data object About : Route
    data object Donate : Route
    /** 反馈页：Bug 提交 + 我的反馈进度合并一页，returnTo 是返回落点（设置/关于）。 */
    data class Feedback(val returnTo: Route = Settings) : Route
    /** 评论：albumId/trackId 二选一，returnTo 是返回落点。 */
    data class Comments(val title: String, val albumId: Long?, val trackId: Long?, val returnTo: Route) : Route
    /** 播放列表详情：只存 id，内容从 PlaylistStore 现读，改名/删集即时反映。 */
    data class PlaylistDetail(val playlistId: Long) : Route
}

private fun routeLabel(route: Route): String = when (route) {
    Route.Home -> "首页"
    Route.Subscriptions -> "订阅"
    Route.Mine -> "我的"
    is Route.AlbumDetail -> "专辑页"
    is Route.Player -> "播放页"
    Route.Settings -> "设置"
    Route.About -> "关于"
    Route.Donate -> "赞赏"
    is Route.Feedback -> "Bug 反馈"
    is Route.Comments -> "评论页"
    is Route.PlaylistDetail -> "播放列表"
}

@Composable
private fun MiniProgressLine(player: PlayerController) {
    val rawFraction = if (player.durationMs > 0) {
        (player.positionMs.toFloat() / player.durationMs).coerceIn(0f, 1f)
    } else 0f
    // positionMs 每秒跳一次，进度线用 950ms 线性补间走平滑
    val fraction by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = tween(950),
        label = "miniProgress",
    )
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp)
            .height(3.dp).clip(CircleShape)
            .background(XmlyColors.ChipBg)
    ) {
        Box(
            Modifier.fillMaxWidth(fraction).height(3.dp)
                .clip(CircleShape).background(XmlyColors.Accent)
        )
    }
}

@Composable
internal fun AppRoot(
    api: XimalayaApi, cookieStore: CookieStore, historyStore: HistoryStore, player: PlayerController,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeMode: ((ThemeMode) -> Unit)? = null,
    downloadStore: DownloadStore? = null,
    settingsStore: SettingsStore? = null,
    searchHistoryStore: SearchHistoryStore? = null,
    playlistStore: PlaylistStore? = null,
    appVersionName: String = "",
    appVersionCode: Long = 0,
    appUpdatedAt: String = "",
) {
    val scope = rememberCoroutineScope()
    var route by remember { mutableStateOf<Route>(Route.Home) }
    var tab by remember { mutableIntStateOf(0) }
    // 反馈附带「出问题时所在页面」：记最后一个非设置页
    var feedbackPage by remember { mutableStateOf("首页") }
    val appContext = androidx.compose.ui.platform.LocalContext.current
    // 页面转场方向（Motion.kt）：跳转时先定方向再换 route，
    // AnimatedContent 拿到新 route 时用对应 folmeSpring 播。
    var routeMotion by remember { mutableStateOf(RouteMotion.Fade) }
    fun navigate(to: Route, motion: RouteMotion) {
        routeMotion = motion
        route = to
        val label = routeLabel(to)
        DiagnosticsLog.record("页面", label)
        if (to != Route.Settings && to !is Route.Feedback) feedbackPage = label
        // 底栏高亮跟随落点，别从订阅开专辑返回后还亮着订阅却在首页。
        tab = when (to) {
            Route.Home -> 0
            Route.Subscriptions -> 1
            Route.Mine, Route.Settings, Route.About, Route.Donate, is Route.Feedback, is Route.PlaylistDetail -> 2
            is Route.AlbumDetail -> when (to.returnTo) {
                Route.Subscriptions -> 1
                Route.Mine -> 2
                else -> tab
            }
            else -> tab
        }
    }
    // 系统返回与界面返回同动画：播放器收起、专辑页退回来源页
    BackHandler(enabled = route is Route.Player) {
        navigate((route as Route.Player).returnTo, RouteMotion.PlayerCollapse)
    }
    BackHandler(enabled = route is Route.AlbumDetail) {
        navigate((route as Route.AlbumDetail).returnTo, RouteMotion.Pop)
    }
    BackHandler(enabled = route == Route.Settings) {
        navigate(Route.Mine, RouteMotion.Pop)
    }
    BackHandler(enabled = route == Route.About) {
        navigate(Route.Settings, RouteMotion.Pop)
    }
    BackHandler(enabled = route == Route.Donate) {
        navigate(Route.Settings, RouteMotion.Pop)
    }
    BackHandler(enabled = route is Route.Feedback) {
        navigate((route as Route.Feedback).returnTo, RouteMotion.Pop)
    }
    BackHandler(enabled = route is Route.Comments) {
        navigate((route as Route.Comments).returnTo, RouteMotion.Pop)
    }
    BackHandler(enabled = route is Route.PlaylistDetail) {
        navigate(Route.Mine, RouteMotion.Pop)
    }

    // 首页真推荐流/真分类：启动拉 guessYouLike + allCategory，
    // 不再用写死示例专辑（2026-12-26 lin 批准真推荐流替示例精选）。
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var recommendedAlbums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var homeCategories by remember { mutableStateOf<List<Category>>(emptyList()) }
    var homeFeedTitle by remember { mutableStateOf("为你推荐") }
    var homeLoading by remember { mutableStateOf(true) }
    var homeMessage by remember { mutableStateOf<String?>(null) }

    var detailAlbum by remember { mutableStateOf<Album?>(null) }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var detailLoading by remember { mutableStateOf(false) }
    var detailMessage by remember { mutableStateOf<String?>(null) }

    var cookieDraft by remember { mutableStateOf("") }
    var cookieValidating by remember { mutableStateOf(false) }
    var mineMessage by remember { mutableStateOf<String?>(null) }
    var loggedIn by remember { mutableStateOf(cookieStore.isLoggedIn) }
    var profile by remember { mutableStateOf<UserProfile?>(null) }
    var subscriptions by remember { mutableStateOf<List<Album>>(emptyList()) }
    var likedTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var following by remember { mutableStateOf<List<Anchor>>(emptyList()) }
    var history by remember { mutableStateOf(historyStore.list()) }
    // 先用上次同步的云端缓存垫底：更新/重开后网络还没回来时
    // 继续收听也不空白/不回退，同步成功后再刷新成最新。
    var cloudHistory by remember {
        mutableStateOf(
            if (cookieStore.isLoggedIn) historyStore.cloudHistoryCache() else emptyList()
        )
    }
    var lastAccountSyncAt by remember { mutableStateOf(0L) }
    var cloudHistoryMessage by remember { mutableStateOf<String?>(null) }
    var syncing by remember { mutableStateOf(false) }
    var subscriptionMessage by remember { mutableStateOf<String?>(null) }
    var qrSession by remember { mutableStateOf<QrLoginSession?>(null) }
    var qrMessage by remember { mutableStateOf<String?>(null) }
    var qrExpired by remember { mutableStateOf(false) }
    var cookieValidationGeneration by remember { mutableIntStateOf(0) }
    var detailPage by remember { mutableIntStateOf(1) }
    var canLoadMoreTracks by remember { mutableStateOf(false) }
    // 播放队列分页状态：与专辑页 tracks 分开，历史单集也能补齐同专辑队列，
    // 且播到已加载末尾时自动接下一页，不在第 100 集断掉上一/下一集。
    var queueAlbumId by remember { mutableStateOf(0L) }
    var queueNextPage by remember { mutableIntStateOf(2) }
    var queueHasMore by remember { mutableStateOf(false) }
    var queuePageLoading by remember { mutableStateOf(false) }
    var queueGeneration by remember { mutableIntStateOf(0) }
    // 异步代次：慢响应不能盖掉用户已经切走的新页面/新搜索/新登录态。
    var searchGeneration by remember { mutableIntStateOf(0) }
    var detailGeneration by remember { mutableIntStateOf(0) }
    var commentsGeneration by remember { mutableIntStateOf(0) }
    var syncGeneration by remember { mutableIntStateOf(0) }
    var qrGeneration by remember { mutableIntStateOf(0) }
    var homeKeyword by remember { mutableStateOf("") }
    var searchHistory by remember {
        mutableStateOf(searchHistoryStore?.list() ?: emptyList())
    }
    var homeChannel by remember { mutableIntStateOf(0) }
    var manualUpdateCheck by remember { mutableIntStateOf(0) }
    // 播放列表（本机）：列表快照 + 加入弹层的目标曲目
    var playlists by remember { mutableStateOf(playlistStore?.list() ?: emptyList()) }
    var addToPlaylistTrack by remember { mutableStateOf<Track?>(null) }
    var addToPlaylistAlbumTitle by remember { mutableStateOf<String?>(null) }
    var addToPlaylistCover by remember { mutableStateOf<String?>(null) }
    var playlistMessage by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = addToPlaylistTrack != null) {
        addToPlaylistTrack = null
        playlistMessage = null
    }
    var playRequestGeneration by remember { mutableIntStateOf(0) }
    var bottomOverlayHeight by remember { mutableStateOf(190.dp) }

    var audioQuality by remember {
        mutableStateOf(settingsStore?.quality ?: com.lin.xmly.data.AudioQuality.HIGH)
    }
    // 诊断日志开关（默认关）：设置页与反馈页共用同一状态，切换即持久化
    // 并同步 DiagnosticsLog（开=清旧开始记录，关=停记并删日志）。
    var diagnosticsLogEnabled by remember {
        mutableStateOf(settingsStore?.diagnosticsLogEnabled ?: DiagnosticsLog.enabled)
    }
    fun setDiagnosticsLogEnabled(value: Boolean) {
        diagnosticsLogEnabled = value
        settingsStore?.diagnosticsLogEnabled = value
        DiagnosticsLog.setEnabled(value)
    }
    var comments by remember { mutableStateOf<List<com.lin.xmly.api.CommentItem>>(emptyList()) }
    var commentsTotal by remember { mutableIntStateOf(0) }
    var commentsLoading by remember { mutableStateOf(false) }
    var commentsMessage by remember { mutableStateOf<String?>(null) }
    var commentsPage by remember { mutableIntStateOf(1) }
    var commentsHasMore by remember { mutableStateOf(false) }
    fun loadComments(target: Route.Comments, page: Int) {
        if (page > 1 && commentsLoading) return
        val generation = if (page == 1) ++commentsGeneration else commentsGeneration
        scope.launch {
            commentsLoading = true
            if (page == 1) { comments = emptyList(); commentsMessage = null }
            runCatching {
                when {
                    target.trackId != null -> api.trackComments(target.trackId, page)
                    target.albumId != null -> api.albumComments(target.albumId, page)
                    else -> throw IllegalStateException("没有可看评论的内容")
                }
            }.onSuccess { result ->
                if (generation != commentsGeneration) return@onSuccess
                comments = if (page == 1) result.comments
                    else (comments + result.comments).distinctBy { it.id }
                commentsTotal = result.total
                commentsHasMore = result.hasMore
                commentsPage = page
                if (comments.isEmpty()) commentsMessage = null
            }.onFailure {
                if (generation == commentsGeneration) {
                    commentsMessage = it.message ?: "评论加载失败，稍后再试"
                }
            }
            if (generation == commentsGeneration) commentsLoading = false
        }
    }

    fun openComments(title: String, albumId: Long?, trackId: Long?, returnTo: Route) {
        val target = Route.Comments(title, albumId, trackId, returnTo)
        navigate(target, RouteMotion.Push)
        loadComments(target, 1)
    }

    fun toggleDownload(track: Track, albumTitle: String, cover: String?) {
        val store = downloadStore ?: return
        when {
            store.isDownloading(track.id) -> store.cancel(track.id)
            store.isCached(track.id) -> store.delete(track.id)
            else -> store.download(track, albumTitle, cover) { api.resolvePlayUrl(it) }
        }
    }

    player.onError = { homeMessage = it }

    fun loadNextQueuePage() {
        if (queuePageLoading || !queueHasMore || queueAlbumId <= 0) return
        val generation = queueGeneration
        val albumId = queueAlbumId
        val page = queueNextPage
        queuePageLoading = true
        scope.launch {
            var more: List<Track>? = null
            var failure: Throwable? = null
            // 瞬时网络抖动自动重试一次；仍失败保留 hasMore，用户再点
            // 下一集还能重试，不能把队列永久判死。
            for (attempt in 0..1) {
                val result = runCatching { api.albumTracks(albumId, page = page) }
                more = result.getOrNull()
                failure = result.exceptionOrNull()
                if (more != null) break
                if (attempt == 0) delay(600)
            }
            if (generation == queueGeneration) {
                if (more != null && player.currentTrack?.albumId == albumId) {
                    queueNextPage = page + 1
                    queueHasMore = more.size >= 100
                    player.appendQueue(more, queueHasMore)
                } else if (more == null) {
                    homeMessage = "下一页节目加载失败：${failure?.message ?: "检查网络后点下一集重试"}"
                    player.setQueueAvailability(hasMore = true)
                }
                queuePageLoading = false
            }
        }
    }
    player.onQueueNearEnd = { loadNextQueuePage() }

    fun startQueue(
        tracks: List<Track>,
        index: Int,
        albumId: Long,
        albumTitle: String,
        cover: String?,
        nextPage: Int,
        hasMore: Boolean,
        contextLoading: Boolean = false,
        startPositionMs: Long? = null,
    ) {
        queueGeneration++
        playRequestGeneration++
        queueAlbumId = albumId
        queueNextPage = nextPage
        queueHasMore = hasMore
        queuePageLoading = false
        player.playQueue(
            tracks, index, albumTitle, cover,
            contextLoading = contextLoading, hasMore = hasMore,
            startPositionMs = startPositionMs,
        )
    }

    fun refreshPlaylists() {
        playlists = playlistStore?.list() ?: emptyList()
    }

    /**
     * 播放列表连播：整个列表就是队列（跨专辑），上一/下一集与
     * 播完自动下一集走现有队列逻辑；albumId 传 0 不触发专辑分页补齐。
     */
    fun playPlaylist(playlist: Playlist, startIndex: Int, shuffle: Boolean) {
        val items = playlist.items
        if (items.isEmpty()) return
        val ordered = if (shuffle) items.shuffled() else items
        val index = if (shuffle) 0 else startIndex.coerceIn(0, ordered.lastIndex)
        val first = ordered[index].track
        startQueue(
            ordered.map { it.track }, index, albumId = 0,
            albumTitle = first.albumTitle ?: playlist.name,
            cover = first.coverUrl,
            nextPage = 1, hasMore = false,
        )
        history = historyStore.list()
    }

    fun openAddToPlaylist(track: Track, albumTitle: String?, cover: String?) {
        addToPlaylistTrack = track
        addToPlaylistAlbumTitle = albumTitle
        addToPlaylistCover = cover
        playlistMessage = null
        refreshPlaylists()
    }

    /**
     * 历史/继续收听/喜欢/缓存都是单集入口：先立即播当前集，再后台按
     * albumId 分页定位这一集并接回完整队列。旧版只传单集，播放页
     * 上一/下一集永远无反应。
     */
    fun playTrackInAlbum(
        track: Track,
        albumTitle: String,
        cover: String?,
        startPlayback: Boolean = true,
        startPositionMs: Long? = null,
    ) {
        val detail = detailAlbum
        if (startPlayback && track.albumId > 0 && detail?.id == track.albumId) {
            val index = tracks.indexOfFirst { it.id == track.id }
            if (index >= 0) {
                startQueue(
                    tracks, index, track.albumId, albumTitle, cover,
                    nextPage = detailPage + 1, hasMore = canLoadMoreTracks,
                    startPositionMs = startPositionMs,
                )
                return
            }
        }
        if (startPlayback) {
            startQueue(
                listOf(track), 0, track.albumId, albumTitle, cover,
                nextPage = 1, hasMore = false, contextLoading = track.albumId > 0,
                startPositionMs = startPositionMs,
            )
        } else {
            // 从仍在运行的播放服务恢复当前集：只补队列，不重播打断。
            queueGeneration++
            queueAlbumId = track.albumId
            queueNextPage = 1
            queueHasMore = false
            queuePageLoading = false
        }
        if (track.albumId <= 0) {
            if (!startPlayback) {
                player.setQueueAvailability(contextLoading = false, hasMore = false)
            }
            return
        }
        val generation = queueGeneration
        scope.launch {
            val collected = mutableListOf<Track>()
            var page = 1
            var found = false
            var hasMore = false
            var failure: Throwable? = null
            // 上限 50 页（5000 集）防异常专辑无限翻页；正常有声书远低于此。
            while (page <= 50 && !found) {
                var list: List<Track>? = null
                for (attempt in 0..1) {
                    val result = runCatching { api.albumTracks(track.albumId, page = page) }
                    list = result.getOrNull()
                    failure = result.exceptionOrNull()
                    if (list != null) break
                    if (attempt == 0) delay(600)
                }
                if (list == null || list.isEmpty()) break
                collected += list
                if (list.any { it.id == track.id }) {
                    found = true
                    hasMore = list.size >= 100
                    if (generation == queueGeneration) queueNextPage = page + 1
                } else if (list.size < 100) {
                    break
                } else {
                    page++
                }
            }
            if (generation != queueGeneration || player.currentTrack?.id != track.id) {
                return@launch
            }
            if (found) {
                queueAlbumId = track.albumId
                queueHasMore = hasMore
                if (!player.attachQueue(collected, track.id, hasMore)) {
                    queueHasMore = false
                    player.setQueueAvailability(contextLoading = false, hasMore = false)
                }
            } else {
                queueHasMore = false
                player.setQueueAvailability(contextLoading = false, hasMore = false)
                if (failure != null) {
                    homeMessage = "同专辑节目加载失败，上一/下一集暂时不可用：" +
                        (failure.message ?: "检查网络后重新点这一集")
                }
            }
        }
    }

    // Activity 重建后服务还在播：恢复当前集并补齐同专辑队列。
    player.onSessionRestored = { track ->
        playTrackInAlbum(
            track,
            track.albumTitle.orEmpty(),
            track.coverUrl,
            startPlayback = false,
        )
    }

    /** 给缺封面的专辑用详情接口回填真封面（并发、失败保留原样）。 */
    suspend fun enrichCovers(list: List<Album>): List<Album> = coroutineScope {
        list.map { album ->
            async {
                if (!album.coverUrl.isNullOrBlank()) album
                else {
                    // 三层兜底：详情封面 → 按标题搜同 ID 专辑封面 →
                    // 第一集曲目封面。任一接口字段变化都不至于全占位。
                    val detail = runCatching { api.albumDetail(album.id) }.getOrNull()
                    val cover = detail?.coverUrl?.takeIf { it.isNotBlank() }
                        ?: runCatching { api.searchAlbums(album.title, rows = 10) }.getOrNull()
                            ?.firstOrNull { it.id == album.id }?.coverUrl
                            ?.takeIf { it.isNotBlank() }
                        ?: runCatching { api.albumTracks(album.id, pageSize = 1) }.getOrNull()
                            ?.firstOrNull()?.coverUrl?.takeIf { it.isNotBlank() }
                    if (cover == null) album else album.copy(
                        coverUrl = cover,
                        anchorName = album.anchorName ?: detail?.anchorName,
                        intro = album.intro ?: detail?.intro,
                        playCount = if (album.playCount > 0) album.playCount
                            else detail?.playCount ?: 0,
                        trackCount = if (album.trackCount > 0) album.trackCount
                            else detail?.trackCount ?: 0,
                    )
                }
            }
        }.awaitAll()
    }

    /**
     * 首页真推荐流：guessYouLike（登录带 Cookie 个性化）；空/失败时
     * 用官网首页分类推荐卡 getRecommend 兜底，仍是真数据不回示例。
     * 分类列表与推荐并发拉，频道栏随之变成真分类。
     */
    var selectChannelAction: ((Int) -> Unit)? = null

    fun loadHomeFeed() {
        val generation = ++searchGeneration
        scope.launch {
            homeLoading = true; homeMessage = null
            val categoriesDeferred = async { runCatching { api.categories() } }
            var failure: Throwable? = null
            var result = runCatching { api.recommendedAlbums() }
                .onFailure { failure = it }.getOrNull().orEmpty()
            if (result.isEmpty()) {
                result = runCatching { api.exploreRecommendAlbums() }
                    .onFailure { if (failure == null) failure = it }
                    .getOrNull().orEmpty()
            }
            val cats = categoriesDeferred.await().getOrNull().orEmpty()
            if (generation != searchGeneration) return@launch
            if (cats.isNotEmpty()) homeCategories = cats
            if (homeChannel > 0 && homeKeyword.isBlank() &&
                homeCategories.getOrNull(homeChannel - 1) != null &&
                albums.isEmpty()
            ) {
                homeLoading = false
                selectChannelAction?.invoke(homeChannel)
                return@launch
            }
            if (result.isNotEmpty()) {
                recommendedAlbums = result
                if (homeChannel == 0 && homeKeyword.isBlank()) {
                    albums = result
                    homeFeedTitle = "为你推荐"
                }
            } else if (homeChannel == 0 && homeKeyword.isBlank()) {
                albums = emptyList()
                homeMessage = (failure?.message ?: "推荐加载失败") + "，点「推荐」重试"
            }
            homeLoading = false
        }
    }

    /** 频道切换：0=真推荐流，其余=真分类专辑（category/v2/albums）。 */
    fun selectChannel(index: Int) {
        homeChannel = index
        homeKeyword = ""
        if (index == 0) {
            homeFeedTitle = "为你推荐"
            if (recommendedAlbums.isNotEmpty()) {
                searchGeneration++
                albums = recommendedAlbums; homeMessage = null; homeLoading = false
            } else {
                loadHomeFeed()
            }
            return
        }
        val category = homeCategories.getOrNull(index - 1) ?: run {
            // 分类还没拉回来就点了占位频道：先补拉，回来再切
            loadHomeFeed()
            return
        }
        val generation = ++searchGeneration
        homeFeedTitle = category.title
        scope.launch {
            homeLoading = true; homeMessage = null
            runCatching { api.categoryAlbums(category.id) }
                .onSuccess { result ->
                    if (generation != searchGeneration) return@onSuccess
                    albums = result
                    if (result.isEmpty()) homeMessage = "这个分类暂时没有专辑，换个频道看看"
                }
                .onFailure {
                    if (generation == searchGeneration) {
                        albums = emptyList()
                        homeMessage = it.message ?: "分类加载失败，点频道重试"
                    }
                }
            if (generation == searchGeneration) homeLoading = false
        }
    }

    selectChannelAction = ::selectChannel

    fun search(keyword: String, recordHistory: Boolean = true) {
        if (keyword.isBlank()) { // 清空搜索回当前频道真数据
            selectChannel(homeChannel)
            return
        }
        // 只记用户在搜索框主动提交的词；点主播名跳转不记。
        if (recordHistory) {
            searchHistoryStore?.let { searchHistory = it.record(keyword) }
        }
        val generation = ++searchGeneration
        homeFeedTitle = "搜索结果"
        scope.launch {
            homeLoading = true; homeMessage = null
            runCatching { api.searchAlbums(keyword) }
                .onSuccess { result ->
                    if (generation != searchGeneration) return@onSuccess
                    if (result.isEmpty()) {
                        // 空结果不能留着上一轮列表冒充这次搜索结果。
                        albums = emptyList()
                        homeMessage = "没搜到，换个关键词试试"
                    } else {
                        albums = result
                        // 搜索接口偶尔不给封面字段：前几张大卡缺图就回填，
                        // 回来时若用户已换频道/关键词则不覆盖当前列表。
                        if (result.take(8).any { it.coverUrl.isNullOrBlank() }) {
                            val ids = result.map { it.id }
                            scope.launch {
                                val enriched = enrichCovers(result.take(8)) + result.drop(8)
                                if (generation == searchGeneration &&
                                    albums.map { it.id } == ids) albums = enriched
                            }
                        }
                    }
                }
                .onFailure {
                    if (generation == searchGeneration) {
                        albums = emptyList()
                        homeMessage = it.message ?: "搜索失败"
                    }
                }
            if (generation == searchGeneration) homeLoading = false
        }
    }

    fun playAlbum(album: Album) {
        val request = ++playRequestGeneration
        scope.launch {
            val cover = album.coverUrl?.takeIf { it.isNotBlank() }
                ?: runCatching { api.albumDetail(album.id).coverUrl }.getOrNull()
            runCatching { api.albumTracks(album.id) }
                .onSuccess { list ->
                    if (request != playRequestGeneration) return@onSuccess
                    if (list.isEmpty()) homeMessage = "这个专辑暂时没有可播的节目"
                    else startQueue(
                        list, 0, album.id, album.title, cover,
                        nextPage = 2, hasMore = list.size >= 100,
                    )
                }
                .onFailure {
                    if (request == playRequestGeneration) {
                        homeMessage = it.message ?: "播放失败"
                    }
                }
        }
    }

    fun openAlbum(album: Album, returnToOverride: Route? = null) {
        val returnTo = returnToOverride ?: when (route) {
            Route.Subscriptions -> Route.Subscriptions
            Route.Mine -> Route.Mine
            else -> Route.Home
        }
        val generation = ++detailGeneration
        detailAlbum = album
        tracks = emptyList()
        detailPage = 1
        canLoadMoreTracks = false
        detailMessage = null
        navigate(Route.AlbumDetail(album, returnTo), RouteMotion.Push)
        scope.launch {
            detailLoading = true
            runCatching { api.albumDetail(album.id) }
                .onSuccess { if (generation == detailGeneration) detailAlbum = it }
            runCatching { api.albumTracks(album.id) }
                .onSuccess {
                    if (generation != detailGeneration) return@onSuccess
                    tracks = it
                    canLoadMoreTracks = it.size >= 100
                    if (it.isEmpty()) {
                        detailMessage = "曲目列表为空，这个专辑可能已下架或需要登录后查看"
                    }
                }
                .onFailure {
                    if (generation == detailGeneration) {
                        detailMessage = it.message ?: "曲目加载失败"
                    }
                }
            if (generation == detailGeneration) detailLoading = false
        }
    }


    fun refreshHistory() { history = historyStore.list() }

    // 自动下一集/切集后本机历史已写入，界面状态也要跟上（设置条数等）。
    androidx.compose.runtime.LaunchedEffect(player.currentTrack?.id) {
        if (player.currentTrack != null) {
            delay(300)
            refreshHistory()
        }
    }
    // 播放中每 15 秒刷一次本机历史状态，继续收听断点不一直停在旧位置。
    // 不在组合里读 positionMs 当 key：旧版 AppRoot 每秒因进度变化
    // 整体重组，首页/底栏跟着每秒重画（2026-12-26 性能审计）。
    androidx.compose.runtime.LaunchedEffect(player.currentTrack?.id, player.isPlaying) {
        if (player.currentTrack != null && player.isPlaying) {
            while (true) {
                delay(15_000)
                refreshHistory()
            }
        }
    }

    fun refreshQr() {
        val generation = ++qrGeneration
        scope.launch {
            if (qrSession == null) qrMessage = "正在生成二维码…"
            runCatching { api.createQrLogin() }
                .onSuccess {
                    if (generation != qrGeneration) return@onSuccess
                    qrSession = it
                    qrExpired = false
                    qrMessage = "用喜马拉雅 App 扫码并确认"
                }
                .onFailure {
                    if (generation != qrGeneration) return@onFailure
                    val old = qrSession
                    if (old != null && System.currentTimeMillis() < old.expiresAtMs) {
                        // 刷新失败但旧码还没过期：保留旧码，别把能扫的码弄没。
                        qrMessage = "刷新失败，当前二维码还能扫；或稍后再刷新"
                    } else {
                        qrSession = null
                        qrExpired = true
                        qrMessage = it.message ?: "二维码生成失败，请重试"
                    }
                }
        }
    }

    fun syncAccount(showMessage: Boolean = true) {
        if (!cookieStore.isLoggedIn) return
        // 非手动同步（切 tab/回前台）60 秒内只跑一次：一次同步最多
        // 30+ 个分页请求，反复切 tab 不该反复全量拉（耗电审计）。
        // 手动点同步/刷新（showMessage=true）不受节流。
        if (!showMessage && lastAccountSyncAt > 0 &&
            System.currentTimeMillis() - lastAccountSyncAt < 60_000
        ) return
        if (syncing && !showMessage) return
        val generation = ++syncGeneration
        lastAccountSyncAt = System.currentTimeMillis()
        scope.launch {
            syncing = true
            // 云端历史与订阅/喜欢/关注并行拉：旧版串行且历史排最后，
            // 前面任一接口慢/超时，听书进度就迟迟不同步甚至被拖没。
            val cloudDeferred = async { runCatching { api.myAllCloudHistory() } }
            val userResult = runCatching { api.currentUser() }
            if (generation != syncGeneration) return@launch
            val user = userResult.getOrNull()
            if (user == null && userResult.exceptionOrNull() == null) {
                // 明确 401 才是登录失效；网络失败不打回登录页（见下）。
                loggedIn = false
                profile = null
                cloudHistory = emptyList()
                historyStore.clearCloudHistory()
                mineMessage = "登录已失效，请重新扫码登录"
                refreshQr()
                syncing = false
                return@launch
            }
            if (user != null) {
                profile = user
                loggedIn = true
            }
            val subsDeferred = async { runCatching { api.myAllSubscriptions() } }
            val likesDeferred = async { runCatching { api.myAllLikedTracks() } }
            val followsDeferred = async {
                if (user != null) runCatching { api.myAllFollowing(user.uid) }
                else Result.failure(IllegalStateException("账号同步失败"))
            }
            val cloudHist = cloudDeferred.await()
            val subs = subsDeferred.await()
            val likes = likesDeferred.await()
            val follows = followsDeferred.await()
            if (generation != syncGeneration) return@launch
            subs.onSuccess { subscriptions = it }
            likes.onSuccess { likedTracks = it }
            follows.onSuccess { following = it }
            cloudHist.onSuccess {
                cloudHistory = it
                cloudHistoryMessage = null
                // 缓存 + 合并进本机断点：下次更新/重开先显示这份，
                // 从专辑页直接点集也按云端断点续播。
                historyStore.saveCloudHistory(it)
                historyStore.mergeCloud(it)
                refreshHistory()
            }.onFailure {
                // 同步失败保留缓存显示，只在「我的」说明，不把进度清空。
                cloudHistoryMessage = "云端历史同步失败：${it.message ?: "稍后再试"}"
            }
            val failures = listOf(
                "订阅" to subs, "喜欢" to likes, "关注" to follows,
            ).mapNotNull { (label, result) ->
                result.exceptionOrNull()?.let { "$label（${it.message ?: "失败"}）" }
            }
            subscriptionMessage = failures.firstOrNull()?.let { "同步失败：$it" }
            if (showMessage) {
                mineMessage = if (user == null) {
                    "同步失败：${userResult.exceptionOrNull()?.message ?: "检查网络后重试"}"
                } else if (failures.isEmpty() && cloudHistoryMessage == null) {
                    "已同步：订阅 ${subscriptions.size}、喜欢 ${likedTracks.size}、关注 ${following.size}、历史 ${cloudHistory.size}"
                } else {
                    "账号已登录，部分同步失败：" +
                        (failures + listOfNotNull(cloudHistoryMessage?.let { "云端历史" }))
                            .joinToString("、")
                }
            }
            syncing = false
        }
    }

    // 切回前台重同步：旧版只在冷启动同步一次，在官方 App 听完
    // 切回来、或更新后从后台恢复，进度都停在旧值。60 秒节流。
    androidx.compose.runtime.SideEffect {
        (appContext as? MainActivity)?.foregroundSync = {
            if (cookieStore.isLoggedIn &&
                System.currentTimeMillis() - lastAccountSyncAt > 60_000
            ) {
                syncAccount(showMessage = false)
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        loadHomeFeed()
        if (cookieStore.isLoggedIn) syncAccount(showMessage = false)
        // 未登录不在启动时生成二维码：旧版一开 App 就生成并每 2 秒
        // 轮询扫码状态，用户在首页/后台听书也一直发网络请求
        // （2026-12-26 耗电审计）。进「我的」登录区才生成+轮询。
    }

    androidx.compose.runtime.LaunchedEffect(route, loggedIn) {
        if (route == Route.Mine && !loggedIn &&
            (qrSession == null || qrExpired ||
                System.currentTimeMillis() >= (qrSession?.expiresAtMs ?: 0))
        ) refreshQr()
    }

    androidx.compose.runtime.LaunchedEffect(qrSession?.qrId, loggedIn, route) {
        val session = qrSession ?: return@LaunchedEffect
        if (loggedIn || route != Route.Mine) return@LaunchedEffect
        while (System.currentTimeMillis() < session.expiresAtMs) {
            delay(2000)
            val cookie = runCatching { api.checkQrLogin(session.qrId) }.getOrNull()
            if (!cookie.isNullOrBlank()) {
                // 先验证 Cookie 真能拿到当前用户，再宣布登录成功；
                // 半截 Cookie 直接存下会让界面假登录、同步全失败。
                qrMessage = "扫码确认成功，正在验证登录…"
                val user = runCatching { api.currentUser(cookie) }.getOrNull()
                if (user == null) {
                    qrSession = null
                    qrExpired = true
                    qrMessage = "登录验证失败，请刷新二维码重新扫码"
                    return@LaunchedEffect
                }
                cookieValidationGeneration++
                cookieStore.cookie = cookie
                loggedIn = true
                profile = user
                qrSession = null
                qrExpired = false
                qrMessage = null
                mineMessage = "扫码登录成功，正在同步账号…"
                syncAccount()
                if (homeChannel == 0) loadHomeFeed()
                return@LaunchedEffect
            }
        }
        if (!loggedIn && qrSession?.qrId == session.qrId) {
            // 过期码不能继续以可扫的样子留在界面上。
            qrSession = null
            qrExpired = true
            qrMessage = "二维码已过期，点刷新重新生成"
        }
    }

    fun loadMoreTracks() {
        val album = detailAlbum ?: return
        if (detailLoading || !canLoadMoreTracks) return
        val generation = detailGeneration
        scope.launch {
            detailLoading = true
            val nextPage = detailPage + 1
            runCatching { api.albumTracks(album.id, page = nextPage) }
                .onSuccess { more ->
                    if (generation != detailGeneration) return@onSuccess
                    val merged = (tracks + more).distinctBy { it.id }
                    canLoadMoreTracks = more.size >= 100
                    tracks = merged
                    detailPage = nextPage
                    // 正在播这个专辑时，手动加载的曲目也要接进播放队列，
                    // 否则界面看得到下一集、播放页却切不过去。
                    if (queueAlbumId == album.id &&
                        player.currentTrack?.albumId == album.id
                    ) {
                        queueNextPage = nextPage + 1
                        queueHasMore = more.size >= 100
                        player.appendQueue(merged, queueHasMore)
                    }
                    if (more.isEmpty()) detailMessage = "已经到底了"
                }
                .onFailure {
                    if (generation == detailGeneration) {
                        detailMessage = it.message ?: "加载更多失败"
                    }
                }
            if (generation == detailGeneration) detailLoading = false
        }
    }

    // 真 backdrop 玻璃：内容层被 layerBackdrop 捕获，浮动的迷你播放器/
    // 底栏用 drawBackdrop 采样这层做实时模糊，滚动时透出底下内容。
    // 捕获层内必须有不透明底色：父容器背景不在捕获范围内，透明区域
    // 模糊后是深灰（真机底栏深灰大块+白卡白条的根源，2026-12-26）；
    // 0.9.4 无 backgroundColor 参数，靠下面捕获层内的 background(Bg)。
    val backdrop = rememberLayerBackdrop()
    val overlayDensity = androidx.compose.ui.platform.LocalDensity.current
    Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
          Box(Modifier.fillMaxSize().background(XmlyColors.Bg)) {
           RouteTransition(targetState = route, motion = routeMotion,
               modifier = Modifier.fillMaxSize()) { currentRoute ->
            when (val r = currentRoute) {
                Route.Home -> HomeScreen(
                    albums, homeLoading, homeMessage, { search(it) }, ::openAlbum,
                    continueLabel = (cloudHistory.firstOrNull()?.albumTitle
                        ?: history.firstOrNull()?.albumTitle)
                        ?.takeIf { it.isNotBlank() }?.take(8),
                    onPlayAlbum = ::playAlbum,
                    cloudHistory = cloudHistory,
                    history = history,
                    onPlayHistory = { track, albumTitle, cover, startPositionMs ->
                        if (startPositionMs > 0) {
                            historyStore.recordCloud(track, albumTitle, cover, startPositionMs)
                        }
                        // 卡片显示的断点显式传给播放器同步捕获，
                        // 不靠解析地址后回读历史（窗口期可能被 0 覆盖）。
                        playTrackInAlbum(
                            track, albumTitle, cover,
                            startPositionMs = startPositionMs.takeIf { it > 0 },
                        )
                        refreshHistory()
                    },
                    keyword = homeKeyword,
                    onKeywordChange = { value ->
                        val wasBlank = homeKeyword.isBlank()
                        homeKeyword = value
                        if (value.isBlank() && !wasBlank) {
                            selectChannel(homeChannel)
                        }
                    },
                    channel = homeChannel,
                    onChannelChange = ::selectChannel,
                    channels = if (homeCategories.isEmpty()) {
                        // 分类接口回来前的占位顺序（官网 orderNum），
                        // 点了会等真分类回来再切，不按词搜索冒充。
                        listOf("推荐", "有声书", "儿童", "相声评书", "音乐", "历史",
                            "娱乐", "外语", "个人成长", "商业财经", "广播剧")
                    } else {
                        listOf("推荐") + homeCategories.map { it.title }
                    },
                    feedTitle = homeFeedTitle,
                    searchHistory = searchHistory,
                    onRemoveSearchHistory = { term ->
                        searchHistoryStore?.let { searchHistory = it.remove(term) }
                    },
                    onClearSearchHistory = {
                        searchHistory = searchHistoryStore?.clear() ?: emptyList()
                    },
                    bottomInset = bottomOverlayHeight,
                )
                Route.Subscriptions -> SubscriptionScreen(
                    loggedIn = loggedIn,
                    albums = subscriptions,
                    loading = syncing,
                    message = subscriptionMessage,
                    onRefresh = { syncAccount() },
                    onOpenAlbum = ::openAlbum,
                    onGoMine = { tab = 2; navigate(Route.Mine, RouteMotion.TabForward) },
                    bottomInset = bottomOverlayHeight,
                )
                Route.Mine -> MineScreen(
                    loggedIn = loggedIn,
                    profile = profile,
                    uid = cookieStore.uid(),
                    qrImageBase64 = qrSession?.imageBase64,
                    qrMessage = qrMessage,
                    qrExpired = qrExpired,
                    onRefreshQr = ::refreshQr,
                    cookieDraft = cookieDraft,
                    onCookieDraftChange = { cookieDraft = it },
                    onSaveCookie = {
                        when {
                            cookieValidating -> Unit
                            cookieDraft.isBlank() -> mineMessage = "先粘贴 Cookie，或直接扫码登录"
                            !CookieStore.looksValid(cookieDraft) ->
                                mineMessage = "这段不像喜马拉雅登录 Cookie，请复制完整 Cookie，或扫码登录"
                            else -> scope.launch {
                                val generation = ++cookieValidationGeneration
                                cookieValidating = true
                                mineMessage = "正在验证登录…"
                                val normalized = CookieStore.normalize(cookieDraft)
                                val result = runCatching { api.currentUser(normalized) }
                                if (generation != cookieValidationGeneration) {
                                    cookieValidating = false
                                    return@launch
                                }
                                val user = result.getOrNull()
                                if (user == null) {
                                    mineMessage = result.exceptionOrNull()?.let {
                                        "验证失败：${it.message ?: "检查网络后重试"}"
                                    } ?: "Cookie 已失效或不完整，请重新复制，或扫码登录"
                                } else {
                                    cookieStore.cookie = normalized
                                    loggedIn = true
                                    profile = user
                                    cookieDraft = ""
                                    mineMessage = "登录成功，正在同步账号…"
                                    syncAccount()
                                    if (homeChannel == 0) loadHomeFeed()
                                }
                                cookieValidating = false
                            }
                        }
                    },
                    onClearCookie = {
                        syncGeneration++
                        cookieValidationGeneration++
                        cookieValidating = false
                        syncing = false
                        cookieStore.clear()
                        loggedIn = false
                        profile = null
                        subscriptions = emptyList()
                        likedTracks = emptyList()
                        following = emptyList()
                        cloudHistory = emptyList()
                        cloudHistoryMessage = null
                        historyStore.clearCloudHistory()
                        mineMessage = "已退出登录"
                        refreshQr()
                    },
                    onSync = { syncAccount() },
                    syncing = syncing,
                    subscriptions = subscriptions,
                    likedTracks = likedTracks,
                    following = following,
                    history = history,
                    cloudHistory = cloudHistory,
                    cloudHistoryMessage = cloudHistoryMessage,
                    onOpenAlbum = ::openAlbum,
                    onPlayTrack = { track, albumTitle, cover, startPositionMs ->
                        // 云端断点种进本机历史（不回退本机更远断点），按断点续播
                        if (startPositionMs > 0) {
                            historyStore.recordCloud(track, albumTitle, cover, startPositionMs)
                        }
                        // 卡片显示的断点显式传给播放器同步捕获，
                        // 不靠解析地址后回读历史（窗口期可能被 0 覆盖）。
                        playTrackInAlbum(
                            track, albumTitle, cover,
                            startPositionMs = startPositionMs.takeIf { it > 0 },
                        )
                        refreshHistory()
                    },
                    onClearHistory = {
                        historyStore.clear()
                        refreshHistory()
                        mineMessage = "本机收听历史已清空"
                    },
                    message = mineMessage,
                    themeMode = themeMode,
                    onThemeMode = onThemeMode,
                    downloads = downloadStore?.items ?: emptyList(),
                    downloadsTotalBytes = downloadStore?.totalBytes() ?: 0,
                    downloadError = downloadStore?.lastError,
                    onPlayCached = { item ->
                        playTrackInAlbum(item.track, item.albumTitle, item.coverUrl)
                        refreshHistory()
                    },
                    onDeleteCached = { downloadStore?.delete(it.track.id) },
                    onClearDownloads = { downloadStore?.clearAll() },
                    onOpenSettings = { navigate(Route.Settings, RouteMotion.Push) },
                    onOpenSubscriptions = {
                        tab = 1
                        navigate(Route.Subscriptions, RouteMotion.TabBack)
                    },
                    onSearchAnchor = { anchor ->
                        homeKeyword = anchor.nickname
                        homeChannel = -1
                        tab = 0
                        navigate(Route.Home, RouteMotion.TabBack)
                        search(anchor.nickname, recordHistory = false)
                    },
                    playlists = playlists,
                    onOpenPlaylist = { playlist ->
                        refreshPlaylists()
                        navigate(Route.PlaylistDetail(playlist.id), RouteMotion.Push)
                    },
                    onCreatePlaylist = { name ->
                        if (playlistStore?.create(name) == null) {
                            mineMessage = "播放列表最多 50 个，先删掉不用的"
                        }
                        refreshPlaylists()
                    },
                    bottomInset = bottomOverlayHeight,
                )
                is Route.AlbumDetail -> AlbumScreen(
                    album = detailAlbum ?: r.album,
                    tracks = tracks,
                    loading = detailLoading,
                    message = detailMessage,
                    currentTrackId = player.currentTrack?.id,
                    isPlaying = player.isPlaying,
                    onBack = { navigate(r.returnTo, RouteMotion.Pop) },
                    onPlayTrack = { index ->
                        val a = detailAlbum ?: r.album
                        startQueue(
                            tracks, index, a.id, a.title, a.coverUrl,
                            nextPage = detailPage + 1, hasMore = canLoadMoreTracks,
                        )
                        refreshHistory()
                    },
                    onLoadMore = ::loadMoreTracks,
                    canLoadMore = canLoadMoreTracks,
                    cachedIds = downloadStore?.items?.map { it.track.id }?.toSet() ?: emptySet(),
                    downloadProgress = downloadStore?.progress ?: emptyMap(),
                    onToggleDownload = { track ->
                        val a = detailAlbum ?: r.album
                        toggleDownload(track, a.title, a.coverUrl)
                    },
                    onOpenComments = {
                        val a = detailAlbum ?: r.album
                        openComments(a.title, a.id, null, r)
                    },
                    onAddToPlaylist = { track ->
                        val a = detailAlbum ?: r.album
                        openAddToPlaylist(track, a.title, a.coverUrl)
                    },
                    bottomInset = bottomOverlayHeight,
                )
                is Route.Player -> PlayerScreen(
                    player,
                    onBack = { navigate(r.returnTo, RouteMotion.PlayerCollapse) },
                    onOpenComments = player.currentTrack?.let { track ->
                        { openComments(track.title, null, track.id, r) }
                    },
                    currentCached = player.currentTrack?.let {
                        downloadStore?.isCached(it.id) == true
                    } ?: false,
                    currentDownloadProgress = player.currentTrack?.let {
                        downloadStore?.progress?.get(it.id)
                    },
                    onToggleCacheCurrent = player.currentTrack?.let { track ->
                        { toggleDownload(track, player.currentAlbumTitle, player.currentCoverUrl) }
                    },
                    onOpenAlbum = player.currentTrack
                        ?.takeIf { it.albumId > 0 }
                        ?.let { track ->
                            {
                                openAlbum(
                                    Album(
                                        id = track.albumId,
                                        title = player.currentAlbumTitle.ifBlank {
                                            track.albumTitle.orEmpty()
                                        },
                                        coverUrl = player.currentCoverUrl,
                                        anchorName = track.anchorName,
                                        intro = null,
                                        playCount = 0,
                                        trackCount = 0,
                                        isPaid = false,
                                    ),
                                    returnToOverride = r,
                                )
                            }
                        },
                    onAddCurrentToPlaylist = player.currentTrack?.let { track ->
                        {
                            openAddToPlaylist(
                                track, player.currentAlbumTitle, player.currentCoverUrl,
                            )
                        }
                    },
                )
                Route.Settings -> SettingsScreen(
                    themeMode = themeMode,
                    onThemeMode = onThemeMode,
                    quality = audioQuality,
                    onQuality = { audioQuality = it; settingsStore?.quality = it },
                    downloadsCount = downloadStore?.activeCount() ?: 0,
                    downloadsTotalBytes = downloadStore?.totalBytes() ?: 0,
                    onClearDownloads = downloadStore?.let { store -> { store.clearAll() } },
                    historyCount = history.size,
                    onClearHistory = {
                        historyStore.clear()
                        refreshHistory()
                    },
                    versionName = appVersionName,
                    onCheckUpdate = { manualUpdateCheck++ },
                    onOpenAbout = { navigate(Route.About, RouteMotion.Push) },
                    onOpenDonate = { navigate(Route.Donate, RouteMotion.Push) },
                    onOpenFeedback = { navigate(Route.Feedback(Route.Settings), RouteMotion.Push) },
                    diagnosticsLogEnabled = diagnosticsLogEnabled,
                    onDiagnosticsLogEnabled = ::setDiagnosticsLogEnabled,
                    bottomInset = bottomOverlayHeight,
                    onBack = { navigate(Route.Mine, RouteMotion.Pop) },
                )
                Route.About -> AboutScreen(
                    versionName = appVersionName,
                    versionCode = appVersionCode,
                    updatedAtText = appUpdatedAt,
                    onCheckUpdate = { manualUpdateCheck++ },
                    onOpenFeedback = { navigate(Route.Feedback(Route.About), RouteMotion.Push) },
                    bottomInset = bottomOverlayHeight,
                    onBack = { navigate(Route.Settings, RouteMotion.Pop) },
                )
                Route.Donate -> DonateScreen(
                    bottomInset = bottomOverlayHeight,
                    onBack = { navigate(Route.Settings, RouteMotion.Pop) },
                )
                is Route.Feedback -> FeedbackScreen(
                    feedbackDraft = settingsStore?.feedbackDraft.orEmpty(),
                    onSaveFeedback = { settingsStore?.saveFeedback(it) },
                    onSubmitFeedback = { input ->
                        FeedbackClient.submit(
                            input = input,
                            versionName = appVersionName,
                            versionCode = appVersionCode,
                            model = android.os.Build.MODEL.orEmpty(),
                            androidSdk = android.os.Build.VERSION.SDK_INT,
                            installId = settingsStore?.feedbackInstallId.orEmpty(),
                            page = feedbackPage,
                            // 日志开关关着不收集系统诊断、不附日志
                            diagnostics = if (diagnosticsLogEnabled)
                                collectDiagnostics(appContext) else null,
                            log = DiagnosticsLog.recent(),
                        )
                    },
                    onLoadMyFeedback = {
                        FeedbackClient.fetchMine(
                            settingsStore?.feedbackInstallId.orEmpty())
                    },
                    diagnosticsLogEnabled = diagnosticsLogEnabled,
                    onDiagnosticsLogEnabled = ::setDiagnosticsLogEnabled,
                    diagnosticsLogLines = DiagnosticsLog.lineCount(),
                    bottomInset = bottomOverlayHeight,
                    onBack = { navigate(r.returnTo, RouteMotion.Pop) },
                )
                is Route.Comments -> CommentsScreen(
                    title = r.title,
                    comments = comments,
                    total = commentsTotal,
                    loading = commentsLoading,
                    message = commentsMessage,
                    canLoadMore = commentsHasMore,
                    onBack = { navigate(r.returnTo, RouteMotion.Pop) },
                    onLoadMore = { if (!commentsLoading) loadComments(r, commentsPage + 1) },
                    onRetry = {
                        if (!commentsLoading) {
                            loadComments(r, if (comments.isEmpty()) 1 else commentsPage + 1)
                        }
                    },
                    bottomInset = bottomOverlayHeight,
                )
                is Route.PlaylistDetail -> {
                    val playlist = playlists.firstOrNull { it.id == r.playlistId }
                    if (playlist == null) {
                        // 列表已被删除：给明确落点，不留空白页
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("这个播放列表不存在了",
                                    style = XmlyType.BodyRegular,
                                    color = XmlyColors.TextSecondary)
                                Spacer(Modifier.height(14.dp))
                                Text("回我的页", style = XmlyType.BodyRegular,
                                    fontWeight = FontWeight.SemiBold,
                                    color = XmlyColors.AccentDeep,
                                    modifier = Modifier.pressClickable(scale = 0.94f) {
                                        navigate(Route.Mine, RouteMotion.Pop)
                                    }.padding(horizontal = 12.dp, vertical = 8.dp))
                            }
                        }
                    } else {
                        PlaylistDetailScreen(
                            playlist = playlist,
                            currentTrackId = player.currentTrack?.id,
                            isPlaying = player.isPlaying,
                            onBack = { navigate(Route.Mine, RouteMotion.Pop) },
                            onPlayAll = { shuffle -> playPlaylist(playlist, 0, shuffle) },
                            onPlayItem = { index -> playPlaylist(playlist, index, false) },
                            onRemoveItem = { trackId ->
                                playlistStore?.removeTrack(playlist.id, trackId)
                                refreshPlaylists()
                            },
                            onMoveItem = { trackId, delta ->
                                playlistStore?.moveTrack(playlist.id, trackId, delta)
                                refreshPlaylists()
                            },
                            onRename = { name ->
                                playlistStore?.rename(playlist.id, name)
                                refreshPlaylists()
                            },
                            onDelete = {
                                navigate(Route.Mine, RouteMotion.Pop)
                                playlistStore?.delete(playlist.id)
                                refreshPlaylists()
                            },
                            bottomInset = bottomOverlayHeight,
                        )
                    }
                }
            }
           }
          }
        }

        AnimatedVisibility(
            visible = route !is Route.Player,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(XmlyMotion.playerExpand()) { it } +
                fadeIn(XmlyMotion.fadeInSpec()),
            exit = slideOutVertically(XmlyMotion.playerExpand()) { it } +
                fadeOut(XmlyMotion.fadeOutSpec()),
        ) {
            Column(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .onSizeChanged {
                        // 实测浮层高度下发各页留白，最后一项不再被玻璃条盖住。
                        bottomOverlayHeight = with(overlayDensity) { it.height.toDp() } + 20.dp
                    },
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 迷你播放器（真玻璃 + 底部进度线）：首次出现从底栏上方升起展开
                AnimatedVisibility(
                    visible = player.currentTrack != null,
                    enter = expandVertically(XmlyMotion.entrance()) +
                        slideInVertically(XmlyMotion.entrance()) { it / 2 } +
                        fadeIn(XmlyMotion.fadeInSpec()),
                    exit = shrinkVertically(XmlyMotion.pop()) + fadeOut(XmlyMotion.fadeOutSpec()),
                ) {
                player.currentTrack?.let { track ->
                    GlassBar(Modifier.fillMaxWidth(), backdrop = backdrop, contentPadding = 10.dp) {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.pressClickable(scale = 0.99f) {
                                    navigate(Route.Player(route), RouteMotion.PlayerExpand)
                                },
                            ) {
                                CoverImage(player.currentCoverUrl, Modifier.size(46.dp), corner = XmlyRadius.MiniCover)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(track.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                        color = XmlyColors.TextPrimary, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        if (!player.playWhenReady && player.positionMs > 5000)
                                            "上次听到 ${com.lin.xmly.ui.formatMs(player.positionMs)} · 继续播放"
                                        else player.currentAlbumTitle,
                                        fontSize = 12.5.sp,
                                        color = XmlyColors.TextSecondary, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis)
                                }
                                Spacer(Modifier.width(10.dp))
                                Box(
                                    modifier = Modifier.size(44.dp)
                                        .shadow(10.dp, CircleShape, clip = false,
                                            ambientColor = XmlyColors.Shadow.copy(alpha = 0.22f),
                                            spotColor = XmlyColors.Shadow.copy(alpha = 0.28f))
                                        .clip(CircleShape)
                                        .background(XmlyColors.InverseBg)
                                        .pressClickable(scale = 0.92f) { player.toggle() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    PlayPauseGlyph(player.playWhenReady, XmlyColors.InverseFg, size = 19.dp)
                                }
                                Spacer(Modifier.width(4.dp))
                                Box(
                                    modifier = Modifier.size(44.dp)
                                        .graphicsLayer {
                                            alpha = if (
                                                player.hasNext || player.queueContextLoading ||
                                                player.queueHasMore
                                            ) 1f else 0.28f
                                        }
                                        .pressClickable(scale = 0.92f) { player.playNext() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SkipGlyph(next = true, color = XmlyColors.TextPrimary, size = 25.dp)
                                }
                            }
                            Spacer(Modifier.height(9.dp))
                            // 进度线单独成组合：positionMs 每秒变化只重组
                            // 这条线，不拖整个 AppRoot/首页跟着重画。
                            MiniProgressLine(player)
                        }
                    }
                }
                }
                // 浮动玻璃底栏
                GlassBar(Modifier.fillMaxWidth(), backdrop = backdrop, contentPadding = 8.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        val tabs = listOf(
                            MiuixIcons.Regular.Home to "首页",
                            MiuixIcons.Regular.Favorites to "订阅",
                            MiuixIcons.Regular.ContactsCircle to "我的",
                        )
                        tabs.forEachIndexed { i, (icon, label) ->
                            val selected = tab == i
                            // 选中胶囊颜色渐变 + 图标 folmeSpring 弹跳落位
                            val pillColor by animateColorAsState(
                                targetValue = if (selected) XmlyColors.AccentSoft else Color.Transparent,
                                animationSpec = XmlyMotion.fadeInSpec(220),
                                label = "tabPill",
                            )
                            val iconScale = remember(i) { Animatable(1f) }
                            androidx.compose.runtime.LaunchedEffect(selected) {
                                if (selected) {
                                    iconScale.snapTo(0.80f)
                                    iconScale.animateTo(1f, XmlyMotion.tab())
                                }
                            }
                            val tintColor by animateColorAsState(
                                targetValue = if (selected) XmlyColors.Accent else XmlyColors.TextSecondary,
                                animationSpec = XmlyMotion.fadeInSpec(220),
                                label = "tabTint",
                            )
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(pillColor)
                                    .pressClickable(scale = 0.94f) {
                                        val motion = when {
                                            i > tab -> RouteMotion.TabForward
                                            i < tab -> RouteMotion.TabBack
                                            else -> RouteMotion.Fade
                                        }
                                        tab = i
                                        navigate(
                                            when (i) {
                                                1 -> Route.Subscriptions
                                                2 -> Route.Mine
                                                else -> Route.Home
                                            },
                                            motion,
                                        )
                                        if (i == 1 && loggedIn && !syncing) {
                                            syncAccount(showMessage = false)
                                        }
                                        if (i == 2) {
                                            refreshHistory()
                                            if (loggedIn && !syncing) syncAccount(showMessage = false)
                                        }
                                    }
                                    .padding(horizontal = 24.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label,
                                    tint = tintColor,
                                    modifier = Modifier.size(23.dp).graphicsLayer {
                                        scaleX = iconScale.value
                                        scaleY = iconScale.value
                                    },
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(label, fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = tintColor)
                            }
                        }
                    }
                }
            }
        }

        // 加入播放列表弹层（盖住底栏/迷你播放器，点遮罩或返回关闭）
        addToPlaylistTrack?.let { target ->
            AddToPlaylistOverlay(
                trackTitle = target.title,
                playlists = playlists,
                containsIds = playlists
                    .filter { pl -> pl.items.any { it.track.id == target.id } }
                    .map { it.id }.toSet(),
                message = playlistMessage,
                onPick = { playlist ->
                    val added = playlistStore?.addTrack(
                        playlist.id, target,
                        addToPlaylistAlbumTitle, addToPlaylistCover,
                    ) == true
                    refreshPlaylists()
                    if (added) {
                        addToPlaylistTrack = null
                        playlistMessage = null
                    } else {
                        playlistMessage = "没加进去：可能已在列表里，或列表已满"
                    }
                },
                onCreate = { name ->
                    val created = playlistStore?.create(name)
                    if (created == null) {
                        playlistMessage = "播放列表最多 50 个，先删掉不用的"
                    } else {
                        playlistStore.addTrack(
                            created.id, target,
                            addToPlaylistAlbumTitle, addToPlaylistCover,
                        )
                        refreshPlaylists()
                        addToPlaylistTrack = null
                        playlistMessage = null
                    }
                },
                onDismiss = {
                    addToPlaylistTrack = null
                    playlistMessage = null
                },
            )
        }

        // 在线更新：启动检查服务器新版，有新版弹窗下载安装（最外层盖住底栏）
        UpdateCheckOverlay(manualCheckKey = manualUpdateCheck)
    }
}

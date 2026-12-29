package com.lin.xmly.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin.xmly.api.Album
import com.lin.xmly.api.Anchor
import com.lin.xmly.api.CloudHistoryItem
import com.lin.xmly.api.CommentItem
import com.lin.xmly.api.Track
import com.lin.xmly.api.UserProfile
import com.lin.xmly.data.CachedTrack
import com.lin.xmly.data.HistoryItem
import com.lin.xmly.data.Playlist
import com.lin.xmly.data.ThemeMode
import com.lin.xmly.data.formatBytes
import com.lin.xmly.player.PlayerController
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.AddCircle
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.ContactsCircle
import top.yukonga.miuix.kmp.icon.extended.Download
import top.yukonga.miuix.kmp.icon.extended.ExpandMore
import top.yukonga.miuix.kmp.icon.extended.Messages
import top.yukonga.miuix.kmp.icon.extended.Playlist
import top.yukonga.miuix.kmp.icon.extended.Search

/** 频道图标按分类名选自绘字形（Components.ChannelGlyph 的 kind）。 */
private fun channelIconKind(title: String): Int = when (title) {
    "推荐" -> 0
    "有声书", "有声图书", "人文国学" -> 1
    "相声评书", "娱乐", "广播剧" -> 2
    "音乐" -> 3
    "儿童" -> 4
    "历史" -> 5
    else -> 6
}

/**
 * 搜索历史面板：搜索框聚焦且输入为空时展示在搜索框下方。
 * 点词直接搜，× 删单条，右上角清空全部。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchHistoryPanel(
    history: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("搜索历史", style = XmlyType.Meta, fontWeight = FontWeight.SemiBold,
                    color = XmlyColors.TextSecondary)
                Spacer(Modifier.weight(1f))
                Text(
                    "清空", style = XmlyType.Meta, color = XmlyColors.TextTertiary,
                    modifier = Modifier.pressClickable(scale = 0.92f) {
                        onClear()
                    }.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                history.forEach { term ->
                    Row(
                        modifier = Modifier.clip(CircleShape)
                            .background(XmlyColors.ChipBg)
                            .pressClickable(scale = 0.94f) {
                                onPick(term)
                            }
                            .padding(start = 14.dp, end = 8.dp,
                                top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            term, style = XmlyType.BodyRegular,
                            color = XmlyColors.TextPrimary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "×", style = XmlyType.BodyRegular,
                            color = XmlyColors.TextTertiary,
                            modifier = Modifier.pressClickable(scale = 0.85f) {
                                onRemove(term)
                            }.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    albums: List<Album>,
    loading: Boolean,
    message: String?,
    onSearch: (String) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    continueLabel: String? = null,
    onPlayAlbum: ((Album) -> Unit)? = null,
    cloudHistory: List<CloudHistoryItem> = emptyList(),
    history: List<HistoryItem> = emptyList(),
    onPlayHistory: ((Track, String, String?, Long) -> Unit)? = null,
    keyword: String = "",
    onKeywordChange: (String) -> Unit = {},
    channel: Int = 0,
    onChannelChange: (Int) -> Unit = {},
    // 真分类频道（首项「推荐」+ 官网 allCategory），由 MainActivity 拉取；
    // 默认值只是接口回来前的占位顺序，与官网 orderNum 一致。
    channels: List<String> = listOf(
        "推荐", "有声书", "儿童", "相声评书", "音乐", "历史",
        "娱乐", "外语", "个人成长", "商业财经", "广播剧",
    ),
    feedTitle: String = "为你推荐",
    // 搜索历史：搜索框聚焦且输入为空时展示，点词直接搜，× 删单条。
    searchHistory: List<String> = emptyList(),
    onRemoveSearchHistory: (String) -> Unit = {},
    onClearSearchHistory: () -> Unit = {},
    bottomInset: androidx.compose.ui.unit.Dp = 190.dp,
    // 继续收听「正在听」标记的真实播放状态，供 MainActivity 传
    // player.currentTrack?.id / player.isPlaying。默认 -1 = 未传，
    // 保持旧行为（首卡标「正在听」）；显式传 null = 当前无播放。
    currentTrackId: Long? = -1L,
    isPlaying: Boolean = false,
    // 加载更多放列表底部，滑到底才出现；浮层常驻会遮挡首页内容。
    canLoadMore: Boolean = false,
    loadMoreLoading: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
) {
    var searchFocused by remember { mutableStateOf(false) }
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val greeting = when (hour) {
        in 5..10 -> "早上好"
        in 11..13 -> "中午好"
        in 14..17 -> "下午好"
        else -> "晚上好"
    }
    // 正在听 / 连续在听：云端与本机合并，按专辑去重。
    // 同一集以时间新的一边为准（倒回去重听也要延续新位置），
    // 不能取较远者把续播顶回早已听过的地方。
    val listening = remember(cloudHistory, history) {
        val cloud = cloudHistory.map {
            ListeningEntry(it.track, it.albumTitle, it.coverUrl,
                it.breakSecond * 1000L, cloud = true, updatedAtMs = it.startedAtMs)
        }
        val local = history.map {
            ListeningEntry(it.track, it.albumTitle, it.coverUrl,
                it.positionMs, cloud = false, updatedAtMs = it.updatedAtMs)
        }
        val merged = LinkedHashMap<Long, ListeningEntry>()
        for (entry in (cloud + local).sortedByDescending { it.updatedAtMs }) {
            val key = if (entry.track.albumId > 0) entry.track.albumId else -entry.track.id
            val existing = merged[key]
            // 已按时间倒序遍历，先到的就是最新记录，直接保留。
            if (existing == null) merged[key] = entry
        }
        merged.values.sortedByDescending { it.updatedAtMs }.take(8)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding()
            .padding(horizontal = XmlySpace.Page),
        verticalArrangement = Arrangement.spacedBy(XmlySpace.Gap),
    ) {
        item {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("听屿", style = XmlyType.Display, color = XmlyColors.TextPrimary)
                Spacer(Modifier.weight(1f))
                Text(
                    (listening.firstOrNull()?.albumTitle?.takeIf { it.isNotBlank() }?.take(8)
                        ?: continueLabel)?.let { "$greeting，继续听$it" }
                        ?: "$greeting，今天想听点什么",
                    style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            // 搜索框：内容层内元素，用降级玻璃（半透 + 高光描边 + 柔影）
            Row(
                modifier = Modifier.entrance(0).fillMaxWidth()
                    .shadow(12.dp, CircleShape, clip = false,
                        ambientColor = XmlyColors.Shadow.copy(alpha = 0.07f),
                        spotColor = XmlyColors.Shadow.copy(alpha = 0.10f))
                    .clip(CircleShape)
                    .background(XmlyColors.GlassFallback)
                    .border(0.8.dp, XmlyColors.GlassBorder, CircleShape)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = MiuixIcons.Regular.Search,
                    contentDescription = null,
                    tint = XmlyColors.TextTertiary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (keyword.isEmpty()) {
                        Text("搜索专辑", style = XmlyType.BodyRegular,
                            color = XmlyColors.TextTertiary)
                    }
                    BasicTextField(
                        value = keyword,
                        onValueChange = onKeywordChange,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            if (keyword.isNotBlank()) onSearch(keyword.trim())
                        }),
                        textStyle = TextStyle(fontSize = 15.sp, color = XmlyColors.TextPrimary),
                        cursorBrush = SolidColor(XmlyColors.Accent),
                        modifier = Modifier.fillMaxWidth()
                            .onFocusChanged { searchFocused = it.isFocused },
                    )
                }
                if (keyword.isNotBlank()) {
                    Text(
                        "搜索", style = XmlyType.BodyRegular, fontWeight = FontWeight.SemiBold,
                        color = XmlyColors.Accent,
                        modifier = Modifier.pressClickable(scale = 0.92f) { onSearch(keyword.trim()) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
            if (searchFocused && keyword.isBlank() && searchHistory.isNotEmpty()) {
                SearchHistoryPanel(
                    history = searchHistory,
                    onPick = { term -> onKeywordChange(term); onSearch(term) },
                    onRemove = onRemoveSearchHistory,
                    onClear = onClearSearchHistory,
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.entrance(1).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                channels.forEachIndexed { i, c ->
                    ChannelPill(c, selected = channel == i, iconKind = channelIconKind(c)) {
                        // 推荐走 guessYouLike 真推荐流，其余走真分类专辑接口
                        onChannelChange(i)
                    }
                }
            }
            if (loading) {
                Spacer(Modifier.height(14.dp))
                Text("加载中…", style = XmlyType.Meta, color = XmlyColors.TextSecondary)
            }
            message?.let {
                Spacer(Modifier.height(14.dp))
                Text(it, style = XmlyType.Meta, color = XmlyColors.Accent, lineHeight = 19.sp)
            }
        }
        if (listening.isNotEmpty() && onPlayHistory != null) {
            item {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("继续收听", style = XmlyType.Section, color = XmlyColors.TextPrimary)
                    Spacer(Modifier.weight(1f))
                    Text(
                        when {
                            listening.all { it.cloud } -> "账号云端同步"
                            listening.none { it.cloud } -> "本机记录"
                            else -> "云端 + 本机"
                        },
                        style = XmlyType.Caption, color = XmlyColors.TextTertiary)
                }
                Spacer(Modifier.height(12.dp))
                ListeningRow(listening, onPlayHistory, currentTrackId, isPlaying)
            }
        }
        if (albums.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(feedTitle, style = XmlyType.Section, color = XmlyColors.TextPrimary)
                    Spacer(Modifier.weight(1f))
                    Text("左右滑换一本", style = XmlyType.Caption, color = XmlyColors.TextTertiary)
                }
                Spacer(Modifier.height(12.dp))
                HeroCarousel(albums.take(5), onOpenAlbum, onPlayAlbum ?: onOpenAlbum)
            }
            item {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("热播榜", style = XmlyType.Section, color = XmlyColors.TextPrimary)
                    Spacer(Modifier.weight(1f))
                    Text("按播放量", style = XmlyType.Caption, color = XmlyColors.TextTertiary)
                }
                Spacer(Modifier.height(12.dp))
                RankCard(albums.sortedByDescending { it.playCount }.take(5), onOpenAlbum)
            }
            if (albums.size > 5) {
                item {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("全部专辑", style = XmlyType.Section, color = XmlyColors.TextPrimary)
                        Spacer(Modifier.weight(1f))
                        Text("${albums.size} 本", style = XmlyType.Caption,
                            color = XmlyColors.TextTertiary)
                    }
                }
                itemsIndexed(albums) { index, album ->
                    AlbumRow(album, entranceIndex = index) { onOpenAlbum(album) }
                }
            }
        }
        if (albums.isNotEmpty() && canLoadMore && onLoadMore != null) {
            item {
                Box(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.clip(CircleShape).background(XmlyColors.ChipBg)
                            .border(0.5.dp, XmlyColors.CardBorder, CircleShape)
                            .then(
                                if (loadMoreLoading) Modifier
                                else Modifier.pressClickable(scale = 0.95f) { onLoadMore() }
                            )
                            .padding(horizontal = 22.dp, vertical = 10.dp)
                    ) {
                        Text(
                            if (loadMoreLoading) "加载中…" else "加载更多",
                            style = XmlyType.BodyRegular,
                            fontWeight = FontWeight.SemiBold,
                            color = if (loadMoreLoading) XmlyColors.TextSecondary
                                else XmlyColors.AccentDeep,
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(bottomInset)) }
    }
}

/** 首页继续收听条目：云端/本机历史统一成一种卡片数据。 */
private data class ListeningEntry(
    val track: Track,
    val albumTitle: String,
    val coverUrl: String?,
    val positionMs: Long,
    val cloud: Boolean,
    val updatedAtMs: Long = 0,
)

/**
 * 正在听 / 连续在听横滑封面卡（参考官方首页）：封面全幅 + 底部渐变 +
 * 剩余时长药丸 + 断点进度线。「正在听」按真实播放状态标：当前集
 * 播放中标「正在听」、暂停标「已暂停」，其余「连续在听」；
 * currentTrackId=-1（未传）时保持旧行为首卡标「正在听」。
 */
@Composable
private fun ListeningRow(
    entries: List<ListeningEntry>,
    onPlay: (Track, String, String?, Long) -> Unit,
    currentTrackId: Long? = -1L,
    isPlaying: Boolean = false,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(entries) { index, entry ->
            val isCurrent = currentTrackId != null && currentTrackId > 0 &&
                entry.track.id == currentTrackId
            val stateLabel = when {
                isCurrent && isPlaying -> "正在听"
                isCurrent -> "已暂停"
                currentTrackId == -1L && index == 0 -> "正在听"
                else -> "连续在听"
            }
            val durationMs = entry.track.durationSec * 1000L
            val remainMs = durationMs - entry.positionMs
            val pill = when {
                durationMs > 0 && remainMs in 1..3_600_000 ->
                    "剩${(remainMs + 59_999) / 60_000}分钟"
                entry.positionMs > 5_000 -> "上次听到 ${formatMs(entry.positionMs)}"
                else -> "继续播放"
            }
            Box(
                Modifier.entrance(index, key = entry.track.id)
                    .width(148.dp).height(196.dp)
                    .shadow(14.dp, RoundedCornerShape(20.dp), clip = false,
                        ambientColor = XmlyColors.Shadow.copy(alpha = 0.14f),
                        spotColor = XmlyColors.Shadow.copy(alpha = 0.20f))
                    .clip(RoundedCornerShape(20.dp))
                    .pressClickable(scale = 0.97f) {
                        onPlay(entry.track, entry.albumTitle, entry.coverUrl, entry.positionMs)
                    }
            ) {
                CoverImage(entry.coverUrl, Modifier.fillMaxSize(),
                    corner = 20.dp, placeholderIconSize = 40.dp)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0.42f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.72f),
                        )
                    )
                )
                Column(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                ) {
                    Text(
                        stateLabel,
                        style = XmlyType.Meta, fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        entry.albumTitle.ifBlank { entry.track.title },
                        style = XmlyType.Caption, color = Color.White.copy(alpha = 0.82f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlayPauseGlyph(
                            playing = isCurrent && isPlaying,
                            color = Color.White, size = 11.dp,
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(if (isCurrent && isPlaying) "正在播放" else pill,
                            style = XmlyType.Caption,
                            fontWeight = FontWeight.SemiBold, color = Color.White,
                            maxLines = 1)
                    }
                }
                // 断点进度线贴卡底
                if (durationMs > 0 && entry.positionMs > 0) {
                    Box(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth()
                            .height(3.dp).background(Color.White.copy(alpha = 0.25f))
                    ) {
                        Box(
                            Modifier.fillMaxWidth(
                                (entry.positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                            ).height(3.dp).background(XmlyColors.Accent)
                        )
                    }
                }
            }
        }
    }
}

/** 首页精选大卡横滑（v3）：真封面大卡 + 卡内玻璃信息条 + 页点，下一张露头。 */
@Composable
private fun HeroCarousel(
    albums: List<Album>,
    onOpenAlbum: (Album) -> Unit,
    onPlayAlbum: (Album) -> Unit,
) {
    val state = rememberLazyListState()
    val current by remember { derivedStateOf { state.firstVisibleItemIndex } }
    Column {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cardWidth = maxWidth * 0.84f
            LazyRow(
                state = state,
                flingBehavior = rememberSnapFlingBehavior(state),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(albums) { index, album ->
                    Box(
                        Modifier.entrance(index, key = album.id).width(cardWidth).aspectRatio(0.98f)
                            .shadow(18.dp, RoundedCornerShape(28.dp), clip = false,
                                ambientColor = XmlyColors.Shadow.copy(alpha = 0.16f),
                                spotColor = XmlyColors.Shadow.copy(alpha = 0.22f))
                            .clip(RoundedCornerShape(28.dp))
                            .pressClickable(scale = 0.985f) { onOpenAlbum(album) }
                    ) {
                        CoverImage(album.coverUrl, Modifier.fillMaxSize(),
                            corner = 28.dp, placeholderIconSize = 54.dp)
                        // 底部玻璃信息条
                        Row(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                .padding(12.dp)
                                .clip(RoundedCornerShape(XmlyRadius.HeroGlass))
                                .background(XmlyColors.GlassFallback)
                                .border(0.8.dp, XmlyColors.GlassBorder, RoundedCornerShape(XmlyRadius.HeroGlass))
                                .padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(album.title, style = XmlyType.Body,
                                    color = XmlyColors.TextPrimary, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    listOfNotNull(
                                        album.anchorName,
                                        if (album.playCount > 0) "${formatCount(album.playCount)}播放" else null,
                                    ).joinToString(" · "),
                                    style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Box(
                                Modifier.size(46.dp)
                                    .shadow(10.dp, CircleShape, clip = false,
                                        ambientColor = XmlyColors.Accent.copy(alpha = 0.35f),
                                        spotColor = XmlyColors.Accent.copy(alpha = 0.40f))
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(
                                        listOf(Color(0xFFF97B4A), XmlyColors.AccentDeep)))
                                    .pressClickable(scale = 0.92f) { onPlayAlbum(album) },
                                contentAlignment = Alignment.Center,
                            ) { PlayPauseGlyph(playing = false, color = Color.White, size = 19.dp) }
                        }
                    }
                }
            }
        }
        if (albums.size > 1) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                albums.forEachIndexed { i, _ ->
                    val dotWidth by animateDpAsState(
                        targetValue = if (i == current) 20.dp else 6.dp,
                        animationSpec = XmlyMotion.tab(), label = "heroDotWidth",
                    )
                    val dotColor by animateColorAsState(
                        targetValue = if (i == current) XmlyColors.Accent
                            else XmlyColors.TextTertiary.copy(alpha = 0.35f),
                        animationSpec = XmlyMotion.fadeInSpec(220), label = "heroDotColor",
                    )
                    Box(
                        Modifier.height(6.dp)
                            .width(dotWidth)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    if (i < albums.lastIndex) Spacer(Modifier.width(6.dp))
                }
            }
        }
    }
}

/** 热播榜（v3）：一张白卡收名次行，第一名橙色名次。 */
@Composable
private fun RankCard(albums: List<Album>, onOpenAlbum: (Album) -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .shadow(6.dp, RoundedCornerShape(XmlyRadius.Card), clip = false,
                ambientColor = XmlyColors.Shadow.copy(alpha = 0.05f),
                spotColor = XmlyColors.Shadow.copy(alpha = 0.08f))
            .clip(RoundedCornerShape(XmlyRadius.Card))
            .background(XmlyColors.Card)
            .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Card))
            .padding(vertical = 6.dp)
    ) {
        albums.forEachIndexed { i, album ->
            Row(
                Modifier.entrance(i, key = album.id).fillMaxWidth()
                    .pressClickable(scale = 0.99f) { onOpenAlbum(album) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${i + 1}",
                    style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold),
                    color = if (i == 0) XmlyColors.Accent else XmlyColors.TextTertiary,
                    modifier = Modifier.width(30.dp),
                )
                CoverImage(album.coverUrl, Modifier.size(48.dp), corner = XmlyRadius.CoverSmall)
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(album.title, style = XmlyType.BodyRegular,
                        fontWeight = FontWeight.SemiBold, color = XmlyColors.TextPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        listOfNotNull(
                            if (album.playCount > 0) "${formatCount(album.playCount)}播放" else null,
                            album.anchorName,
                        ).joinToString(" · "),
                        style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (i < albums.lastIndex) {
                Box(Modifier.fillMaxWidth().padding(start = 76.dp, end = 16.dp)
                    .height(0.5.dp).background(XmlyColors.Divider))
            }
        }
    }
}


/** 专辑页头部收缩比例：曲目列表上滑 160dp 内从 0 到 1，滑过首项直接全收。 */
internal fun albumHeaderCollapse(firstIndex: Int, firstOffsetPx: Int, density: Float): Float {
    if (firstIndex > 0) return 1f
    if (density <= 0f) return 0f
    return (firstOffsetPx / density / 160f).coerceIn(0f, 1f)
}

@Composable
fun AlbumScreen(
    album: Album,
    tracks: List<Track>,
    loading: Boolean,
    message: String?,
    currentTrackId: Long?,
    isPlaying: Boolean = false,
    onBack: () -> Unit,
    onPlayTrack: (Int) -> Unit,
    onLoadMore: (() -> Unit)? = null,
    canLoadMore: Boolean = false,
    cachedIds: Set<Long> = emptySet(),
    downloadProgress: Map<Long, Float> = emptyMap(),
    onToggleDownload: ((Track) -> Unit)? = null,
    onBatchDownload: (() -> Unit)? = null,
    batchDownloadBusy: Boolean = false,
    onOpenComments: (() -> Unit)? = null,
    onAddToPlaylist: ((Track) -> Unit)? = null,
    bottomInset: androidx.compose.ui.unit.Dp = 190.dp,
    // 曲目加载失败/为空时的重试入口，供 MainActivity 接重新拉曲目；
    // 未传则不显示重试按钮（不放点了没反应的假入口）。
    onRetryTracks: (() -> Unit)? = null,
) {
    // 上滑曲目列表时头部收缩（封面变小、简介/标签收起），给列表让高度
    val trackListState = rememberLazyListState()
    val density = LocalDensity.current.density
    val collapse by remember {
        derivedStateOf {
            albumHeaderCollapse(
                trackListState.firstVisibleItemIndex,
                trackListState.firstVisibleItemScrollOffset,
                density,
            )
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding()
            .padding(horizontal = XmlySpace.Page)
    ) {
        Spacer(Modifier.height(8.dp))
        // 返回钮在捕获层内，只能用降级玻璃，不能 drawBackdrop 自身所在层
        GlassCircleButton(onClick = onBack) {
            Icon(
                imageVector = MiuixIcons.Regular.Back,
                contentDescription = "返回",
                tint = XmlyColors.TextPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.height((18 - 10 * collapse).dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverImage(
                album.coverUrl,
                Modifier.size((112 - 60 * collapse).dp).shadow(16.dp, RoundedCornerShape(XmlyRadius.CoverMedium),
                    clip = false,
                    ambientColor = XmlyColors.Accent.copy(alpha = 0.22f),
                    spotColor = XmlyColors.Accent.copy(alpha = 0.28f)),
                corner = XmlyRadius.CoverMedium,
            )
            Spacer(Modifier.width((18 - 6 * collapse).dp))
            Column(Modifier.weight(1f)) {
                Text(album.title, style = XmlyType.Title,
                    color = XmlyColors.TextPrimary, maxLines = if (collapse > 0.6f) 1 else 2, overflow = TextOverflow.Ellipsis)
                album.anchorName?.let {
                    Spacer(Modifier.height(5.dp))
                    Text(it, style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (collapse < 1f) {
                Spacer(Modifier.height((10 * (1 - collapse)).dp))
                Row(
                    Modifier.height((30 * (1 - collapse)).dp)
                        .graphicsLayer { alpha = 1 - collapse }
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (album.playCount > 0) MetaChip("${formatCount(album.playCount)} 播放")
                    if (album.trackCount > 0) MetaChip("${album.trackCount} 集")
                    if (album.isPaid) MetaChip("付费", accent = true)
                }
                }
            }
        }
        if (collapse < 1f) album.intro?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height((16 * (1 - collapse)).dp))
            Text(it, style = XmlyType.BodyRegular.copy(fontSize = 14.sp),
                color = XmlyColors.TextSecondary,
                maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 21.sp,
                modifier = Modifier.height((63 * (1 - collapse)).dp)
                    .graphicsLayer { alpha = 1 - collapse })
        }
        Spacer(Modifier.height((18 - 8 * collapse).dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 播放全部：橙色渐变 + 彩色柔影
            Row(
                modifier = Modifier
                    .graphicsLayer { alpha = if (tracks.isEmpty()) 0.45f else 1f }
                    .shadow(14.dp, CircleShape, clip = false,
                        ambientColor = XmlyColors.Accent.copy(alpha = 0.30f),
                        spotColor = XmlyColors.Accent.copy(alpha = 0.36f))
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(
                        listOf(Color(0xFFF97B4A), XmlyColors.AccentDeep)))
                    .pressClickable(scale = 0.95f) { if (tracks.isNotEmpty()) onPlayTrack(0) }
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayPauseGlyph(playing = false, color = Color.White, size = 16.dp)
                Spacer(Modifier.width(8.dp))
                Text("播放全部", color = Color.White, style = XmlyType.BodyRegular,
                    fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            if (onBatchDownload != null && tracks.isNotEmpty()) {
                GlassPill(if (batchDownloadBusy) "缓存中…" else "批量缓存") {
                    if (!batchDownloadBusy) onBatchDownload()
                }
                Spacer(Modifier.width(8.dp))
            }
            if (onOpenComments != null) GlassPill("评论") { onOpenComments() }
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text("节目", style = XmlyType.Section, color = XmlyColors.TextPrimary)
            if (tracks.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text("${tracks.size} 集 · 批量缓存只缓存有权听的集", style = XmlyType.Caption, color = XmlyColors.TextTertiary)
            }
        }
        // 空/错状态不挂满高空白卡：曲目为空时只显示一张紧凑状态卡
        // （加载中/失败原因 + 重试入口），有曲目时错误信息在列表上方
        // 带重试（加载更多失败也能重试）。
        if (loading && tracks.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("加载曲目中…", style = XmlyType.Meta, color = XmlyColors.TextSecondary)
        }
        if (tracks.isNotEmpty()) message?.let {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(it, style = XmlyType.Meta, color = XmlyColors.Accent,
                    lineHeight = 19.sp, modifier = Modifier.weight(1f))
                if (onRetryTracks != null && !loading) {
                    Spacer(Modifier.width(10.dp))
                    GlassPill("重试") { onRetryTracks() }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        if (tracks.isEmpty()) {
            Column(
                Modifier.fillMaxWidth()
                    .shadow(6.dp, RoundedCornerShape(XmlyRadius.Card), clip = false,
                        ambientColor = XmlyColors.Shadow.copy(alpha = 0.05f),
                        spotColor = XmlyColors.Shadow.copy(alpha = 0.08f))
                    .clip(RoundedCornerShape(XmlyRadius.Card))
                    .background(XmlyColors.Card)
                    .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Card))
                    .padding(20.dp)
            ) {
                Text(
                    when {
                        loading -> "加载曲目中…"
                        message != null -> message
                        else -> "暂无曲目，这个专辑可能已下架或需要登录后查看"
                    },
                    style = XmlyType.BodyRegular,
                    color = if (loading) XmlyColors.TextSecondary else XmlyColors.Accent,
                    lineHeight = 21.sp,
                )
                if (!loading && onRetryTracks != null) {
                    Spacer(Modifier.height(14.dp))
                    GlassPill("重新加载") { onRetryTracks() }
                }
            }
        } else {
        // 曲目收进一张白卡，发丝分隔线，正在播放行橙底 + 均衡器
        LazyColumn(
            state = trackListState,
            modifier = Modifier.fillMaxSize()
                .shadow(6.dp, RoundedCornerShape(XmlyRadius.Card), clip = false,
                    ambientColor = XmlyColors.Shadow.copy(alpha = 0.05f),
                    spotColor = XmlyColors.Shadow.copy(alpha = 0.08f))
                .clip(RoundedCornerShape(XmlyRadius.Card))
                .background(XmlyColors.Card)
                .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Card))
                .padding(vertical = 6.dp),
        ) {
            itemsIndexed(tracks) { index, track ->
                val active = track.id == currentTrackId
                val rowBg by animateColorAsState(
                    targetValue = if (active) XmlyColors.AccentSoft else Color.Transparent,
                    animationSpec = XmlyMotion.fadeInSpec(260), label = "trackActiveBg",
                )
                Column(Modifier.entrance(index, key = track.id)) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(rowBg)
                            .pressClickable(scale = 0.99f) { onPlayTrack(index) }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(34.dp), contentAlignment = Alignment.CenterStart) {
                            if (active) {
                                EqualizerBars(XmlyColors.Accent, playing = isPlaying)
                            } else {
                                Text(
                                    "${index + 1}",
                                    style = XmlyType.BodyRegular,
                                    fontWeight = FontWeight.Medium,
                                    color = XmlyColors.TextTertiary,
                                )
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(track.title, style = XmlyType.BodyRegular,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (active) XmlyColors.AccentDeep else XmlyColors.TextPrimary)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                listOfNotNull(
                                    formatDuration(track.durationSec),
                                    if (track.playCount > 0) "${formatCount(track.playCount)} 播放" else null,
                                    if (track.isPaid) "付费" else null,
                                ).joinToString(" · "),
                                style = XmlyType.Caption, color = XmlyColors.TextTertiary,
                            )
                        }
                        if (onAddToPlaylist != null) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier.size(32.dp).clip(CircleShape)
                                    .background(XmlyColors.ChipBg)
                                    .pressClickable(scale = 0.90f) { onAddToPlaylist(track) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("＋", style = XmlyType.BodyRegular,
                                    fontWeight = FontWeight.SemiBold,
                                    color = XmlyColors.TextSecondary)
                            }
                        }
                        if (onToggleDownload != null) {
                            Spacer(Modifier.width(8.dp))
                            val cached = track.id in cachedIds
                            val prog = downloadProgress[track.id]
                            Box(
                                Modifier.clip(CircleShape)
                                    .background(if (cached) XmlyColors.AccentSoft else XmlyColors.ChipBg)
                                    .pressClickable(scale = 0.92f) { onToggleDownload(track) }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    when {
                                        prog != null && prog >= 0f -> "${(prog * 100).toInt()}%"
                                        prog != null -> "缓存中"
                                        cached -> "已缓存"
                                        else -> "缓存"
                                    },
                                    style = XmlyType.Caption, fontWeight = FontWeight.SemiBold,
                                    color = if (cached) XmlyColors.AccentDeep else XmlyColors.TextSecondary,
                                )
                            }
                        }
                    }
                    if (index < tracks.lastIndex && !active) {
                        Box(
                            Modifier.fillMaxWidth()
                                .padding(start = 54.dp, end = 20.dp)
                                .height(0.5.dp)
                                .background(XmlyColors.Divider)
                        )
                    }
                }
            }
            if (canLoadMore && onLoadMore != null) {
                item {
                    Box(
                        Modifier.fillMaxWidth().padding(16.dp)
                            .clip(CircleShape).background(XmlyColors.ChipBg)
                            .pressClickable { onLoadMore() }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("加载更多曲目", style = XmlyType.BodyRegular, color = XmlyColors.TextPrimary) }
                }
            }
            item { Spacer(Modifier.height(bottomInset)) }
        }
        }
    }
}

@Composable
fun PlayerScreen(
    player: PlayerController,
    onBack: () -> Unit,
    onOpenComments: (() -> Unit)? = null,
    currentCached: Boolean = false,
    currentDownloadProgress: Float? = null,
    onToggleCacheCurrent: (() -> Unit)? = null,
    onOpenAlbum: (() -> Unit)? = null,
    onAddCurrentToPlaylist: (() -> Unit)? = null,
    // 跳过片头/片尾每本专辑独立：值是当前专辑的，保存只写当前专辑
    skipIntroSec: Int = 0,
    onSkipIntroSec: ((Int) -> Unit)? = null,
    skipOutroSec: Int = 0,
    onSkipOutroSec: ((Int) -> Unit)? = null,
    skipInitiallyExpanded: Boolean = false,
) {
    val track = player.currentTrack
    // 展开/编辑态按专辑记：切到别的书自动收起，不把上一本的编辑态带过去
    var skipExpanded by remember(track?.albumId) { mutableStateOf(skipInitiallyExpanded) }
    var editingSkip by remember(track?.albumId) { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize()) {
        // 封面真模糊背景：放大 + 强模糊 + 饱和保留，上面压一层向底色过渡的渐变
        CoverImage(
            player.currentCoverUrl,
            Modifier.fillMaxSize().blur(80.dp),
            corner = 0.dp,
            placeholderIconSize = 0.dp,
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to XmlyColors.Bg.copy(alpha = 0.18f),
                    0.45f to XmlyColors.Bg.copy(alpha = 0.38f),
                    1f to XmlyColors.Bg.copy(alpha = 0.94f),
                )
            )
        )
        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GlassCircleButton(onClick = onBack) {
                    Icon(
                        imageVector = MiuixIcons.Regular.ExpandMore,
                        contentDescription = "收起",
                        tint = XmlyColors.TextPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                // 专辑名玻璃药丸（无专辑名不显示空药丸）
                if (player.currentAlbumTitle.isNotBlank()) Box(
                    // 长专辑名封顶宽度省略，不把返回钮/右侧留白挤没
                    modifier = Modifier.widthIn(max = 190.dp).clip(CircleShape)
                        .background(XmlyColors.GlassFallback)
                        .border(0.8.dp, XmlyColors.GlassBorder, CircleShape)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(player.currentAlbumTitle, style = XmlyType.Meta,
                        fontWeight = FontWeight.Medium, color = XmlyColors.TextSecondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(40.dp))
            }
            Spacer(Modifier.height(20.dp))
            val coverScale by animateFloatAsState(
                targetValue = if (player.playWhenReady) 1f else 0.94f,
                animationSpec = XmlyMotion.playerExpand(), label = "playerCoverScale",
            )
            Box(
                Modifier.size(252.dp).graphicsLayer {
                    scaleX = coverScale; scaleY = coverScale
                },
            ) {
                CoverImage(
                    player.currentCoverUrl,
                    Modifier.fillMaxSize().shadow(
                        32.dp, RoundedCornerShape(XmlyRadius.CoverLarge),
                        clip = false,
                        ambientColor = XmlyColors.Accent.copy(alpha = 0.30f),
                        spotColor = XmlyColors.Accent.copy(alpha = 0.38f),
                    ),
                    corner = XmlyRadius.CoverLarge,
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(track?.title ?: "未在播放", style = XmlyType.Title,
                color = XmlyColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center)
            Spacer(Modifier.height(7.dp))
            Text(player.currentAlbumTitle, style = XmlyType.BodyRegular,
                color = XmlyColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // 加载/失败状态必须看得见：旧版失败时只有 --:--，不知道发生了什么
            when {
                player.errorMessage != null -> {
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier.clip(CircleShape)
                            .background(XmlyColors.AccentSoft)
                            .pressClickable(scale = 0.96f) { player.retry() }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text("${player.errorMessage} · 点这里重试",
                            style = XmlyType.Meta, fontWeight = FontWeight.Medium,
                            color = XmlyColors.AccentDeep, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(14.dp))
                }
                player.isLoading -> {
                    Spacer(Modifier.height(12.dp))
                    Text("正在加载…", style = XmlyType.Meta, color = XmlyColors.TextSecondary)
                    Spacer(Modifier.height(14.dp))
                }
                else -> Spacer(Modifier.height(26.dp))
            }
            // 声波形进度单独成组合：positionMs 每秒变化只重组进度区，
            // 不拖全屏 80dp 模糊封面背景和整页每秒重画（性能审计）。
            PlayerProgressSection(player)
            Spacer(Modifier.height(20.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(38.dp),
            ) {
                Box(
                    Modifier.size(56.dp)
                        .graphicsLayer {
                            alpha = if (
                                player.hasPrev || player.queueContextLoading ||
                                player.currentTrack != null
                            ) 1f else 0.28f
                        }
                        .pressClickable(scale = 0.90f) { player.playPrev() },
                    contentAlignment = Alignment.Center,
                ) { SkipGlyph(next = false, color = XmlyColors.TextPrimary, size = 32.dp) }
                Box(
                    modifier = Modifier.size(78.dp)
                        .shadow(20.dp, CircleShape, clip = false,
                            ambientColor = XmlyColors.Shadow.copy(alpha = 0.28f),
                            spotColor = XmlyColors.Shadow.copy(alpha = 0.34f))
                        .clip(CircleShape)
                        .background(XmlyColors.InverseBg)
                        .pressClickable(scale = 0.94f) { player.toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    PlayPauseGlyph(playing = player.playWhenReady, color = XmlyColors.InverseFg, size = 30.dp)
                }
                Box(
                    Modifier.size(56.dp)
                        .graphicsLayer {
                            alpha = if (
                                player.hasNext || player.queueContextLoading || player.queueHasMore
                            ) 1f else 0.28f
                        }
                        .pressClickable(scale = 0.90f) { player.playNext() },
                    contentAlignment = Alignment.Center,
                ) { SkipGlyph(next = true, color = XmlyColors.TextPrimary, size = 32.dp) }
            }
            Spacer(Modifier.height(16.dp))
            // 底部功能区：一块玻璃面板等分格，不再两排药丸横滑挤堆。
            // 上行播放设置（值+名），下行内容动作（图标+名）；格子等宽对齐，
            // 窄屏也不溢出、不裁切。面板 24 − 内边距 6 = 格子 18，同心圆角；
            // 面板总高与旧两排药丸相当，整页高度不涨。
            Column(
                Modifier.fillMaxWidth()
                    .shadow(16.dp, RoundedCornerShape(24.dp), clip = false,
                        ambientColor = XmlyColors.Shadow.copy(alpha = 0.10f),
                        spotColor = XmlyColors.Shadow.copy(alpha = 0.14f))
                    .clip(RoundedCornerShape(24.dp))
                    .background(XmlyColors.GlassFallback)
                    .border(0.8.dp, XmlyColors.GlassBorder, RoundedCornerShape(24.dp))
                    .padding(6.dp),
            ) {
                Row(Modifier.fillMaxWidth()) {
                    PlayerValueCell(Modifier.weight(1f), "−15s", "快退") {
                        player.seekBy(-15_000)
                    }
                    PlayerValueCell(Modifier.weight(1f), "+15s", "快进") {
                        player.seekBy(15_000)
                    }
                    PlayerValueCell(
                        Modifier.weight(1f), "${player.speed}×", "倍速",
                        active = player.speed != 1.0f,
                    ) { player.cycleSpeed() }
                    SleepTimerCell(Modifier.weight(1f), player)
                }
                if (onOpenComments != null || onToggleCacheCurrent != null ||
                    onOpenAlbum != null || onAddCurrentToPlaylist != null
                ) {
                    Box(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .height(0.8.dp)
                            .background(XmlyColors.Divider)
                    )
                    Row(Modifier.fillMaxWidth()) {
                        if (onOpenAlbum != null) PlayerIconCell(
                            Modifier.weight(1f),
                            MiuixIcons.Regular.Playlist, "节目列表",
                        ) { onOpenAlbum() }
                        if (onAddCurrentToPlaylist != null) PlayerIconCell(
                            Modifier.weight(1f),
                            MiuixIcons.Regular.AddCircle, "加入列表",
                        ) { onAddCurrentToPlaylist() }
                        if (onOpenComments != null) PlayerIconCell(
                            Modifier.weight(1f),
                            MiuixIcons.Regular.Messages, "评论",
                        ) { onOpenComments() }
                        if (onToggleCacheCurrent != null) PlayerIconCell(
                            Modifier.weight(1f),
                            MiuixIcons.Regular.Download,
                            when {
                                currentDownloadProgress != null &&
                                    currentDownloadProgress >= 0f ->
                                    "缓存 ${(currentDownloadProgress * 100).toInt()}%"
                                currentDownloadProgress != null -> "缓存中"
                                currentCached -> "删除缓存"
                                else -> "离线缓存"
                            },
                            active = currentCached || currentDownloadProgress != null,
                        ) { onToggleCacheCurrent() }
                    }
                }
                // 跳过片头片尾（每本专辑独立，2026-12-29 lin 要求放播放页）：
                // 面板第三行常驻显示这本书当前值，点开填秒数，只对这本书生效。
                // 封面/间距已收紧腾出这一行，首屏不用划就能看到入口。
                if (onSkipIntroSec != null || onSkipOutroSec != null) {
                    Box(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .height(0.8.dp)
                            .background(XmlyColors.Divider)
                    )
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .pressClickable(scale = 0.99f) {
                                skipExpanded = !skipExpanded
                                if (!skipExpanded) editingSkip = null
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("跳过片头片尾", style = XmlyType.BodyRegular,
                                fontWeight = FontWeight.Medium,
                                color = XmlyColors.TextPrimary)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "这本书：片头" +
                                    (if (skipIntroSec > 0) "${skipIntroSec}秒" else "关") +
                                    " · 片尾" +
                                    (if (skipOutroSec > 0) "${skipOutroSec}秒" else "关"),
                                style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Box(
                            Modifier.clip(CircleShape).background(XmlyColors.ChipBg)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(if (skipExpanded) "收起" else "设置",
                                style = XmlyType.Caption, fontWeight = FontWeight.SemiBold,
                                color = XmlyColors.TextSecondary)
                        }
                    }
                    if (skipExpanded) {
                        Box(
                            Modifier.fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .height(0.8.dp)
                                .background(XmlyColors.Divider)
                        )
                        SkipSecondsRow(
                            title = "跳过片头",
                            subtitle = "新集起播自动跳过开头，秒数自己填",
                            seconds = skipIntroSec,
                            editing = editingSkip == "intro",
                            onToggleEdit = {
                                editingSkip = if (editingSkip == "intro") null else "intro"
                            },
                            onSave = { onSkipIntroSec?.invoke(it); editingSkip = null },
                        )
                        Box(
                            Modifier.fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .height(0.8.dp)
                                .background(XmlyColors.Divider)
                        )
                        SkipSecondsRow(
                            title = "跳过片尾",
                            subtitle = "剩余进入片尾自动下一集，秒数自己填",
                            seconds = skipOutroSec,
                            editing = editingSkip == "outro",
                            onToggleEdit = {
                                editingSkip = if (editingSkip == "outro") null else "outro"
                            },
                            onSave = { onSkipOutroSec?.invoke(it); editingSkip = null },
                        )
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun PlayerProgressSection(player: PlayerController) {
    val fraction = if (player.durationMs > 0) {
        (player.positionMs.toFloat() / player.durationMs).coerceIn(0f, 1f)
    } else 0f
    WaveformProgress(fraction) { f ->
        if (player.durationMs > 0) player.seekTo((player.durationMs * f).toLong())
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth()) {
        Text(formatMs(player.positionMs), style = XmlyType.Caption,
            color = XmlyColors.TextSecondary)
        Spacer(Modifier.weight(1f))
        Text(
            if (player.durationMs > 0) formatMs(player.durationMs) else "--:--",
            style = XmlyType.Caption, color = XmlyColors.TextTertiary,
        )
    }
}

@Composable
private fun SleepTimerCell(modifier: Modifier, player: PlayerController) {
    // 倒计时每秒变化只重组这一格，不拖播放页整页。
    PlayerValueCell(
        modifier,
        if (player.sleepTimerMinutes > 0) formatMs(player.sleepRemainingMs) else "未设",
        "定时",
        active = player.sleepTimerMinutes > 0,
    ) { player.cycleSleepTimer() }
}

 /** 播放页功能面板上行格：大值 + 小名（如 1.0× / 倍速），生效时橙色。 */
@Composable
private fun PlayerValueCell(
    modifier: Modifier,
    value: String,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        modifier.height(48.dp)
            .clip(RoundedCornerShape(18.dp))
            .pressClickable(scale = 0.96f, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            value,
            style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            color = if (active) XmlyColors.Accent else XmlyColors.TextPrimary,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = TextStyle(fontSize = 11.sp),
            color = XmlyColors.TextSecondary,
            maxLines = 1,
        )
    }
}

/** 播放页功能面板下行格：图标 + 小名（如 节目列表），生效时橙色。 */
@Composable
private fun PlayerIconCell(
    modifier: Modifier,
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (active) XmlyColors.Accent else XmlyColors.TextPrimary
    Column(
        modifier.height(52.dp)
            .clip(RoundedCornerShape(18.dp))
            .pressClickable(scale = 0.96f, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            style = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
            color = if (active) XmlyColors.Accent else XmlyColors.TextSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun GlassPill(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .shadow(10.dp, CircleShape, clip = false,
                ambientColor = XmlyColors.Shadow.copy(alpha = 0.08f),
                spotColor = XmlyColors.Shadow.copy(alpha = 0.12f))
            .clip(CircleShape)
            .background(XmlyColors.GlassFallback)
            .border(0.8.dp, XmlyColors.GlassBorder, CircleShape)
            .pressClickable(scale = 0.94f, onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 11.dp)
    ) {
        Text(text, style = XmlyType.BodyRegular, fontWeight = FontWeight.Medium,
            color = XmlyColors.TextPrimary)
    }
}

@Composable
fun SubscriptionScreen(
    loggedIn: Boolean,
    albums: List<Album>,
    loading: Boolean,
    message: String?,
    onRefresh: () -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onGoMine: () -> Unit,
    bottomInset: androidx.compose.ui.unit.Dp = 190.dp,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = XmlySpace.Page),
        verticalArrangement = Arrangement.spacedBy(XmlySpace.Gap),
    ) {
        item {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("订阅", style = XmlyType.Display, color = XmlyColors.TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (loggedIn) "已与喜马拉雅账号同步" else "登录后同步账号订阅",
                        style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary,
                    )
                }
                if (loggedIn) GlassPill(if (loading) "同步中…" else "刷新同步") { if (!loading) onRefresh() }
            }
            message?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, style = XmlyType.Meta, color = XmlyColors.Accent, lineHeight = 19.sp)
            }
            Spacer(Modifier.height(8.dp))
            if (!loggedIn) {
                EmptyCard("还没有登录", "去「我的」用喜马拉雅 App 扫码，订阅会自动同步过来。", "去登录", onGoMine)
            } else if (!loading && albums.isEmpty()) {
                EmptyCard("暂无订阅", "账号里订阅的专辑会显示在这里。", "重新同步", onRefresh)
            }
        }
        itemsIndexed(albums) { index, album -> AlbumRow(album, entranceIndex = index) { onOpenAlbum(album) } }
        item { Spacer(Modifier.height(bottomInset)) }
    }
}

@Composable
private fun EmptyCard(title: String, body: String, action: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(XmlyRadius.Card))
            .background(XmlyColors.Card).border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Card))
            .padding(20.dp)
    ) {
        Text(title, style = XmlyType.Body, color = XmlyColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(body, style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary, lineHeight = 21.sp)
        Spacer(Modifier.height(14.dp))
        GlassPill(action, onClick)
    }
}

@Composable
fun MineScreen(
    loggedIn: Boolean,
    profile: UserProfile?,
    uid: String?,
    qrImageBase64: String?,
    qrMessage: String?,
    qrExpired: Boolean = false,
    onRefreshQr: () -> Unit,
    cookieDraft: String,
    onCookieDraftChange: (String) -> Unit,
    onSaveCookie: () -> Unit,
    onClearCookie: () -> Unit,
    onSync: () -> Unit,
    syncing: Boolean,
    subscriptions: List<Album>,
    likedTracks: List<Track>,
    following: List<Anchor>,
    history: List<HistoryItem>,
    cloudHistory: List<CloudHistoryItem> = emptyList(),
    cloudHistoryMessage: String? = null,
    onOpenAlbum: (Album) -> Unit,
    onPlayTrack: (Track, String, String?, Long) -> Unit,
    onClearHistory: () -> Unit,
    message: String?,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeMode: ((ThemeMode) -> Unit)? = null,
    downloads: List<CachedTrack> = emptyList(),
    downloadsTotalBytes: Long = 0,
    downloadError: String? = null,
    onPlayCached: ((CachedTrack) -> Unit)? = null,
    onDeleteCached: ((CachedTrack) -> Unit)? = null,
    onClearDownloads: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    onOpenSubscriptions: (() -> Unit)? = null,
    onSearchAnchor: ((Anchor) -> Unit)? = null,
    playlists: List<Playlist> = emptyList(),
    onOpenPlaylist: ((Playlist) -> Unit)? = null,
    onCreatePlaylist: ((String) -> Unit)? = null,
    bottomInset: androidx.compose.ui.unit.Dp = 190.dp,
) {
    var showAllHistory by remember { mutableStateOf(false) }
    var showAllFollowing by remember { mutableStateOf(false) }
    var showAllLiked by remember { mutableStateOf(false) }
    var showAllLocalHistory by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmClearDownloads by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    // 两段确认复位：登录态变化（退出后又登录/登录后退出）全部清掉，
    // 避免回来时按钮还停在「确认退出」一点就真退；进入确认态 4 秒
    // 不点自动取消，下方另有显式「取消」路径。
    LaunchedEffect(loggedIn) {
        confirmLogout = false
        confirmClearDownloads = false
        confirmClearHistory = false
    }
    LaunchedEffect(confirmLogout) {
        if (confirmLogout) { delay(4_000); confirmLogout = false }
    }
    LaunchedEffect(confirmClearDownloads) {
        if (confirmClearDownloads) { delay(4_000); confirmClearDownloads = false }
    }
    LaunchedEffect(confirmClearHistory) {
        if (confirmClearHistory) { delay(4_000); confirmClearHistory = false }
    }
    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding()
            .padding(horizontal = XmlySpace.Page).imePadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("我的", style = XmlyType.Display, color = XmlyColors.TextPrimary,
                modifier = Modifier.weight(1f))
            if (onOpenSettings != null) {
                Box(
                    Modifier.clip(CircleShape).background(XmlyColors.Card)
                        .border(0.5.dp, XmlyColors.CardBorder, CircleShape)
                        .pressClickable(scale = 0.94f, onClick = onOpenSettings)
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text("设置", style = XmlyType.BodyRegular, fontWeight = FontWeight.SemiBold,
                        color = XmlyColors.TextPrimary)
                }
            }
        }
        Spacer(Modifier.height(20.dp))

        if (loggedIn) {
            VipAccountCard(
                profile = profile, uid = uid, syncing = syncing, onSync = onSync,
                stats = listOf(
                    subscriptions.size to "订阅",
                    likedTracks.size to "喜欢",
                    following.size to "关注",
                    (if (cloudHistory.isNotEmpty()) cloudHistory.size else history.size) to "历史",
                ),
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                message?.let {
                    Text(it, style = XmlyType.Meta, color = XmlyColors.Accent,
                        lineHeight = 19.sp, modifier = Modifier.weight(1f))
                } ?: Spacer(Modifier.weight(1f))
                if (confirmLogout) {
                    Text(
                        "取消",
                        style = XmlyType.Meta, fontWeight = FontWeight.Medium,
                        color = XmlyColors.TextSecondary,
                        modifier = Modifier.pressClickable(scale = 0.94f) {
                            confirmLogout = false
                        }.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
                Text(
                    if (confirmLogout) "确认退出" else "退出登录",
                    style = XmlyType.Meta, fontWeight = FontWeight.Medium,
                    color = if (confirmLogout) XmlyColors.AccentDeep
                        else XmlyColors.TextSecondary,
                    modifier = Modifier.pressClickable(scale = 0.94f) {
                        if (confirmLogout) {
                            // 执行前先复位：退出后重新登录不残留确认态
                            confirmLogout = false
                            onClearCookie()
                        } else confirmLogout = true
                    }.padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        } else {
            // 未登录：白卡扫码 + Cookie 备用（功能不变）
            Column(
                modifier = Modifier.fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(XmlyRadius.Card), clip = false,
                        ambientColor = XmlyColors.Shadow.copy(alpha = 0.06f),
                        spotColor = XmlyColors.Shadow.copy(alpha = 0.09f))
                    .clip(RoundedCornerShape(XmlyRadius.Card)).background(XmlyColors.Card)
                    .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Card))
                    .padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(56.dp).clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(0xFFFFB59A), XmlyColors.AccentDeep))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MiuixIcons.Regular.ContactsCircle, null, tint = Color.White,
                            modifier = Modifier.size(32.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("未登录", style = XmlyType.Body, color = XmlyColors.TextPrimary)
                        Spacer(Modifier.height(3.dp))
                        Text("扫码登录后同步订阅、喜欢和关注",
                            style = XmlyType.Meta, color = XmlyColors.TextSecondary)
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text("扫码登录", style = XmlyType.Body, color = XmlyColors.TextPrimary)
                Spacer(Modifier.height(6.dp))
                Text("用喜马拉雅 App 扫一扫确认。登录信息只保存在这台手机上。",
                    style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary, lineHeight = 21.sp)
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (qrImageBase64 != null) {
                        QrImage(qrImageBase64, Modifier.size(168.dp))
                    } else {
                        Box(
                            Modifier.size(168.dp).clip(RoundedCornerShape(16.dp)).background(XmlyColors.Bg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (qrExpired) "二维码已过期" else "二维码生成中…",
                                style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                            )
                        }
                    }
                }
                qrMessage?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, style = XmlyType.Meta, color = XmlyColors.Accent,
                        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    GlassPill("刷新二维码", onRefreshQr)
                }
                Spacer(Modifier.height(16.dp))
                Text("备用：粘贴网页 Cookie", style = XmlyType.Body, color = XmlyColors.TextPrimary)
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier.fillMaxWidth().height(76.dp)
                        .clip(RoundedCornerShape(XmlyRadius.NestedInput)).background(XmlyColors.Bg)
                        .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.NestedInput)).padding(14.dp)
                ) {
                    if (cookieDraft.isEmpty()) {
                        Text("粘贴 Cookie…", style = XmlyType.BodyRegular, color = XmlyColors.TextTertiary)
                    }
                    BasicTextField(
                        value = cookieDraft,
                        onValueChange = onCookieDraftChange,
                        textStyle = TextStyle(fontSize = 13.sp, color = XmlyColors.TextPrimary),
                        cursorBrush = SolidColor(XmlyColors.Accent),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.height(14.dp))
                PrimaryPill("验证并登录", onSaveCookie)
                message?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, style = XmlyType.Meta, color = XmlyColors.Accent, lineHeight = 19.sp)
                }
            }
        }

        // 外观：跟随系统 / 浅色 / 深色
        if (onThemeMode != null) {
            Spacer(Modifier.height(24.dp))
            SectionTitle("外观", if (XmlyColors.dark) "当前深色" else "当前浅色")
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(XmlyColors.ChipBg).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(
                    ThemeMode.SYSTEM to "跟随系统",
                    ThemeMode.LIGHT to "浅色",
                    ThemeMode.DARK to "深色",
                ).forEach { (mode, label) ->
                    val selected = themeMode == mode
                    Box(
                        Modifier.weight(1f).clip(CircleShape)
                            .background(if (selected) XmlyColors.Card else Color.Transparent)
                            .pressClickable(scale = 0.96f) { onThemeMode(mode) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, style = XmlyType.BodyRegular,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) XmlyColors.TextPrimary else XmlyColors.TextSecondary)
                    }
                }
            }
        }

        // 播放列表：本机自建多列表，跨专辑连播（未登录也能用）
        if (onOpenPlaylist != null && onCreatePlaylist != null) {
            Spacer(Modifier.height(24.dp))
            PlaylistSection(
                playlists = playlists,
                onOpen = onOpenPlaylist,
                onCreate = onCreatePlaylist,
            )
        }

        // 离线缓存：单集缓存列表，断网可播
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("离线缓存", style = XmlyType.Section, color = XmlyColors.TextPrimary)
                Spacer(Modifier.height(3.dp))
                Text(
                    if (downloads.isEmpty()) "在专辑页点「缓存」，节目就能断网听"
                    else "${downloads.size} 集 · 共 ${formatBytes(downloadsTotalBytes)}",
                    style = XmlyType.Caption, color = XmlyColors.TextTertiary,
                )
            }
            if (downloads.isNotEmpty() && onClearDownloads != null) {
                if (confirmClearDownloads) {
                    GlassPill("取消") { confirmClearDownloads = false }
                    Spacer(Modifier.width(8.dp))
                }
                GlassPill(if (confirmClearDownloads) "确认清空" else "清空") {
                    if (confirmClearDownloads) {
                        confirmClearDownloads = false
                        onClearDownloads()
                    } else confirmClearDownloads = true
                }
            }
        }
        downloadError?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, style = XmlyType.Meta, color = XmlyColors.Accent, lineHeight = 19.sp)
        }
        if (downloads.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            downloads.forEach { item ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(XmlyRadius.Row))
                        .background(XmlyColors.Card)
                        .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Row))
                        .pressClickable(scale = 0.985f) { onPlayCached?.invoke(item) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CoverImage(item.coverUrl, Modifier.size(52.dp), corner = XmlyRadius.CoverSmall)
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.track.title, style = XmlyType.BodyRegular,
                            fontWeight = FontWeight.Medium, color = XmlyColors.TextPrimary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            listOfNotNull(
                                item.albumTitle.ifBlank { null },
                                formatBytes(item.sizeBytes),
                                if (item.track.durationSec > 0) formatDuration(item.track.durationSec) else null,
                            ).joinToString(" · "),
                            style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.clip(CircleShape).background(XmlyColors.ChipBg)
                            .pressClickable(scale = 0.92f) { onDeleteCached?.invoke(item) }
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Text("删除", style = XmlyType.Caption, fontWeight = FontWeight.SemiBold,
                            color = XmlyColors.TextSecondary)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        // 云端行显示/起播断点要与本机合并结果一致：本机记录更新时
        // 用本机断点，不能拿云端原始 breakSecond 把进度倒退。
        val localByTrack = history.associateBy { it.track.id }
        fun mergedCloudPosition(item: CloudHistoryItem): Long {
            val local = localByTrack[item.track.id]
            return if (local != null && local.updatedAtMs >= item.startedAtMs) {
                local.positionMs
            } else item.breakSecond * 1000L
        }
        // 继续收听（v3）：最近一条云端/本机记录大卡 + 断点进度
        val cloudFirst = cloudHistory.firstOrNull()
        val localFirst = history.firstOrNull()
        // 本机刚听的比云端新时继续收听显示本机，不能被旧云端盖掉。
        val continueLocal = if (
            localFirst != null &&
            (cloudFirst == null || localFirst.updatedAtMs > cloudFirst.startedAtMs)
        ) localFirst else null
        val continueCloud = if (continueLocal == null) cloudFirst else null
        if (continueCloud != null || continueLocal != null) {
            Spacer(Modifier.height(24.dp))
            SectionTitle("继续收听", if (continueCloud != null) "云端同步" else "本机记录")
            Spacer(Modifier.height(12.dp))
            if (continueCloud != null) {
                val continuePos = mergedCloudPosition(continueCloud)
                ContinueCard(
                    title = continueCloud.track.title,
                    subtitle = "${continueCloud.group} · 上次听到 " +
                        formatMs(continuePos) +
                        if (continueCloud.track.durationSec > 0)
                            " / ${formatDuration(continueCloud.track.durationSec)}" else "",
                    coverUrl = continueCloud.coverUrl,
                    fraction = if (continueCloud.track.durationSec > 0)
                        continuePos / 1000f / continueCloud.track.durationSec else 0f,
                ) {
                    onPlayTrack(continueCloud.track, continueCloud.albumTitle,
                        continueCloud.coverUrl, continuePos)
                }
            } else if (continueLocal != null) {
                ContinueCard(
                    title = continueLocal.track.title,
                    subtitle = continueLocal.albumTitle +
                        if (continueLocal.positionMs > 5000)
                            " · 上次听到 ${formatMs(continueLocal.positionMs)}" else "",
                    coverUrl = continueLocal.coverUrl,
                    fraction = if (continueLocal.track.durationSec > 0)
                        continueLocal.positionMs / 1000f / continueLocal.track.durationSec else 0f,
                ) { onPlayTrack(continueLocal.track, continueLocal.albumTitle, continueLocal.coverUrl, 0L) }
            }
        }

        // 收听历史封面墙（v3）+ 全部展开
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text("收听历史", style = XmlyType.Section, color = XmlyColors.TextPrimary)
            Spacer(Modifier.weight(1f))
            if (loggedIn && cloudHistory.isNotEmpty()) {
                Text(
                    if (showAllHistory) "收起" else "全部 ${cloudHistory.size} 条 ›",
                    style = XmlyType.Caption, color = XmlyColors.TextTertiary,
                    modifier = Modifier.pressClickable(scale = 0.94f) {
                        showAllHistory = !showAllHistory
                    }.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            } else {
                Text(if (loggedIn) "账号云端同步" else "登录后同步官方历史",
                    style = XmlyType.Caption, color = XmlyColors.TextTertiary)
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            !loggedIn -> Text("扫码登录后，这里会同步你在喜马拉雅官方 App 的收听历史。",
                style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary)
            cloudHistory.isNotEmpty() -> {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    cloudHistory.take(12).forEach { item ->
                        Column(
                            Modifier.width(84.dp)
                                .pressClickable(scale = 0.96f) {
                                    onPlayTrack(item.track, item.albumTitle, item.coverUrl,
                                        mergedCloudPosition(item))
                                }
                        ) {
                            CoverImage(item.coverUrl, Modifier.size(84.dp), corner = 18.dp)
                            Spacer(Modifier.height(8.dp))
                            Text(item.track.title, style = XmlyType.Meta,
                                fontWeight = FontWeight.SemiBold, color = XmlyColors.TextPrimary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(2.dp))
                            Text(item.group, style = XmlyType.Caption, color = XmlyColors.TextTertiary)
                        }
                    }
                }
                if (showAllHistory) {
                    Spacer(Modifier.height(16.dp))
                    var lastGroup: String? = null
                    cloudHistory.forEach { item ->
                        if (item.group != lastGroup) {
                            lastGroup = item.group
                            Text(item.group, style = XmlyType.Meta, color = XmlyColors.TextTertiary)
                            Spacer(Modifier.height(8.dp))
                        }
                        TrackMiniRow(
                            item.track.title,
                            item.albumTitle +
                                if (mergedCloudPosition(item) > 5_000)
                                    " · 上次听到 ${formatMs(mergedCloudPosition(item))}" else "",
                            item.coverUrl,
                        ) {
                            onPlayTrack(item.track, item.albumTitle, item.coverUrl,
                                mergedCloudPosition(item))
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
            cloudHistoryMessage != null -> Text(cloudHistoryMessage,
                style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary)
            syncing -> Text("正在同步云端历史…",
                style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary)
            else -> Text("云端还没有收听记录。在官方 App 听一集，回来点同步就能看到。",
                style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary)
        }

        // 关注的主播（v3 单卡行）
        if (loggedIn && following.isNotEmpty()) {
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                SectionTitle("关注的主播", "账号云端同步")
                Spacer(Modifier.weight(1f))
                if (following.size > 10) {
                    Text(
                        if (showAllFollowing) "收起" else "全部 ${following.size} 位 ›",
                        style = XmlyType.Caption, color = XmlyColors.TextTertiary,
                        modifier = Modifier.pressClickable(scale = 0.94f) {
                            showAllFollowing = !showAllFollowing
                        }.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier.fillMaxWidth()
                    .shadow(6.dp, RoundedCornerShape(XmlyRadius.Card), clip = false,
                        ambientColor = XmlyColors.Shadow.copy(alpha = 0.05f),
                        spotColor = XmlyColors.Shadow.copy(alpha = 0.08f))
                    .clip(RoundedCornerShape(XmlyRadius.Card)).background(XmlyColors.Card)
                    .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Card))
                    .padding(vertical = 4.dp)
            ) {
                val visibleFollowing =
                    if (showAllFollowing) following else following.take(10)
                visibleFollowing.forEachIndexed { i, anchor ->
                    Row(
                        Modifier.fillMaxWidth()
                            .then(
                                if (onSearchAnchor != null) {
                                    Modifier.pressClickable(scale = 0.99f) {
                                        onSearchAnchor(anchor)
                                    }
                                } else Modifier
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverImage(anchor.coverUrl, Modifier.size(46.dp), corner = XmlyRadius.CoverSmall)
                        Spacer(Modifier.width(13.dp))
                        Column(Modifier.weight(1f)) {
                            Text(anchor.nickname, style = XmlyType.BodyRegular,
                                fontWeight = FontWeight.SemiBold, color = XmlyColors.TextPrimary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                listOfNotNull(
                                    if (anchor.albumCount > 0) "${anchor.albumCount}个专辑" else null,
                                    if (anchor.fansCount > 0) "${formatCount(anchor.fansCount)} 粉丝" else null,
                                    if (onSearchAnchor != null) "点看专辑" else null,
                                ).joinToString(" · "),
                                style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                            )
                        }
                    }
                    if (i < visibleFollowing.lastIndex) {
                        Box(Modifier.fillMaxWidth().padding(start = 73.dp, end = 14.dp)
                            .height(0.5.dp).background(XmlyColors.Divider))
                    }
                }
            }
        }

        if (loggedIn && subscriptions.isNotEmpty()) {
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                SectionTitle("我的订阅", "账号云端同步")
                Spacer(Modifier.weight(1f))
                if (subscriptions.size > 5 && onOpenSubscriptions != null) {
                    Text(
                        "全部 ${subscriptions.size} 本 ›",
                        style = XmlyType.Caption, color = XmlyColors.TextTertiary,
                        modifier = Modifier.pressClickable(scale = 0.94f) {
                            onOpenSubscriptions()
                        }.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            subscriptions.take(5).forEachIndexed { index, album ->
                AlbumRow(album, entranceIndex = index) { onOpenAlbum(album) }
                Spacer(Modifier.height(10.dp))
            }
        }

        if (loggedIn && likedTracks.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                SectionTitle("我喜欢的声音", "账号云端同步")
                Spacer(Modifier.weight(1f))
                if (likedTracks.size > 10) {
                    Text(
                        if (showAllLiked) "收起" else "全部 ${likedTracks.size} 集 ›",
                        style = XmlyType.Caption, color = XmlyColors.TextTertiary,
                        modifier = Modifier.pressClickable(scale = 0.94f) {
                            showAllLiked = !showAllLiked
                        }.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            (if (showAllLiked) likedTracks else likedTracks.take(10)).forEach { track ->
                TrackMiniRow(track.title, track.albumTitle ?: track.anchorName ?: "", track.coverUrl) {
                    onPlayTrack(track, track.albumTitle.orEmpty(), track.coverUrl, 0L)
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        // 本机历史（听屿里播过的 + 断点）
        if (history.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("本机记录", style = XmlyType.Section, color = XmlyColors.TextPrimary)
                    Spacer(Modifier.height(3.dp))
                    Text("听屿里播放过的节目与断点",
                        style = XmlyType.Caption, color = XmlyColors.TextTertiary)
                }
                if (history.size > 20) {
                    Text(
                        if (showAllLocalHistory) "收起" else "全部 ${history.size} 条",
                        style = XmlyType.Caption, color = XmlyColors.TextTertiary,
                        modifier = Modifier.pressClickable(scale = 0.94f) {
                            showAllLocalHistory = !showAllLocalHistory
                        }.padding(horizontal = 6.dp, vertical = 6.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                if (confirmClearHistory) {
                    GlassPill("取消") { confirmClearHistory = false }
                    Spacer(Modifier.width(8.dp))
                }
                GlassPill(if (confirmClearHistory) "确认清空" else "清空") {
                    if (confirmClearHistory) {
                        confirmClearHistory = false
                        onClearHistory()
                    } else confirmClearHistory = true
                }
            }
            Spacer(Modifier.height(12.dp))
            (if (showAllLocalHistory) history else history.take(20)).forEach { item ->
                TrackMiniRow(
                    item.track.title,
                    item.albumTitle + if (item.positionMs > 5000) " · 续播 ${formatMs(item.positionMs)}" else "",
                    item.coverUrl,
                ) { onPlayTrack(item.track, item.albumTitle, item.coverUrl, 0L) }
                Spacer(Modifier.height(10.dp))
            }
        }
        Spacer(Modifier.height(bottomInset))
    }
}

/** VIP 渐变账号卡（v3）：深棕→橙红、装饰光圈、金徽章、四数统计。 */
@Composable
private fun VipAccountCard(
    profile: UserProfile?,
    uid: String?,
    syncing: Boolean,
    onSync: () -> Unit,
    stats: List<Pair<Int, String>>,
) {
    Box(
        Modifier.fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(28.dp), clip = false,
                ambientColor = Color(0xFFB83A1B).copy(alpha = 0.28f),
                spotColor = Color(0xFFB83A1B).copy(alpha = 0.34f))
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF3A1E14), Color(0xFF8A3418), Color(0xFFD94F22))
                )
            )
    ) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            drawCircle(Color.White.copy(alpha = 0.10f), radius = size.width * 0.34f,
                center = androidx.compose.ui.geometry.Offset(size.width * 0.92f, size.height * 0.05f))
            drawCircle(Color.White.copy(alpha = 0.06f), radius = size.width * 0.22f,
                center = androidx.compose.ui.geometry.Offset(size.width * 0.98f, size.height * 0.72f))
        }
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(62.dp).clip(CircleShape)
                        .border(2.dp, Color.White.copy(alpha = 0.75f), CircleShape)
                ) {
                    if (profile?.avatarUrl != null) {
                        CoverImage(profile.avatarUrl, Modifier.fillMaxSize(), corner = 31.dp)
                    } else {
                        Box(
                            Modifier.fillMaxSize()
                                .background(Brush.linearGradient(
                                    listOf(Color(0xFFFFC4A8), Color(0xFFF26430)))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(MiuixIcons.Regular.ContactsCircle, null, tint = Color.White,
                                modifier = Modifier.size(36.dp))
                        }
                    }
                }
                Spacer(Modifier.width(15.dp))
                Column(Modifier.weight(1f)) {
                    Text(profile?.nickname ?: "已登录",
                        style = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold),
                        color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(7.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.clip(CircleShape)
                                .background(if (profile?.isVip == true) Color(0xFFF7B733)
                                    else Color.White.copy(alpha = 0.22f))
                                .padding(horizontal = 11.dp, vertical = 3.dp)
                        ) {
                            Text(if (profile?.isVip == true) "VIP" else "普通账号",
                                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                color = if (profile?.isVip == true) Color(0xFF5A3200) else Color.White)
                        }
                        Spacer(Modifier.width(9.dp))
                        Text(
                            when {
                                profile?.isVip == true ->
                                    vipRemainingText(profile.vipExpireTime, isVip = profile.isVip) ?: "畅听全站"
                                profile != null -> "uid ${profile.uid}"
                                uid != null -> "uid $uid · 同步中"
                                else -> "正在同步账号…"
                            },
                            style = XmlyType.Meta, color = Color.White.copy(alpha = 0.82f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.18f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                        .pressClickable(scale = 0.94f) { if (!syncing) onSync() }
                        .padding(horizontal = 15.dp, vertical = 8.dp)
                ) {
                    Text(if (syncing) "同步中" else "同步", style = XmlyType.Meta,
                        fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth()) {
                stats.forEach { (count, label) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$count",
                            style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.Bold),
                            color = Color.White)
                        Spacer(Modifier.height(3.dp))
                        Text(label, style = XmlyType.Caption,
                            color = Color.White.copy(alpha = 0.72f))
                    }
                }
            }
        }
    }
}

/** 继续收听大卡（v3）。 */
@Composable
private fun ContinueCard(
    title: String,
    subtitle: String,
    coverUrl: String?,
    fraction: Float,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(XmlyRadius.Card), clip = false,
                ambientColor = XmlyColors.Shadow.copy(alpha = 0.06f),
                spotColor = XmlyColors.Shadow.copy(alpha = 0.09f))
            .clip(RoundedCornerShape(XmlyRadius.Card)).background(XmlyColors.Card)
            .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Card))
            .pressClickable(scale = 0.985f, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(coverUrl, Modifier.size(72.dp), corner = XmlyRadius.ContinueCover)
        Spacer(Modifier.width(15.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = XmlyType.Body, color = XmlyColors.TextPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape)
                .background(XmlyColors.ChipBg)) {
                Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(5.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(
                        listOf(Color(0xFFF97B4A), XmlyColors.AccentDeep))))
            }
        }
        Spacer(Modifier.width(14.dp))
        Box(
            Modifier.size(46.dp)
                .shadow(10.dp, CircleShape, clip = false,
                    ambientColor = XmlyColors.Shadow.copy(alpha = 0.22f),
                    spotColor = XmlyColors.Shadow.copy(alpha = 0.28f))
                .clip(CircleShape).background(XmlyColors.InverseBg),
            contentAlignment = Alignment.Center,
        ) { PlayPauseGlyph(playing = false, color = XmlyColors.InverseFg, size = 19.dp) }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(title, style = XmlyType.Section, color = XmlyColors.TextPrimary)
        Spacer(Modifier.width(8.dp))
        Text(subtitle, style = XmlyType.Caption, color = XmlyColors.TextTertiary)
    }
}

@Composable
private fun TrackMiniRow(title: String, subtitle: String, coverUrl: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(XmlyRadius.Row)).background(XmlyColors.Card)
            .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Row))
            .pressClickable(scale = 0.985f, onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(coverUrl, Modifier.size(52.dp), corner = XmlyRadius.CoverSmall)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = XmlyType.BodyRegular, fontWeight = FontWeight.Medium,
                color = XmlyColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(subtitle, style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun PrimaryPill(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.shadow(12.dp, CircleShape, clip = false,
                ambientColor = XmlyColors.Accent.copy(alpha = 0.28f),
                spotColor = XmlyColors.Accent.copy(alpha = 0.34f))
            .clip(CircleShape)
            .background(Brush.horizontalGradient(listOf(Color(0xFFF97B4A), XmlyColors.AccentDeep)))
            .pressClickable(scale = 0.95f, onClick = onClick)
            .padding(horizontal = 26.dp, vertical = 12.dp)
    ) {
        Text(text, color = Color.White, style = XmlyType.BodyRegular, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QrImage(base64: String, modifier: Modifier = Modifier) {
    val bitmap = remember(base64) {
        runCatching {
            val bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }
    Box(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color.White)
            .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(16.dp)).padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            androidx.compose.foundation.Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "喜马拉雅扫码登录二维码",
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            )
        } else {
            Text("二维码解析失败，请刷新", style = XmlyType.Meta, color = XmlyColors.Accent)
        }
    }
}

/** 评论页（只读）：专辑评论或单集评论，头像/昵称/内容/点赞/回复数。 */
@Composable
fun CommentsScreen(
    title: String,
    comments: List<CommentItem>,
    total: Int,
    loading: Boolean,
    message: String?,
    canLoadMore: Boolean,
    onBack: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: (() -> Unit)? = null,
    bottomInset: androidx.compose.ui.unit.Dp = 190.dp,
) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding()
            .padding(horizontal = XmlySpace.Page)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassCircleButton(onClick = onBack) {
                Icon(MiuixIcons.Regular.Back, contentDescription = "返回",
                    tint = XmlyColors.TextPrimary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("评论", style = XmlyType.Title, color = XmlyColors.TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(
                    if (total > 0) "$title · ${formatCount(total.toLong())} 条" else title,
                    style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        when {
            loading && comments.isEmpty() ->
                Text("加载评论中…", style = XmlyType.Meta, color = XmlyColors.TextSecondary)
            message != null && comments.isEmpty() -> {
                Text(message, style = XmlyType.BodyRegular, color = XmlyColors.Accent, lineHeight = 21.sp)
                if (onRetry != null) {
                    Spacer(Modifier.height(12.dp))
                    GlassPill("重新加载") { onRetry() }
                }
            }
            comments.isEmpty() ->
                Text("还没有评论，来听听大家怎么说——这里暂时是空的。",
                    style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary, lineHeight = 21.sp)
            message != null -> {
                // 加载更多失败也要看得见，不能只剩一个无反应的按钮。
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(message, style = XmlyType.Meta, color = XmlyColors.Accent,
                        lineHeight = 19.sp, modifier = Modifier.weight(1f))
                    if (onRetry != null) {
                        Spacer(Modifier.width(10.dp))
                        GlassPill("重试") { onRetry() }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        // 空/加载/失败状态上面已有文案，不再挂一张满高空白白卡
        if (comments.isNotEmpty() || canLoadMore) LazyColumn(
            Modifier.fillMaxSize()
                .shadow(6.dp, RoundedCornerShape(XmlyRadius.Card), clip = false,
                    ambientColor = XmlyColors.Shadow.copy(alpha = 0.05f),
                    spotColor = XmlyColors.Shadow.copy(alpha = 0.08f))
                .clip(RoundedCornerShape(XmlyRadius.Card))
                .background(XmlyColors.Card)
                .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Card))
                .padding(vertical = 6.dp),
        ) {
            itemsIndexed(comments) { index, comment ->
                Column(Modifier.entrance(index, key = comment.id).fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CoverImage(comment.avatarUrl, Modifier.size(38.dp), corner = 19.dp,
                            placeholderIconSize = 16.dp)
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // 作者名 weight(fill=false)：长名省略让位，
                                // 「优质」徽章不被挤出/压扁；短名徽章紧跟。
                                Text(comment.author, style = XmlyType.BodyRegular,
                                    fontWeight = FontWeight.SemiBold, color = XmlyColors.TextPrimary,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false))
                                if (comment.isHighQuality) {
                                    Spacer(Modifier.width(7.dp))
                                    MetaChip("优质", accent = true)
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                listOfNotNull(
                                    formatCommentTime(comment.createdAtMs),
                                    comment.region,
                                ).joinToString(" · "),
                                style = XmlyType.Caption, color = XmlyColors.TextTertiary,
                            )
                        }
                    }
                    Spacer(Modifier.height(9.dp))
                    Text(comment.content, style = XmlyType.BodyRegular,
                        color = XmlyColors.TextPrimary, lineHeight = 22.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        listOfNotNull(
                            if (comment.likes > 0) "♥ ${formatCount(comment.likes.toLong())}" else null,
                            if (comment.replyCount > 0) "${formatCount(comment.replyCount.toLong())} 回复" else null,
                        ).joinToString("  ·  ").ifBlank { " " },
                        style = XmlyType.Caption, color = XmlyColors.TextTertiary,
                    )
                }
                if (index < comments.lastIndex) {
                    Box(Modifier.fillMaxWidth().padding(start = 65.dp, end = 16.dp)
                        .height(0.5.dp).background(XmlyColors.Divider))
                }
            }
            if (canLoadMore) {
                item {
                    Box(
                        Modifier.fillMaxWidth().padding(16.dp)
                            .clip(CircleShape).background(XmlyColors.ChipBg)
                            .pressClickable { onLoadMore() }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (loading) "加载中…" else "加载更多评论",
                            style = XmlyType.BodyRegular, color = XmlyColors.TextPrimary)
                    }
                }
            }
            item { Spacer(Modifier.height(bottomInset)) }
        }
    }
}

private fun formatCommentTime(ms: Long): String? {
    if (ms <= 0) return null
    val diff = System.currentTimeMillis() - ms
    val day = 24L * 60 * 60 * 1000
    return when {
        diff < 60_000 -> "刚刚"
        diff < 60 * 60_000 -> "${diff / 60_000} 分钟前"
        diff < day -> "${diff / 3_600_000} 小时前"
        diff < 30 * day -> "${diff / day} 天前"
        else -> java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
            .format(java.util.Date(ms))
    }
}

package com.lin.xmly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin.xmly.data.Playlist
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back

/**
 * 播放列表界面（2026-12-26 lin 要求）：本机自建多列表，
 * 我的页区块 + 详情页 + 加入列表弹层。弹层自绘遮罩+卡片，
 * 不用 Miuix OverlayDialog（真 show 全黑，见更新弹窗教训）。
 */

@Composable
fun PlaylistSection(
    playlists: List<Playlist>,
    onOpen: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    var nameDraft by remember { mutableStateOf("") }
    var createError by remember { mutableStateOf<String?>(null) }
    // 创建失败保留草稿：onCreate 无返回值，已知失败只有列表达上限
    // （PlaylistStore 50 个），提交前预检，失败不关表单不清草稿。
    fun submitCreate() {
        if (playlists.size >= 50) {
            createError = "播放列表最多 50 个，先删掉不用的"
            return
        }
        onCreate(nameDraft)
        nameDraft = ""
        creating = false
        createError = null
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("播放列表", style = XmlyType.Section, color = XmlyColors.TextPrimary)
            Spacer(Modifier.height(3.dp))
            Text(
                if (playlists.isEmpty()) "把不同专辑的节目攒成一个列表连着听"
                else "${playlists.size} 个列表 · 保存在这台手机",
                style = XmlyType.Caption, color = XmlyColors.TextTertiary,
            )
        }
        SmallPill(if (creating) "取消" else "＋ 新建") {
            creating = !creating
            createError = null
        }
    }
    if (creating) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            NameInput(
                value = nameDraft,
                onValueChange = { nameDraft = it; createError = null },
                placeholder = "列表名字，如 睡前听",
                modifier = Modifier.weight(1f),
                onDone = { submitCreate() },
            )
            Spacer(Modifier.width(10.dp))
            SmallPill("创建", accent = true) { submitCreate() }
        }
        createError?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = XmlyType.Meta, color = XmlyColors.Accent, lineHeight = 19.sp)
        }
    }
    if (playlists.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        playlists.forEach { playlist ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(XmlyRadius.Row))
                    .background(XmlyColors.Card)
                    .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Row))
                    .pressClickable(scale = 0.985f) { onOpen(playlist) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverImage(
                    playlist.items.firstOrNull()?.track?.coverUrl,
                    Modifier.size(52.dp), corner = XmlyRadius.CoverSmall,
                )
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(playlist.name, style = XmlyType.BodyRegular,
                        fontWeight = FontWeight.Medium, color = XmlyColors.TextPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (playlist.items.isEmpty()) "还没有节目 · 在专辑页点 ＋ 加入"
                        else "${playlist.items.size} 集 · 共 ${formatDuration(playlist.totalDurationSec)}",
                        style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("›", style = XmlyType.Body, color = XmlyColors.TextTertiary)
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
fun PlaylistDetailScreen(
    playlist: Playlist,
    currentTrackId: Long?,
    isPlaying: Boolean = false,
    onBack: () -> Unit,
    onPlayAll: (shuffle: Boolean) -> Unit,
    onPlayItem: (Int) -> Unit,
    onRemoveItem: (Long) -> Unit,
    onMoveItem: (Long, Int) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    bottomInset: Dp = 190.dp,
) {
    var renaming by remember(playlist.id) { mutableStateOf(false) }
    var nameDraft by remember(playlist.id) { mutableStateOf(playlist.name) }
    var renameError by remember(playlist.id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(playlist.id) { mutableStateOf(false) }
    // 删除两段确认 4 秒不点自动取消，另有显式「取消」
    LaunchedEffect(confirmDelete) {
        if (confirmDelete) { delay(4_000); confirmDelete = false }
    }
    fun submitRename() {
        if (nameDraft.isBlank()) {
            // 空名不关编辑框，给提示，草稿保留
            renameError = "名字不能为空"
            return
        }
        onRename(nameDraft)
        renaming = false
        renameError = null
    }
    Column(
        modifier = Modifier.fillMaxSize()
            .padding(horizontal = XmlySpace.Page)
            .statusBarsPadding(),
    ) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassCircleButton(onClick = onBack) {
                Icon(
                    imageVector = MiuixIcons.Regular.Back,
                    contentDescription = "返回",
                    tint = XmlyColors.TextPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            SmallPill(if (renaming) "取消" else "重命名") {
                renaming = !renaming
                nameDraft = playlist.name
                renameError = null
            }
            Spacer(Modifier.width(8.dp))
            if (confirmDelete) {
                SmallPill("取消") { confirmDelete = false }
                Spacer(Modifier.width(8.dp))
            }
            SmallPill(if (confirmDelete) "确认删除" else "删除列表", accent = confirmDelete) {
                if (confirmDelete) {
                    confirmDelete = false
                    onDelete()
                } else confirmDelete = true
            }
        }
        Spacer(Modifier.height(18.dp))
        if (renaming) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NameInput(
                    value = nameDraft,
                    onValueChange = { nameDraft = it; renameError = null },
                    placeholder = "列表名字",
                    modifier = Modifier.weight(1f),
                    onDone = { submitRename() },
                )
                Spacer(Modifier.width(10.dp))
                SmallPill("保存", accent = true) { submitRename() }
            }
            renameError?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = XmlyType.Meta, color = XmlyColors.Accent)
            }
            Spacer(Modifier.height(14.dp))
        }
        Text(playlist.name, style = XmlyType.Title, color = XmlyColors.TextPrimary,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(5.dp))
        Text(
            if (playlist.items.isEmpty()) "还没有节目"
            else "${playlist.items.size} 集 · 共 ${formatDuration(playlist.totalDurationSec)} · 跨专辑连播",
            style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary,
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // 空列表播放全部/随机置灰且不可点（随机需至少 2 集）：
            // 不挂 pressClickable，点了连按压动画都没有
            val playAllEnabled = playlist.items.isNotEmpty()
            val shuffleEnabled = playlist.items.size > 1
            Row(
                modifier = Modifier
                    .graphicsLayer { alpha = if (playAllEnabled) 1f else 0.45f }
                    .shadow(if (playAllEnabled) 14.dp else 0.dp, CircleShape, clip = false,
                        ambientColor = XmlyColors.Accent.copy(alpha = 0.30f),
                        spotColor = XmlyColors.Accent.copy(alpha = 0.36f))
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(
                        listOf(Color(0xFFF97B4A), XmlyColors.AccentDeep)))
                    .then(
                        if (playAllEnabled) Modifier.pressClickable(scale = 0.95f) {
                            onPlayAll(false)
                        } else Modifier
                    )
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayPauseGlyph(playing = false, color = Color.White, size = 16.dp)
                Spacer(Modifier.width(8.dp))
                Text("播放全部", color = Color.White, style = XmlyType.BodyRegular,
                    fontWeight = FontWeight.SemiBold)
            }
            Box(
                Modifier.graphicsLayer { alpha = if (shuffleEnabled) 1f else 0.45f }
                    .clip(CircleShape).background(XmlyColors.ChipBg)
                    .then(
                        if (shuffleEnabled) Modifier.pressClickable(scale = 0.95f) {
                            onPlayAll(true)
                        } else Modifier
                    )
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Text("随机播放", style = XmlyType.BodyRegular,
                    fontWeight = FontWeight.SemiBold,
                    color = if (shuffleEnabled) XmlyColors.TextPrimary
                        else XmlyColors.TextTertiary)
            }
        }
        Spacer(Modifier.height(18.dp))
        if (playlist.items.isEmpty()) {
            Text(
                "在专辑页点每集右边的 ＋，或播放页点「加入列表」，就能把节目加进来。",
                style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary,
                lineHeight = 22.sp,
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize()
                    .shadow(6.dp, RoundedCornerShape(XmlyRadius.Card), clip = false,
                        ambientColor = XmlyColors.Shadow.copy(alpha = 0.05f),
                        spotColor = XmlyColors.Shadow.copy(alpha = 0.08f))
                    .clip(RoundedCornerShape(XmlyRadius.Card))
                    .background(XmlyColors.Card)
                    .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Card))
                    .padding(vertical = 6.dp),
            ) {
                itemsIndexed(playlist.items, key = { _, item -> item.track.id }) { index, item ->
                    val track = item.track
                    val active = track.id == currentTrackId
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .padding(horizontal = 8.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (active) XmlyColors.AccentSoft else Color.Transparent)
                                .pressClickable(scale = 0.99f) { onPlayItem(index) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CoverImage(track.coverUrl, Modifier.size(46.dp),
                                corner = XmlyRadius.CoverSmall)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(track.title, style = XmlyType.BodyRegular,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    color = if (active) XmlyColors.AccentDeep
                                        else XmlyColors.TextPrimary)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    listOfNotNull(
                                        track.albumTitle?.takeIf { it.isNotBlank() },
                                        formatDuration(track.durationSec),
                                        if (track.isPaid) "付费" else null,
                                    ).joinToString(" · "),
                                    style = XmlyType.Caption, color = XmlyColors.TextTertiary,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (active) {
                                Spacer(Modifier.width(6.dp))
                                EqualizerBars(XmlyColors.Accent, playing = isPlaying)
                            }
                            Spacer(Modifier.width(6.dp))
                            MiniAction("↑", enabled = index > 0) { onMoveItem(track.id, -1) }
                            MiniAction("↓", enabled = index < playlist.items.lastIndex) {
                                onMoveItem(track.id, 1)
                            }
                            MiniAction("✕", enabled = true) { onRemoveItem(track.id) }
                        }
                        if (index < playlist.items.lastIndex && !active) {
                            Box(
                                Modifier.fillMaxWidth()
                                    .padding(start = 70.dp, end = 20.dp)
                                    .height(0.5.dp)
                                    .background(XmlyColors.Divider),
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(bottomInset)) }
            }
        }
    }
}

/** 加入播放列表弹层：选已有列表或新建并加入，已在列表的标明不重复加。 */
@Composable
fun AddToPlaylistOverlay(
    trackTitle: String,
    playlists: List<Playlist>,
    containsIds: Set<Long>,
    message: String?,
    onPick: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var nameDraft by remember { mutableStateOf("") }
    Box(
        // imePadding：键盘弹起时弹层整体上移不被遮；卡片限高+可滚动，
        // 列表多/小屏/键盘占高时新建输入与关闭钮都能滚到
        Modifier.fillMaxSize().imePadding()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onDismiss() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 24.dp)
                .heightIn(max = 640.dp)
                .shadow(24.dp, RoundedCornerShape(XmlyRadius.Card), clip = false,
                    ambientColor = XmlyColors.Shadow.copy(alpha = 0.18f),
                    spotColor = XmlyColors.Shadow.copy(alpha = 0.24f))
                .clip(RoundedCornerShape(XmlyRadius.Card))
                .background(XmlyColors.Card)
                .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Card))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { }
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text("加入播放列表", style = XmlyType.Section, color = XmlyColors.TextPrimary)
            Spacer(Modifier.height(5.dp))
            Text(trackTitle, style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(16.dp))
            if (playlists.isEmpty()) {
                Text("还没有播放列表，先新建一个。",
                    style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary)
                Spacer(Modifier.height(14.dp))
            } else {
                // 滚动交给外层卡片，内层不再套同向滚动（嵌套手势打架）
                Column {
                    playlists.forEach { playlist ->
                        val contained = playlist.id in containsIds
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (contained) XmlyColors.AccentSoft
                                    else XmlyColors.ChipBg)
                                .pressClickable(scale = 0.985f) {
                                    if (!contained) onPick(playlist)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(playlist.name, style = XmlyType.BodyRegular,
                                    fontWeight = FontWeight.Medium,
                                    color = XmlyColors.TextPrimary,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${playlist.items.size} 集",
                                    style = XmlyType.Caption, color = XmlyColors.TextTertiary)
                            }
                            Text(
                                if (contained) "已在列表" else "加入",
                                style = XmlyType.Caption, fontWeight = FontWeight.SemiBold,
                                color = if (contained) XmlyColors.AccentDeep
                                    else XmlyColors.TextSecondary,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                NameInput(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    placeholder = "新建列表名字",
                    modifier = Modifier.weight(1f),
                    // 不主动清草稿：创建成功弹层被关、草稿随组合销毁；
                    // 创建失败（如达 50 上限）弹层留着，草稿原样保留重试
                    onDone = { onCreate(nameDraft) },
                )
                Spacer(Modifier.width(10.dp))
                SmallPill("新建并加入", accent = true) { onCreate(nameDraft) }
            }
            message?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, style = XmlyType.Meta, color = XmlyColors.Accent, lineHeight = 19.sp)
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                SmallPill("关闭") { onDismiss() }
            }
        }
    }
}

@Composable
private fun NameInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onDone: () -> Unit,
) {
    Box(
        modifier.height(44.dp)
            .clip(RoundedCornerShape(XmlyRadius.NestedInput)).background(XmlyColors.Bg)
            .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.NestedInput))
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, style = XmlyType.BodyRegular, color = XmlyColors.TextTertiary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = value,
            onValueChange = { onValueChange(it.take(30)) },
            textStyle = TextStyle(fontSize = 15.sp, color = XmlyColors.TextPrimary),
            cursorBrush = SolidColor(XmlyColors.Accent),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SmallPill(text: String, accent: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.clip(CircleShape)
            .background(if (accent) XmlyColors.AccentSoft else XmlyColors.ChipBg)
            .pressClickable(scale = 0.94f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(text, style = XmlyType.Caption, fontWeight = FontWeight.SemiBold,
            color = if (accent) XmlyColors.AccentDeep else XmlyColors.TextSecondary)
    }
}

@Composable
private fun MiniAction(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(32.dp).clip(CircleShape)
            .background(XmlyColors.ChipBg.copy(alpha = if (enabled) 1f else 0.45f))
            .pressClickable(scale = 0.90f) { if (enabled) onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = XmlyType.BodyRegular, fontWeight = FontWeight.SemiBold,
            color = if (enabled) XmlyColors.TextSecondary else XmlyColors.TextTertiary)
    }
}

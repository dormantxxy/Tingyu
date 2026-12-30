package com.lin.xmly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lin.xmly.api.Track
import top.yukonga.miuix.kmp.basic.Text

internal enum class EpisodeMode { Jump, Download }

@Composable
internal fun EpisodePicker(
    mode: EpisodeMode,
    tracks: List<Track>,
    reversed: Boolean,
    currentId: Long?,
    cached: Set<Long>,
    pending: Set<Long>,
    loading: Boolean,
    loadMore: (() -> Unit)?,
    onJump: (Int) -> Unit,
    onDownload: ((Set<Long>) -> Unit)?,
    onDismiss: () -> Unit,
) {
    val batch = mode == EpisodeMode.Download
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    val titles = remember(tracks) { tracks.map { it.title } }
    val matches = remember(titles, query, reversed) { matchingEpisodes(titles, query, reversed) }
    val eligible = remember(tracks, cached, pending) {
        tracks.mapTo(mutableSetOf()) { it.id } - cached - pending
    }
    val visible = remember(matches, eligible, tracks) { matches.mapTo(mutableSetOf()) { tracks[it].id }.intersect(eligible) }
    val chosen = selected.intersect(eligible)
    val list = rememberLazyListState()
    LaunchedEffect(query) { list.scrollToItem(0) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val focus = LocalFocusManager.current
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().fillMaxHeight(0.84f)
            .padding(horizontal = 16.dp).clip(RoundedCornerShape(XmlyRadius.Card))
            .background(XmlyColors.Card).padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (batch) "批量缓存" else "选集", Modifier.weight(1f), style = XmlyType.Title,
                    color = XmlyColors.TextPrimary)
                TextAction("取消", action = onDismiss)
            }
            BasicTextField(query, { query = it }, singleLine = true,
                textStyle = XmlyType.BodyRegular.copy(color = XmlyColors.TextPrimary),
                cursorBrush = SolidColor(XmlyColors.Accent),
                modifier = Modifier.fillMaxWidth().clip(CircleShape).background(XmlyColors.ChipBg)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                decorationBox = { field ->
                    Box {
                        if (query.isEmpty()) Text("输入序号或节目名称", style = XmlyType.BodyRegular,
                            color = XmlyColors.TextSecondary)
                        field()
                    }
                })
            Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("已加载 ${tracks.size} 集", Modifier.weight(1f), style = XmlyType.Meta, color = XmlyColors.TextSecondary)
                if (batch) {
                    TextAction(if (visible.isNotEmpty() && chosen.containsAll(visible)) "取消全选"
                        else if (query.isBlank()) "全选" else "全选匹配项", visible.isNotEmpty(), true) {
                        selected = toggleVisibleSelection(chosen, visible)
                        focus.clearFocus()
                    }
                }
                if (loadMore != null) TextAction(if (loading) "加载中" else "加载更多", !loading, action = loadMore)
            }
            LazyColumn(Modifier.weight(1f), state = list) {
                if (matches.isEmpty()) item {
                    Text("已加载的节目中没有匹配项", Modifier.padding(vertical = 16.dp),
                        style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary)
                }
                items(matches, key = { tracks[it].id }) { index ->
                    val track = tracks[index]
                    val id = track.id
                    val checked = id in chosen
                    val enabled = id in eligible
                    val action = if (!batch) Modifier.pressClickable { onJump(index) }
                        else Modifier.toggleable(checked, enabled = enabled, role = Role.Checkbox) {
                            selected = if (it) chosen + id else chosen - id
                        }
                    Row(Modifier.fillMaxWidth().then(action).heightIn(min = 52.dp).padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1}", Modifier.widthIn(min = 34.dp).padding(end = 6.dp),
                            style = XmlyType.Meta, color = XmlyColors.TextSecondary)
                        Text(track.title, Modifier.weight(1f), style = XmlyType.BodyRegular,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = if (id == currentId || checked) XmlyColors.AccentDeep else XmlyColors.TextPrimary)
                        if (batch) {
                            Spacer(Modifier.width(8.dp))
                            if (!enabled) Text(if (id in cached) "已缓存" else "缓存中",
                                style = XmlyType.Meta, color = XmlyColors.TextSecondary)
                            else Box(Modifier.size(21.dp).border(if (checked) 7.dp else 1.5.dp,
                                if (checked) XmlyColors.Accent else XmlyColors.TextTertiary, CircleShape))
                        }
                    }
                }
            }
            if (batch && onDownload != null) {
                Text("无收听权限的节目会自动跳过", Modifier.padding(vertical = 6.dp),
                    style = XmlyType.Caption, color = XmlyColors.TextSecondary)
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CircleShape)
                    .background(if (chosen.isEmpty()) XmlyColors.ChipBg else XmlyColors.AccentSoft)
                    .then(if (chosen.isEmpty()) Modifier else Modifier.pressClickable { onDownload(chosen) }),
                    contentAlignment = Alignment.Center) {
                    Text(if (chosen.isEmpty()) "请选择节目" else "缓存已选的 ${chosen.size} 集",
                        style = XmlyType.Body, color = if (chosen.isEmpty()) XmlyColors.TextSecondary else XmlyColors.AccentDeep)
                }
            }
        }
    }
}

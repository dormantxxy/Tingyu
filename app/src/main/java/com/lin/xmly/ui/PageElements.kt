package com.lin.xmly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back

@Composable
internal fun PageHeader(
    title: String,
    back: (() -> Unit)? = null,
    topSafe: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(Modifier.fillMaxWidth()
        .then(if (topSafe) Modifier.statusBarsPadding() else Modifier)
        .padding(top = 10.dp, bottom = 6.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (back != null) {
            Box(Modifier.size(48.dp).clip(CircleShape).pressClickable(0.92f, back),
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(XmlyColors.Card)
                    .border(0.5.dp, XmlyColors.CardBorder, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(MiuixIcons.Regular.Back, "返回", Modifier.size(20.dp), tint = XmlyColors.TextPrimary)
                }
            }
            Spacer(Modifier.width(XmlySpace.Gap))
        }
        Text(title, Modifier.weight(1f).semantics { heading() }, style = XmlyType.Display,
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = XmlyColors.TextPrimary)
        trailing()
    }
}

@Composable
internal fun FeedHeading(title: String, note: String = "") {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = XmlyType.Section,
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = XmlyColors.TextPrimary)
        if (note.isNotEmpty()) Text(note, style = XmlyType.Meta, color = XmlyColors.TextSecondary)
    }
}

@Composable
internal fun TextAction(label: String, enabled: Boolean = true, accent: Boolean = false, action: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clip(CircleShape)
        .then(if (enabled) Modifier.pressClickable(0.95f, action) else Modifier)
        .padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Text(label, style = XmlyType.BodyRegular, fontWeight = FontWeight.Medium,
            color = when {
                !enabled -> XmlyColors.TextTertiary
                accent -> XmlyColors.AccentDeep
                else -> XmlyColors.TextPrimary
            })
    }
}

internal enum class LibraryTab(val label: String) {
    History("历史"), Favorites("收藏"), Downloads("下载"), Playlists("播放列表"),
}

@Composable
internal fun LibraryTabs(selected: LibraryTab, showPlaylists: Boolean, onSelect: (LibraryTab) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(XmlyColors.ChipBg)
        .padding(4.dp).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        LibraryTab.entries.forEach { tab ->
            if (showPlaylists || tab != LibraryTab.Playlists) {
                val active = selected == tab
                Column(Modifier.weight(if (tab == LibraryTab.Playlists) 1.35f else 1f)
                    .clip(CircleShape)
                    .then(if (active) Modifier.background(XmlyColors.Card) else Modifier)
                    .selectable(active, role = Role.Tab) { onSelect(tab) }
                    .heightIn(min = 44.dp).padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tab.label, style = XmlyType.BodyRegular, textAlign = TextAlign.Center,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) XmlyColors.AccentDeep else XmlyColors.TextSecondary)
                }
            }
        }
    }
}

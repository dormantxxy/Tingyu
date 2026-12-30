package com.lin.xmly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lin.xmly.data.DownloadStore
import com.lin.xmly.data.MIB
import com.lin.xmly.data.StorageUsage
import com.lin.xmly.data.audioLimitsMb
import com.lin.xmly.data.formatBytes
import top.yukonga.miuix.kmp.basic.Text

private val cacheLimits = audioLimitsMb.map { mb ->
    SettingOption(mb, when {
        mb == 0 -> "不限"
        mb < 1024 -> "$mb MB"
        else -> "${mb / 1024} GB"
    })
}

@Composable
internal fun StorageSettings(store: DownloadStore, inset: Dp, back: () -> Unit) {
    BackHandler(onBack = back)
    val transcripts = store.transcripts
    val downloading = store.progress.size
    var confirm by remember { mutableStateOf(false) }
    var usage by remember { mutableStateOf<StorageUsage?>(null) }
    // Rescan only on entry and meaningful changes. File sizes include unfinished transfers.
    LaunchedEffect(store, store.items, downloading, transcripts.library, transcripts.running,
        transcripts.modelBusy, transcripts.modelSize) {
        usage = store.storageUsage()
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = XmlySpace.Page)) {
        PageHeader("缓存与存储", back)
        Column(Modifier.weight(1f).padding(bottom = inset).verticalScroll(rememberScrollState())) {
            SettingsGroup("本机占用") {
                val data = usage
                if (data == null) {
                    Text("正在统计…", Modifier.padding(16.dp), style = XmlyType.BodyRegular,
                        color = XmlyColors.TextSecondary)
                } else {
                    val parts = listOf(
                        Triple("离线音频", data.audio, XmlyColors.Accent),
                        Triple("识别模型", data.model, Color(0xFF568CE2)),
                        Triple("文稿与草稿", data.documents, Color(0xFF36AD94)),
                    )
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                        Text(formatBytes(data.total), style = XmlyType.Display, color = XmlyColors.TextPrimary)
                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth().height(9.dp).clip(CircleShape).background(XmlyColors.ChipBg)) {
                            for ((_, bytes, color) in parts) if (bytes > 0) {
                                Box(Modifier.fillMaxHeight().weight(bytes.toFloat() / data.total).background(color))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        for ((label, bytes, color) in parts) {
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(9.dp).background(color, CircleShape))
                                Spacer(Modifier.width(10.dp))
                                Text(label, Modifier.weight(1f), style = XmlyType.BodyRegular, color = XmlyColors.TextPrimary)
                                Text(formatBytes(bytes), style = XmlyType.Body, color = XmlyColors.TextPrimary)
                            }
                        }
                        if (downloading > 0 || transcripts.running || transcripts.modelBusy) {
                            Text("任务完成后自动更新占用", style = XmlyType.Meta, color = XmlyColors.TextSecondary)
                        }
                    }
                }
            }
            SettingsGroup("音频缓存") {
                ChoiceSetting("缓存空间上限", store.limitMb, cacheLimits, store::changeLimit,
                    "只限制离线音频。空间不足时停止新增缓存，已有节目会保留。")
                if (store.limitMb > 0) {
                    val remaining = (store.limitMb * MIB - (usage?.audio ?: store.totalBytes())).coerceAtLeast(0L)
                    Text(if (remaining == 0L) "已达上限，清理音频或提高上限后可继续缓存"
                        else "还可缓存 ${formatBytes(remaining)}，不含模型和文稿",
                        Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp),
                        style = XmlyType.Meta, color = XmlyColors.TextSecondary)
                }
                SettingsDivider()
                SwitchSetting("听完自动清理", "播放结束或自动跳过片尾后删除本集音频，保留文稿。手动切集不清理。",
                    store.cleanFinished, store::changeCleanFinished)
                SettingsDivider()
                PreferenceRow("清空离线缓存", if (store.activeCount() > 0) "${store.activeCount()} 集" else "暂无缓存",
                    if (store.activeCount() > 0) ({ confirm = true }) else null)
            }
            Text(if (store.retryAttempts.isNotEmpty()) "正在重试 ${store.retryAttempts.size} 个下载任务"
                else "网络中断时，每集最多自动重试 2 次。",
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                style = XmlyType.Meta, color = XmlyColors.TextSecondary)
        }
    }
    if (confirm) PreferenceDialog("清空离线缓存？", { confirm = false }, onConfirm = {
        confirm = false
        store.clearAll()
    }) {
        Text(clearCacheMessage(transcripts.options.keepText), Modifier.padding(20.dp),
            style = XmlyType.BodyRegular, color = XmlyColors.TextPrimary)
    }
}

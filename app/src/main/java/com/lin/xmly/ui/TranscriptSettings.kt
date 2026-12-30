package com.lin.xmly.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.lin.xmly.transcript.SavedTranscript
import com.lin.xmly.transcript.Paragraph
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lin.xmly.data.formatBytes
import com.lin.xmly.transcript.ReadingOptions
import com.lin.xmly.transcript.TranscriptStore
import top.yukonga.miuix.kmp.basic.Text

private val fonts = listOf(SettingOption(0, "系统默认"), SettingOption(1, "衬线体"), SettingOption(2, "无衬线体"))

internal fun readingFont(index: Int) = when (index) {
    1 -> FontFamily.Serif
    2 -> FontFamily.SansSerif
    else -> FontFamily.Default
}

@Composable
internal fun ReadingStyle(options: ReadingOptions) {
    ChoiceSetting("字体", options.font, fonts, { options.font = it }, "中文字体取决于系统支持")
    StepRow("行距", "${options.spacing / 10}.${options.spacing % 10} 倍", options.spacing, 13..25) {
        options.spacing = it
    }
    StepRow("字距", "${options.tracking} sp", options.tracking, 0..4) { options.tracking = it }
    StepRow("文稿时间", when {
        options.offsetMs == 0 -> "同步"
        options.offsetMs > 0 -> "延后 ${options.offsetMs} ms"
        else -> "提前 ${-options.offsetMs} ms"
    }, options.offsetMs / 100, -50..50) { options.offsetMs = it * 100 }
    if (options.offsetMs != 0) TextAction("恢复同步", accent = true) { options.offsetMs = 0 }
}

@Composable
private fun StepRow(label: String, value: String, number: Int, range: IntRange, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = XmlyType.BodyRegular, color = XmlyColors.TextPrimary)
        TextAction("−", number > range.first) { change(number - 1) }
        Text(value, style = XmlyType.Meta, color = XmlyColors.TextPrimary)
        TextAction("+", number < range.last) { change(number + 1) }
    }
}

@Composable
internal fun TranscriptSettings(store: TranscriptStore, sizes: TranscriptSizes, inset: Dp, back: () -> Unit) {
    val options = store.options
    var removeModel by remember { mutableStateOf(false) }
    var removeAll by remember { mutableStateOf(false) }
    var removeEntry by remember { mutableStateOf<SavedTranscript?>(null) }
    var reading by remember { mutableStateOf<SavedTranscript?>(null) }
    var limit by remember { mutableIntStateOf(15) }
    BackHandler(onBack = back)
    LaunchedEffect(store) { store.refresh() }
    val entry = reading
    if (entry != null) {
        BackHandler { reading = null }
        val rows by produceState<List<Paragraph>?>(null, entry.id) {
            value = try { store.readSaved(entry.id) } catch (_: java.io.IOException) { emptyList() }
        }
        val paragraphs = remember(rows) { readingParagraphs(rows.orEmpty()) }
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = XmlySpace.Page)) {
            PageHeader(if (entry.complete) "本机文稿" else "分段草稿", back = { reading = null }) {
                TextAction("删除") { removeEntry = entry }
            }
            // Keep the entire viewport above the measured floating controls, including while scrolling.
            LazyColumn(Modifier.weight(1f).padding(bottom = inset), contentPadding = PaddingValues(bottom = 12.dp)) {
                item { Text(entry.title, Modifier.padding(vertical = 12.dp), style = XmlyType.Section,
                    color = XmlyColors.TextPrimary) }
                if (rows.isNullOrEmpty()) item {
                    Text(if (rows == null) "正在读取…" else "暂无可阅读的文字", style = XmlyType.BodyRegular,
                        color = XmlyColors.TextSecondary)
                }
                items(paragraphs) { paragraph ->
                    Text(paragraph, Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        style = XmlyType.BodyRegular.copy(fontFamily = readingFont(options.font),
                            fontSize = sizes.book.sp, lineHeight = (sizes.book * options.spacing / 10f).sp,
                            letterSpacing = options.tracking.sp), color = XmlyColors.TextPrimary)
                }
            }
        }
    } else Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = XmlySpace.Page)) {
        PageHeader("AI 文稿", back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SettingsGroup("本机识别") {
                SwitchSetting("自动识别", "模型就绪后，进入文稿页自动识别本集", options.automatic) {
                    options.automatic = it
                }
                SettingsDivider()
                SwitchSetting("省电识别", "离开文稿页或熄屏 2 秒后暂停，返回继续。开启期间不预识别下一集", options.savePower) {
                    store.setSavePower(it)
                }
                SettingsDivider()
                if (!options.savePower) {
                    SwitchSetting("预识别下一集", "本集完成后处理队列中的下一集，可能额外耗电和使用流量", options.prepareNext) {
                        options.prepareNext = it
                        if (!it && store.preparingId != null) store.cancel()
                    }
                    SettingsDivider()
                }
                SwitchSetting("仅使用 Wi-Fi", "适用于下载模型和在线识别，不限制本地音频识别", options.wifiOnly) {
                    options.wifiOnly = it
                }
                SettingsDivider()
                SwitchSetting("删除音频时保留文稿", "关闭后清空音频缓存也会删除全部本机文稿", options.keepText) {
                    options.keepText = it
                }
            }
            SettingsGroup("中文识别模型") {
                val state = when {
                    store.installed -> "已安装"
                    store.modelSize > 0 -> "未完成"
                    else -> "未安装"
                }
                PreferenceRow(state, if (store.modelSize > 0) formatBytes(store.modelSize) else "下载约 42 MB", null)
                val message = if (store.running) store.status else store.modelStatus
                if (message.isNotBlank()) Text(message, Modifier.padding(horizontal = 16.dp),
                    style = XmlyType.Meta, color = XmlyColors.TextSecondary)
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    when {
                        store.running -> TextAction("暂停识别") { store.cancel() }
                        store.modelBusy -> TextAction("停止下载", !store.installed) { store.stopModelDownload() }
                        else -> {
                            if (!store.installed) TextAction(if (store.modelSize == 0L) "下载模型" else "继续下载",
                                accent = true) { store.changeModel(false) }
                            if (store.installed || store.modelSize > 0) TextAction("删除模型") { removeModel = true }
                        }
                    }
                }
            }
            SettingsGroup("阅读样式") {
                TranscriptSizeRows(sizes)
                SettingsDivider()
                ReadingStyle(options)
            }
            val entries = store.library
            SettingsGroup("本机文稿 · ${entries.size} 份 · ${formatBytes(entries.sumOf { it.bytes })}") {
                if (entries.isEmpty()) {
                    Text("识别完成的文稿和分段草稿会显示在这里", Modifier.padding(16.dp),
                        style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary)
                } else {
                    entries.take(limit).forEach { item ->
                        PreferenceRow(item.title, (if (item.complete) "已完成" else "草稿") + " · " + formatBytes(item.bytes)) {
                            reading = item
                        }
                        SettingsDivider()
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                        if (entries.size > limit) TextAction("显示更多", accent = true) { limit += 15 }
                        Spacer(Modifier.weight(1f))
                        TextAction("清空文稿") { removeAll = true }
                    }
                }
            }
            Spacer(Modifier.height(inset))
        }
    }
    if (removeAll || removeModel || removeEntry != null) {
        fun dismiss() { removeAll = false; removeModel = false; removeEntry = null }
        val title = when {
            removeModel -> "删除中文模型？"
            removeAll -> "清空所有文稿？"
            else -> "删除这份文稿？"
        }
        PreferenceDialog(title, ::dismiss, confirmLabel = "删除", onConfirm = {
            when {
                removeModel -> store.changeModel(true)
                removeAll -> store.clear()
                else -> removeEntry?.let { store.delete(it.id); reading = null }
            }
            dismiss()
        }) {
            Text(when {
                removeModel -> "已有文稿仍可阅读。再次识别时需重新下载模型。"
                removeAll -> "将停止识别，删除本机全部文稿和草稿。音频缓存及识别模型会保留。"
                else -> "将删除《${removeEntry?.title}》的本机文稿和草稿，保留音频缓存。"
            }, Modifier.padding(20.dp), style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary)
        }
    }
}

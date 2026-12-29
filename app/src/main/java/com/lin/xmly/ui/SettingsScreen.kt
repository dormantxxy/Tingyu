package com.lin.xmly.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin.xmly.data.AudioEffectPreset
import com.lin.xmly.data.AudioQuality
import com.lin.xmly.data.ThemeMode
import com.lin.xmly.data.MAX_SKIP_SEC
import com.lin.xmly.data.formatBytes
import com.lin.xmly.player.parseSkipSeconds
import com.lin.xmly.feedback.FeedbackClient
import com.lin.xmly.feedback.FeedbackInput
import com.lin.xmly.feedback.MyFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back

/**
 * 设置页（2026-12-26 lin 要求先加、内容后期完善）：
 * 基础设置（外观深色 / 播放音质 / 缓存管理）+ 关于/赞赏/反馈入口。
 * 音质真生效（XimalayaApi 按偏好挑 playUrlList）。
 * Bug 反馈与「我的反馈」合并在独立反馈页（FeedbackScreen），
 * 设置页只留一个入口、不直接展开表单和列表（2026-12-26 lin 要求）。
 */
@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    onThemeMode: ((ThemeMode) -> Unit)?,
    quality: AudioQuality,
    onQuality: (AudioQuality) -> Unit,
    audioEffect: AudioEffectPreset = AudioEffectPreset.OFF,
    onAudioEffect: ((AudioEffectPreset) -> Unit)? = null,
    skipIntroSec: Int = 0,
    onSkipIntroSec: ((Int) -> Unit)? = null,
    skipOutroSec: Int = 0,
    onSkipOutroSec: ((Int) -> Unit)? = null,
    downloadsCount: Int,
    downloadsTotalBytes: Long,
    onClearDownloads: (() -> Unit)?,
    historyCount: Int,
    onClearHistory: (() -> Unit)?,
    versionName: String,
    onCheckUpdate: (() -> Unit)? = null,
    onOpenAbout: (() -> Unit)? = null,
    onOpenDonate: (() -> Unit)? = null,
    onOpenFeedback: (() -> Unit)? = null,
    diagnosticsLogEnabled: Boolean = false,
    onDiagnosticsLogEnabled: ((Boolean) -> Unit)? = null,
    cloudWritebackEnabled: Boolean = true,
    onCloudWritebackEnabled: ((Boolean) -> Unit)? = null,
    cloudWritebackStatus: String = "已打开：播放进度会同步回官方云端历史",
    onOpenRewardDuration: (() -> Unit)? = null,
    bottomInset: androidx.compose.ui.unit.Dp = 190.dp,
    onBack: () -> Unit,
) {
    var editingSkip by remember { mutableStateOf<String?>(null) }
    // 音效与跳过分开折叠（2026-12-29 lin 要求整理）：音效默认展开、跳过默认收起
    var audioExpanded by remember { mutableStateOf(true) }
    var skipExpanded by remember { mutableStateOf(false) }
    var confirmClearCache by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    // 两段确认 4 秒不点自动取消；条数清零后确认态一并复位，
    // 不残留「确认清空」等下次有数据时一点就清
    LaunchedEffect(confirmClearCache) {
        if (confirmClearCache) { delay(4_000); confirmClearCache = false }
    }
    LaunchedEffect(confirmClearHistory) {
        if (confirmClearHistory) { delay(4_000); confirmClearHistory = false }
    }
    LaunchedEffect(downloadsCount) { if (downloadsCount == 0) confirmClearCache = false }
    LaunchedEffect(historyCount) { if (historyCount == 0) confirmClearHistory = false }
    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding()
            .padding(horizontal = XmlySpace.Page).imePadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(XmlyColors.Card)
                    .border(0.5.dp, XmlyColors.CardBorder, CircleShape)
                    .pressClickable(scale = 0.92f, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MiuixIcons.Regular.Back, "返回", tint = XmlyColors.TextPrimary,
                    modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
            Text("设置", style = XmlyType.Display, color = XmlyColors.TextPrimary)
        }
        Spacer(Modifier.height(24.dp))

        // 外观
        SettingsSection("外观", if (XmlyColors.dark) "当前深色" else "当前浅色")
        Spacer(Modifier.height(12.dp))
        if (onThemeMode != null) {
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
        Spacer(Modifier.height(28.dp))

        // 播放音质
        SettingsSection("播放音质", "下次播放与缓存生效")
        Spacer(Modifier.height(12.dp))
        SettingsCard {
            listOf(
                AudioQuality.HIGH to ("高音质" to "优先 128k（无则 64k），听感最好"),
                AudioQuality.STANDARD to ("标准" to "优先 64k，均衡省流量"),
                AudioQuality.DATA_SAVER to ("省流量" to "优先最低码率，弱网更稳"),
            ).forEachIndexed { index, (value, texts) ->
                if (index > 0) SettingsDivider()
                val selected = quality == value
                Row(
                    Modifier.fillMaxWidth()
                        .pressClickable(scale = 0.99f) { onQuality(value) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(texts.first, style = XmlyType.BodyRegular,
                            fontWeight = FontWeight.Medium, color = XmlyColors.TextPrimary)
                        Spacer(Modifier.height(2.dp))
                        Text(texts.second, style = XmlyType.Meta, color = XmlyColors.TextSecondary)
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(
                        Modifier.size(22.dp).clip(CircleShape)
                            .background(if (selected) XmlyColors.Accent else XmlyColors.ChipBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(28.dp))

        // 音效（独立折叠）：预设即时生效
        CollapsibleSettingsSection(
            title = "音效",
            summary = when (audioEffect) {
                AudioEffectPreset.OFF -> "原声"
                AudioEffectPreset.SLEEP -> "助眠"
                AudioEffectPreset.VOCAL -> "清澈人声"
                AudioEffectPreset.SURROUND -> "环绕"
            },
            expanded = audioExpanded,
            onToggle = { audioExpanded = !audioExpanded },
        )
        if (audioExpanded) {
        Spacer(Modifier.height(12.dp))
        SettingsCard {
            listOf(
                AudioEffectPreset.OFF to ("原声" to "不加任何音效"),
                AudioEffectPreset.SLEEP to ("助眠" to "大幅压低高频，声音明显变闷变柔"),
                AudioEffectPreset.VOCAL to ("清澈人声" to "大幅提人声清晰度并提响度"),
                AudioEffectPreset.SURROUND to ("环绕" to "虚拟环绕加低音增强，耳机更明显"),
            ).forEachIndexed { index, (value, texts) ->
                if (index > 0) SettingsDivider()
                val selected = audioEffect == value
                Row(
                    Modifier.fillMaxWidth()
                        .pressClickable(scale = 0.99f) { onAudioEffect?.invoke(value) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(texts.first, style = XmlyType.BodyRegular,
                            fontWeight = FontWeight.Medium, color = XmlyColors.TextPrimary)
                        Spacer(Modifier.height(2.dp))
                        Text(texts.second, style = XmlyType.Meta, color = XmlyColors.TextSecondary)
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(
                        Modifier.size(22.dp).clip(CircleShape)
                            .background(if (selected) XmlyColors.Accent else XmlyColors.ChipBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White))
                        }
                    }
                }
            }
        }
        }
        Spacer(Modifier.height(28.dp))

        // 跳过片头片尾（独立折叠）：秒数用户自定义输入，不要预设档位
        CollapsibleSettingsSection(
            title = "跳过片头片尾",
            summary = "片头 ${if (skipIntroSec > 0) "$skipIntroSec 秒" else "关"} · " +
                "片尾 ${if (skipOutroSec > 0) "$skipOutroSec 秒" else "关"}",
            expanded = skipExpanded,
            onToggle = { skipExpanded = !skipExpanded },
        )
        if (skipExpanded) {
        Spacer(Modifier.height(12.dp))
        SettingsCard {
            SkipSecondsRow(
                title = "跳过片头",
                subtitle = "新集起播自动跳过开头，秒数自己填",
                seconds = skipIntroSec,
                editing = editingSkip == "intro",
                onToggleEdit = { editingSkip = if (editingSkip == "intro") null else "intro" },
                onSave = { onSkipIntroSec?.invoke(it); editingSkip = null },
            )
            SettingsDivider()
            SkipSecondsRow(
                title = "跳过片尾",
                subtitle = "剩余进入片尾自动下一集，秒数自己填",
                seconds = skipOutroSec,
                editing = editingSkip == "outro",
                onToggleEdit = { editingSkip = if (editingSkip == "outro") null else "outro" },
                onSave = { onSkipOutroSec?.invoke(it); editingSkip = null },
            )
        }
        }
        Spacer(Modifier.height(28.dp))

        // 账号同步与权益：进度回写默认开（非官方上报路径，有风控风险，
        // 用户可在设置里关闭）；看视频领时长去官方 App 真看真领，
        // 本 App 不代领、不伪造广告完成。
        SettingsSection("账号同步与权益", "进度同步 · 领时长")
        Spacer(Modifier.height(12.dp))
        SettingsCard {
            CloudWritebackRow(
                enabled = cloudWritebackEnabled,
                status = cloudWritebackStatus,
                onEnabledChange = onCloudWritebackEnabled,
            )
            SettingsDivider()
            SettingsRow(
                title = "看视频领时长",
                subtitle = "打开官方喜马拉雅完成广告任务，时长到账后回听屿刷新账号",
                action = if (onOpenRewardDuration != null) "打开" else null,
            ) { onOpenRewardDuration?.invoke() }
        }
        Spacer(Modifier.height(28.dp))

        // 缓存管理
        SettingsSection("缓存管理", "只清本机，不动账号数据")
        Spacer(Modifier.height(12.dp))
        SettingsCard {
            SettingsRow(
                title = "离线缓存",
                subtitle = if (downloadsCount == 0) "还没有缓存的节目"
                    else "$downloadsCount 集 · 共 ${formatBytes(downloadsTotalBytes)}",
                action = when {
                    downloadsCount == 0 || onClearDownloads == null -> null
                    confirmClearCache -> "确认清空"
                    else -> "清空"
                },
                danger = confirmClearCache,
            ) {
                if (confirmClearCache) {
                    onClearDownloads?.invoke()
                    confirmClearCache = false
                } else confirmClearCache = true
            }
            SettingsDivider()
            SettingsRow(
                title = "本机收听历史",
                subtitle = if (historyCount == 0) "本机暂无记录"
                    else "$historyCount 条 · 云端历史不受影响",
                action = when {
                    historyCount == 0 || onClearHistory == null -> null
                    confirmClearHistory -> "确认清空"
                    else -> "清空"
                },
                danger = confirmClearHistory,
            ) {
                if (confirmClearHistory) {
                    onClearHistory?.invoke()
                    confirmClearHistory = false
                } else confirmClearHistory = true
            }
        }
        Spacer(Modifier.height(28.dp))

        // 关于听屿：独立关于页（仿 bdFun 大图标版式），设置页只留入口
        SettingsSection("关于听屿", "版本 $versionName")
        Spacer(Modifier.height(12.dp))
        SettingsCard {
            SettingsRow(
                title = "关于听屿",
                subtitle = "开发者、版本信息与项目说明",
                action = if (onOpenAbout != null) "打开" else null,
            ) { onOpenAbout?.invoke() }
            SettingsDivider()
            SettingsRow(
                title = "赞赏支持",
                subtitle = "觉得好用，请开发者喝杯奶茶（自愿）",
                action = if (onOpenDonate != null) "打开" else null,
            ) { onOpenDonate?.invoke() }
        }
        Spacer(Modifier.height(28.dp))

        if (onCheckUpdate != null) {
            Spacer(Modifier.height(12.dp))
            SettingsCard {
                SettingsRow(
                    title = "检查更新",
                    subtitle = "当前版本 $versionName，手动检查服务器新版",
                    action = "检查",
                ) { onCheckUpdate() }
            }
        }
        Spacer(Modifier.height(28.dp))

        // 帮助与反馈：提交表单 + 我的反馈进度合并在独立反馈页，设置页只留入口；
        // 诊断日志开关同卡：默认关不记录，遇 Bug 打开复现、反馈自动附带。
        SettingsSection("帮助与反馈", "提交问题 · 看处理进度")
        Spacer(Modifier.height(12.dp))
        SettingsCard {
            SettingsRow(
                title = "Bug 反馈",
                subtitle = "提交问题、附截图，查看我的反馈处理进度",
                action = if (onOpenFeedback != null) "打开" else null,
            ) { onOpenFeedback?.invoke() }
            SettingsDivider()
            DiagnosticsLogRow(
                enabled = diagnosticsLogEnabled,
                onEnabledChange = onDiagnosticsLogEnabled,
            )
        }
        // 给浮动迷你播放器 + 底栏留白，避免最后一张卡被盖住
        Spacer(Modifier.height(bottomInset))
    }
}

/**
 * 反馈页：Bug 反馈表单 + 我的反馈处理进度合并一页（2026-12-26 lin 要求），
 * 设置页只留入口。反馈真提交到服务器（FeedbackClient），成功清草稿并
 * 自动刷新下方「我的反馈」，失败保留草稿重试，不假装已发送。
 */
@Composable
fun FeedbackScreen(
    feedbackDraft: String,
    onSaveFeedback: (String) -> Unit,
    onSubmitFeedback: (suspend (FeedbackInput) -> Long)? = null,
    onLoadMyFeedback: (suspend () -> List<MyFeedback>)? = null,
    initialMyFeedback: List<MyFeedback>? = null,
    diagnosticsLogEnabled: Boolean = false,
    onDiagnosticsLogEnabled: ((Boolean) -> Unit)? = null,
    diagnosticsLogLines: Int = 0,
    bottomInset: androidx.compose.ui.unit.Dp = 190.dp,
    onBack: () -> Unit,
) {
    // 只取初始草稿：输入即自动保存，remember(feedbackDraft) 会在保存后
    // 因草稿变化重置输入框、光标跳走。
    var feedback by remember { mutableStateOf(feedbackDraft) }
    var feedbackNote by remember { mutableStateOf<String?>(null) }
    var feedbackSending by remember { mutableStateOf(false) }
    var feedbackSteps by remember { mutableStateOf("") }
    var screenshotBase64 by remember { mutableStateOf<String?>(null) }
    var screenshotBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    // 我的反馈：null=加载中（有 loader 时），空列表=暂无，error 非空=失败可重试
    var myFeedback by remember { mutableStateOf(initialMyFeedback) }
    var myFeedbackError by remember { mutableStateOf<String?>(null) }
    var myFeedbackLoading by remember { mutableStateOf(false) }
    var myFeedbackRefreshPending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // force=true（提交成功后刷新）不被 loading 守卫吞：正在加载时
    // 先记 pending，当前加载一结束立刻再拉一次，保证新反馈出现；
    // 普通刷新仍防重复并发。
    fun refreshMyFeedback(force: Boolean = false) {
        val loader = onLoadMyFeedback ?: return
        if (myFeedbackLoading) {
            if (force) myFeedbackRefreshPending = true
            return
        }
        myFeedbackLoading = true
        scope.launch {
            try {
                myFeedback = loader()
                myFeedbackError = null
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                myFeedbackError = e.message ?: "网络不通"
            } finally {
                myFeedbackLoading = false
                if (myFeedbackRefreshPending) {
                    myFeedbackRefreshPending = false
                    refreshMyFeedback(force = true)
                }
            }
        }
    }
    LaunchedEffect(Unit) { if (initialMyFeedback == null) refreshMyFeedback() }
    // 截图由用户主动从相册选（先截 bug 页面再附），压缩后 base64 上传
    val pickScreenshot = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val encoded = withContext(Dispatchers.IO) {
                    runCatching {
                        // 两遍流式：先 bounds 只读尺寸算采样率，再开新流
                        // 采样解码；绝不 readBytes 把整张原图读进内存
                        // （大截图/原图直接 OOM）。
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            BitmapFactory.decodeStream(input, null, bounds)
                        } ?: return@runCatching null
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                            return@runCatching null
                        }
                        var sample = 1
                        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1280) sample *= 2
                        val bitmap = context.contentResolver.openInputStream(uri)?.use { input ->
                            BitmapFactory.decodeStream(
                                input, null,
                                BitmapFactory.Options().apply { inSampleSize = sample },
                            )
                        } ?: return@runCatching null
                        val out = java.io.ByteArrayOutputStream()
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out)
                        bitmap to Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    }.getOrNull()
                }
                if (encoded != null) {
                    screenshotBitmap = encoded.first
                    screenshotBase64 = encoded.second
                    feedbackNote = "已附截图"
                } else {
                    feedbackNote = "这张图读不了，换一张试试"
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding()
            .padding(horizontal = XmlySpace.Page).imePadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(XmlyColors.Card)
                    .border(0.5.dp, XmlyColors.CardBorder, CircleShape)
                    .pressClickable(scale = 0.92f, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MiuixIcons.Regular.Back, "返回", tint = XmlyColors.TextPrimary,
                    modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
            Text("Bug 反馈", style = XmlyType.Display, color = XmlyColors.TextPrimary)
        }
        Spacer(Modifier.height(24.dp))

        // Bug 反馈（真提交 + 自动诊断）
        SettingsSection("提交反馈", "提交到服务器")
        Spacer(Modifier.height(12.dp))
        SettingsCard {
            Column(Modifier.padding(16.dp)) {
                Box(
                    Modifier.fillMaxWidth().height(110.dp)
                        .clip(RoundedCornerShape(XmlyRadius.NestedInput)).background(XmlyColors.Bg)
                        .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.NestedInput))
                        .padding(14.dp)
                ) {
                    if (feedback.isEmpty()) {
                        Text("哪里出错了？描述一下问题…",
                            style = XmlyType.BodyRegular, color = XmlyColors.TextTertiary)
                    }
                    BasicTextField(
                        value = feedback,
                        onValueChange = {
                            feedback = it.take(FeedbackClient.MAX_CHARS); feedbackNote = null
                            // 输入即存草稿，切页/退后台不丢；删空即清除旧草稿。
                            onSaveFeedback(it.trim())
                        },
                        textStyle = TextStyle(fontSize = 15.sp, color = XmlyColors.TextPrimary,
                            lineHeight = 22.sp),
                        cursorBrush = SolidColor(XmlyColors.Accent),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().height(72.dp)
                        .clip(RoundedCornerShape(XmlyRadius.NestedInput)).background(XmlyColors.Bg)
                        .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.NestedInput))
                        .padding(14.dp)
                ) {
                    if (feedbackSteps.isEmpty()) {
                        Text("复现步骤（选填）：1. 打开… 2. 点… 3. 出现…",
                            style = XmlyType.BodyRegular, color = XmlyColors.TextTertiary)
                    }
                    BasicTextField(
                        value = feedbackSteps,
                        onValueChange = {
                            feedbackSteps = it.take(FeedbackClient.MAX_CHARS); feedbackNote = null
                        },
                        textStyle = TextStyle(fontSize = 15.sp, color = XmlyColors.TextPrimary,
                            lineHeight = 22.sp),
                        cursorBrush = SolidColor(XmlyColors.Accent),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.height(12.dp))
                // 诊断日志开关（默认关）：关时不记录不上传；遇 Bug 打开后
                // 去复现一次，回来发送即自动附带本次日志。
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(XmlyRadius.NestedInput))
                        .background(XmlyColors.Bg)
                        .border(0.5.dp, XmlyColors.CardBorder,
                            RoundedCornerShape(XmlyRadius.NestedInput))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (diagnosticsLogEnabled) "诊断日志记录中" else "诊断日志",
                            style = XmlyType.BodyRegular,
                            fontWeight = FontWeight.Medium,
                            color = XmlyColors.TextPrimary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (diagnosticsLogEnabled)
                                "已记录 $diagnosticsLogLines 行，发送反馈时自动附带；" +
                                    "还没复现的话先去复现一次再回来发"
                            else "默认关闭，不会记录。遇到问题先打开开关，" +
                                "再复现一次，日志会随反馈一起上传",
                            style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                            lineHeight = 18.sp,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    DiagnosticsLogSwitch(
                        enabled = diagnosticsLogEnabled,
                        onEnabledChange = onDiagnosticsLogEnabled,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.clip(CircleShape).background(XmlyColors.ChipBg)
                            .pressClickable(scale = 0.95f) { pickScreenshot.launch("image/*") }
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text(if (screenshotBase64 == null) "＋ 附截图" else "换截图",
                            style = XmlyType.Caption, fontWeight = FontWeight.SemiBold,
                            color = XmlyColors.TextSecondary)
                    }
                    if (screenshotBitmap != null) {
                        Spacer(Modifier.width(10.dp))
                        Image(
                            bitmap = screenshotBitmap!!.asImageBitmap(),
                            contentDescription = "已附截图",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(44.dp)
                                .clip(RoundedCornerShape(XmlyRadius.NestedInput)),
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier.clip(CircleShape).background(XmlyColors.ChipBg)
                                .pressClickable(scale = 0.95f) {
                                    screenshotBase64 = null; screenshotBitmap = null
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text("移除", style = XmlyType.Caption,
                                fontWeight = FontWeight.SemiBold,
                                color = XmlyColors.TextSecondary)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .shadow(12.dp, CircleShape, clip = false,
                                ambientColor = XmlyColors.Accent.copy(alpha = 0.28f),
                                spotColor = XmlyColors.Accent.copy(alpha = 0.34f))
                            .clip(CircleShape)
                            .background(Brush.horizontalGradient(
                                listOf(Color(0xFFF97B4A), XmlyColors.AccentDeep)))
                            .pressClickable(scale = 0.95f) {
                                val text = feedback.trim()
                                when {
                                    feedbackSending -> Unit
                                    text.isBlank() -> feedbackNote = "先写下哪里出错了再发送"
                                    onSubmitFeedback == null -> {
                                        onSaveFeedback(text)
                                        feedbackNote = "草稿已存本机"
                                    }
                                    else -> {
                                        feedbackSending = true
                                        feedbackNote = null
                                        onSaveFeedback(text)
                                        scope.launch {
                                            try {
                                                val id = onSubmitFeedback(
                                                    FeedbackInput(
                                                        content = text,
                                                        steps = feedbackSteps.trim(),
                                                        screenshotBase64 = screenshotBase64,
                                                        // 只在日志开关开着时附带本次日志
                                                        includeDiagnostics = diagnosticsLogEnabled,
                                                    )
                                                )
                                                feedback = ""
                                                feedbackSteps = ""
                                                screenshotBase64 = null
                                                screenshotBitmap = null
                                                onSaveFeedback("")
                                                feedbackNote = "已发送，谢谢反馈（编号 #$id）"
                                                refreshMyFeedback(force = true)
                                            } catch (e: Exception) {
                                                if (e is kotlinx.coroutines.CancellationException) throw e
                                                feedbackNote =
                                                    "发送失败：${e.message ?: "网络不通"}，草稿已保留"
                                            } finally {
                                                feedbackSending = false
                                            }
                                        }
                                    }
                                }
                            }
                            .padding(horizontal = 24.dp, vertical = 11.dp)
                    ) {
                        Text(if (feedbackSending) "发送中…" else "发送反馈", color = Color.White,
                            style = XmlyType.BodyRegular, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(feedbackNote ?: if (diagnosticsLogEnabled)
                        "将附带版本/机型/系统/页面/网络与本次诊断日志，不发送账号信息"
                    else "附带版本/机型/系统/页面，不发送账号信息；日志开关关着，不附带日志",
                        style = XmlyType.Meta, color = XmlyColors.TextTertiary,
                        modifier = Modifier.weight(1f), lineHeight = 18.sp)
                }
            }
        }
        // 我的反馈：本机提交过的反馈与处理进度（待处理/处理中/已修复/已拒绝）
        if (onLoadMyFeedback != null || initialMyFeedback != null) {
            Spacer(Modifier.height(28.dp))
            SettingsSection("我的反馈", "处理进度")
            Spacer(Modifier.height(12.dp))
            SettingsCard {
                val items = myFeedback
                when {
                    items == null && myFeedbackError == null -> {
                        Text("正在加载…", style = XmlyType.BodyRegular,
                            color = XmlyColors.TextSecondary,
                            modifier = Modifier.padding(16.dp))
                    }
                    items.isNullOrEmpty() && myFeedbackError != null -> {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("加载失败：$myFeedbackError",
                                style = XmlyType.BodyRegular,
                                color = XmlyColors.TextSecondary,
                                modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(12.dp))
                            Box(
                                Modifier.clip(CircleShape).background(XmlyColors.ChipBg)
                                    .pressClickable(scale = 0.92f) { refreshMyFeedback() }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text("重试", style = XmlyType.Caption,
                                    fontWeight = FontWeight.SemiBold,
                                    color = XmlyColors.TextSecondary)
                            }
                        }
                    }
                    items.isNullOrEmpty() -> {
                        Text("还没有提交过反馈，提交后可在这里看处理进度",
                            style = XmlyType.BodyRegular,
                            color = XmlyColors.TextSecondary,
                            modifier = Modifier.padding(16.dp))
                    }
                    else -> {
                        items.forEachIndexed { index, item ->
                            if (index > 0) SettingsDivider()
                            MyFeedbackRow(item)
                        }
                        if (myFeedbackError != null) {
                            SettingsDivider()
                            Row(
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("刷新失败：$myFeedbackError",
                                    style = XmlyType.Meta,
                                    color = XmlyColors.TextTertiary,
                                    modifier = Modifier.weight(1f))
                                Box(
                                    Modifier.clip(CircleShape).background(XmlyColors.ChipBg)
                                        .pressClickable(scale = 0.92f) { refreshMyFeedback() }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text("重试", style = XmlyType.Caption,
                                        fontWeight = FontWeight.SemiBold,
                                        color = XmlyColors.TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
        // 给浮动迷你播放器 + 底栏留白，避免最后一张卡被盖住
        Spacer(Modifier.height(bottomInset))
    }
}


/**
 * 跳过片头/片尾自定义秒数行：点行展开输入框自己填秒数（0-${'$'}MAX_SKIP_SEC），
 * -5/+5 微调，保存才生效；填 0 或点关闭即关。不要预设档位循环切换。
 */
@Composable
private fun SkipSecondsRow(
    title: String,
    subtitle: String,
    seconds: Int,
    editing: Boolean,
    onToggleEdit: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var text by remember(seconds, editing) {
        mutableStateOf(if (seconds > 0) seconds.toString() else "")
    }
    val parsed = parseSkipSeconds(text)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(
            Modifier.fillMaxWidth().pressClickable(scale = 0.99f, onClick = onToggleEdit),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = XmlyType.BodyRegular, fontWeight = FontWeight.Medium,
                    color = XmlyColors.TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = XmlyType.Meta, color = XmlyColors.TextSecondary)
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.clip(CircleShape).background(XmlyColors.ChipBg)
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(if (seconds > 0) "$seconds 秒" else "关",
                    style = XmlyType.Caption, fontWeight = FontWeight.SemiBold,
                    color = XmlyColors.TextSecondary)
            }
        }
        if (editing) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SkipStepChip("-5") {
                    val cur = parsed ?: 0
                    text = (cur - 5).coerceAtLeast(0).toString()
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.weight(1f).height(48.dp)
                        .clip(RoundedCornerShape(XmlyRadius.NestedInput))
                        .background(XmlyColors.Bg)
                        .border(0.5.dp, XmlyColors.CardBorder,
                            RoundedCornerShape(XmlyRadius.NestedInput))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (text.isEmpty()) {
                        Text("输入秒数", style = XmlyType.BodyRegular,
                            color = XmlyColors.TextTertiary, textAlign = TextAlign.Center)
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it.filter { c -> c.isDigit() }.take(3) },
                        textStyle = TextStyle(fontSize = 17.sp,
                            color = XmlyColors.TextPrimary, textAlign = TextAlign.Center),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        cursorBrush = SolidColor(XmlyColors.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text("秒", style = XmlyType.BodyRegular, color = XmlyColors.TextSecondary)
                Spacer(Modifier.width(10.dp))
                SkipStepChip("+5") {
                    val cur = parsed ?: 0
                    text = (cur + 5).coerceAtMost(MAX_SKIP_SEC).toString()
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.clip(CircleShape).background(XmlyColors.ChipBg)
                        .pressClickable(scale = 0.95f) { onSave(0) }
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text("关闭", style = XmlyType.Caption, fontWeight = FontWeight.SemiBold,
                        color = XmlyColors.TextSecondary)
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    if (parsed == null) "填 1-$MAX_SKIP_SEC 的秒数，0 为关"
                    else if (parsed == 0) "保存后关闭"
                    else "保存后跳过 $parsed 秒",
                    style = XmlyType.Meta, color = XmlyColors.TextTertiary,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.clip(CircleShape)
                        .background(if (parsed != null) XmlyColors.Accent else XmlyColors.ChipBg)
                        .pressClickable(scale = 0.95f) { parsed?.let(onSave) }
                        .padding(horizontal = 22.dp, vertical = 9.dp)
                ) {
                    Text("保存", style = XmlyType.Caption, fontWeight = FontWeight.SemiBold,
                        color = if (parsed != null) Color.White else XmlyColors.TextTertiary)
                }
            }
        }
    }
}

@Composable
private fun SkipStepChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 52.dp, height = 48.dp).clip(CircleShape)
            .background(XmlyColors.ChipBg)
            .pressClickable(scale = 0.94f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = XmlyType.BodyRegular, fontWeight = FontWeight.SemiBold,
            color = XmlyColors.TextSecondary)
    }
}


/** 可折叠设置分区头：标题 + 当前值摘要 + 展开/收起，整行可点。 */
@Composable
private fun CollapsibleSettingsSection(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().pressClickable(scale = 0.99f, onClick = onToggle)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = XmlyType.Section, color = XmlyColors.TextPrimary)
        Spacer(Modifier.width(8.dp))
        Text(summary, style = XmlyType.Caption, color = XmlyColors.TextTertiary,
            modifier = Modifier.weight(1f))
        Box(
            Modifier.clip(CircleShape).background(XmlyColors.ChipBg)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(if (expanded) "收起" else "展开", style = XmlyType.Caption,
                fontWeight = FontWeight.SemiBold, color = XmlyColors.TextSecondary)
        }
    }
}

@Composable
private fun SettingsSection(title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(title, style = XmlyType.Section, color = XmlyColors.TextPrimary)
        Spacer(Modifier.width(8.dp))
        Text(subtitle, style = XmlyType.Caption, color = XmlyColors.TextTertiary)
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(XmlyRadius.Card), clip = false,
                ambientColor = XmlyColors.Shadow.copy(alpha = 0.06f),
                spotColor = XmlyColors.Shadow.copy(alpha = 0.09f))
            .clip(RoundedCornerShape(XmlyRadius.Card)).background(XmlyColors.Card)
            .border(0.5.dp, XmlyColors.CardBorder, RoundedCornerShape(XmlyRadius.Card))
    ) { content() }
}

@Composable
private fun SettingsDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(0.5.dp)
        .background(XmlyColors.Divider))
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    action: String?,
    danger: Boolean = false,
    onAction: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (action != null) Modifier.pressClickable(scale = 0.99f, onClick = onAction)
                  else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = XmlyType.BodyRegular, fontWeight = FontWeight.Medium,
                color = XmlyColors.TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = XmlyType.Meta, color = XmlyColors.TextSecondary)
        }
        if (action != null) {
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.clip(CircleShape)
                    .background(if (danger) XmlyColors.AccentSoft else XmlyColors.ChipBg)
                    .pressClickable(scale = 0.92f, onClick = onAction)
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(action, style = XmlyType.Caption, fontWeight = FontWeight.SemiBold,
                    color = if (danger) XmlyColors.AccentDeep else XmlyColors.TextSecondary)
            }
        }
    }
}


/**
 * 进度回写开关行：默认开。听屿播放进度同步回官方云端历史，
 * 官方 App 能接着听；走非官方上报路径，有账号风控风险，状态行
 * 如实显示待同步/已同步/失败原因，不假装成功。
 */
@Composable
private fun CloudWritebackRow(
    enabled: Boolean,
    status: String,
    onEnabledChange: ((Boolean) -> Unit)?,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(
                if (onEnabledChange != null)
                    Modifier.pressClickable(scale = 0.99f) { onEnabledChange(!enabled) }
                else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("进度同步到官方", style = XmlyType.BodyRegular,
                fontWeight = FontWeight.Medium, color = XmlyColors.TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(
                if (enabled) status
                else "已关闭，只存本机断点；打开后同步回官方云端历史，有账号风控风险",
                style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                lineHeight = 18.sp,
            )
        }
        Spacer(Modifier.width(12.dp))
        DiagnosticsLogSwitch(enabled = enabled, onEnabledChange = onEnabledChange)
    }
}

/**
 * 诊断日志开关行（设置页帮助与反馈卡）：整行可点切换。
 * 默认关、平时不生成日志；遇 Bug 打开复现，提交反馈自动附带。
 */
@Composable
private fun DiagnosticsLogRow(
    enabled: Boolean,
    onEnabledChange: ((Boolean) -> Unit)?,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(
                if (onEnabledChange != null)
                    Modifier.pressClickable(scale = 0.99f) { onEnabledChange(!enabled) }
                else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("诊断日志", style = XmlyType.BodyRegular,
                fontWeight = FontWeight.Medium, color = XmlyColors.TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(
                if (enabled) "记录中：复现问题后到 Bug 反馈提交，会自动附带本次日志"
                else "默认关闭，不记录日志；遇到问题时打开，再复现一次",
                style = XmlyType.Meta, color = XmlyColors.TextSecondary,
                lineHeight = 18.sp,
            )
        }
        Spacer(Modifier.width(12.dp))
        DiagnosticsLogSwitch(enabled = enabled, onEnabledChange = onEnabledChange)
    }
}

/** 胶囊开关：开橙色轨道、关灰色，滑块弹簧滑动（同界面药丸风格）。 */
@Composable
private fun DiagnosticsLogSwitch(
    enabled: Boolean,
    onEnabledChange: ((Boolean) -> Unit)?,
) {
    val knobOffset by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (enabled) 22.dp else 0.dp,
        animationSpec = XmlyMotion.tab(),
        label = "diagnosticsLogSwitch",
    )
    Box(
        Modifier.size(width = 52.dp, height = 30.dp)
            .clip(CircleShape)
            .background(if (enabled) XmlyColors.Accent else XmlyColors.ChipBg)
            .then(
                if (onEnabledChange != null)
                    Modifier.pressClickable(scale = 0.94f) { onEnabledChange(!enabled) }
                else Modifier
            )
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier.offset(x = knobOffset).size(24.dp)
                .shadow(3.dp, CircleShape, clip = false)
                .clip(CircleShape).background(Color.White)
        )
    }
}

@Composable
private fun MyFeedbackRow(item: MyFeedback) {
    val (label, bg, fg) = when (item.status) {
        "processing", "in_progress" -> Triple(
            "处理中",
            if (XmlyColors.dark) Color(0xFF1D2A3A) else Color(0xFFE3EEFC),
            if (XmlyColors.dark) Color(0xFF7AB3F5) else Color(0xFF1F6FDE),
        )
        "fixed" -> Triple(
            "已修复",
            if (XmlyColors.dark) Color(0xFF1C2E22) else Color(0xFFE2F3E7),
            if (XmlyColors.dark) Color(0xFF6FCF97) else Color(0xFF1E7D46),
        )
        "rejected" -> Triple(
            "已拒绝", XmlyColors.ChipBg, XmlyColors.TextTertiary,
        )
        else -> Triple("待处理", XmlyColors.AccentSoft, XmlyColors.AccentDeep)
    }
    // 进度段：待处理 1/3、处理中 2/3、已修复 3/3；已拒绝不画进度段
    val step = when (item.status) {
        "processing", "in_progress" -> 2
        "fixed" -> 3
        "rejected" -> 0
        else -> 1
    }
    val dateText = remember(item.createdAtSec) {
        if (item.createdAtSec <= 0) "" else java.text.SimpleDateFormat(
            "MM-dd HH:mm", java.util.Locale.CHINA,
        ).format(java.util.Date(item.createdAtSec * 1000))
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.summary.ifBlank { "（无摘要）" },
                style = XmlyType.BodyRegular, fontWeight = FontWeight.Medium,
                color = XmlyColors.TextPrimary,
                maxLines = 2, modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.clip(CircleShape).background(bg)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(label, style = XmlyType.Caption,
                    fontWeight = FontWeight.SemiBold, color = fg)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("#${item.id} · $dateText 提交",
            style = XmlyType.Meta, color = XmlyColors.TextTertiary)
        if (step > 0) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(3) { i ->
                    Box(
                        Modifier.weight(1f).height(4.dp).clip(CircleShape)
                            .background(if (i < step) fg else XmlyColors.ChipBg)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row {
                Text("待处理", style = XmlyType.Meta,
                    color = if (step >= 1) fg else XmlyColors.TextTertiary,
                    modifier = Modifier.weight(1f))
                Text("处理中", style = XmlyType.Meta,
                    color = if (step >= 2) fg else XmlyColors.TextTertiary,
                    modifier = Modifier.weight(1f))
                Text("已修复", style = XmlyType.Meta,
                    color = if (step >= 3) fg else XmlyColors.TextTertiary)
            }
        }
    }
}

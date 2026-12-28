package com.lin.xmly.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.lin.xmly.ui.XmlyColors
import com.lin.xmly.ui.pressClickable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Text
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * 在线更新（2026-12-26 lin 要求听屿也上服务器推送）。
 *
 * 复用 Y cam 的发版模式、独立路径互不干扰：
 * - 服务器 47.96.86.180（阿里云 ECS，nginx 静态发版）
 * - 清单 GET /api/v1/tingyu/latest  -> /srv/tingyu-updates/latest.json
 * - APK   GET /api/v1/tingyu/download/tingyu-<versionCode>.apk
 *   -> /srv/tingyu-updates/releases/
 * - latest.json 字段与 Y cam 同款：version_code / version_name /
 *   apk_url / changelog / force / sha256 / size_bytes / released_at。
 *
 * 发版：把新 APK 传到 releases/tingyu-<code>.apk（644），再改
 * latest.json。force=false 时弹窗只在启动弹一次，点「以后再说」/
 * 遮罩/返回都记下版本号不再弹（Y cam 2026-12-24 的教训：不记
 * 稍后会每次冷启动挡界面，看起来像旧版进不去）；force=true 不可
 * 关闭。下载后校验 sha256 再拉系统安装器；同签名覆盖安装不清数据。
 *
 * 服务器只有 HTTP：明文只对该 IP 放行（network_security_config），
 * 其余流量仍强制 HTTPS。
 */
object TingyuUpdate {
    const val BASE = "http://47.96.86.180"
    const val LATEST_URL = "$BASE/api/v1/tingyu/latest"

    data class Info(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val changelog: String,
        val force: Boolean,
        val sha256: String?,
        val sizeBytes: Long,
    )

    fun parse(json: String): Info {
        val o = JSONObject(json)
        val versionCode = o.optInt("version_code", 0)
        if (versionCode <= 0) error("更新清单里的版本号不合法")
        val apk = o.optString("apk_url")
        // 只接受本站发版路径且文件名与版本号一致，清单被篡改也不能
        // 把下载指到任意主机、任意路径或另一个版本的包。
        val apkPath = when {
            apk.startsWith("$BASE/api/v1/tingyu/download/") -> apk.removePrefix(BASE)
            apk.startsWith("/api/v1/tingyu/download/") -> apk
            else -> error("更新清单里的下载地址不合法")
        }
        if (apkPath != "/api/v1/tingyu/download/tingyu-$versionCode.apk") {
            error("更新清单里的下载地址不合法")
        }
        val sha = o.optString("sha256", "").takeIf { it.isNotBlank() }
        if (sha != null && !Regex("[0-9a-fA-F]{64}").matches(sha)) {
            error("更新清单里的校验值不合法")
        }
        val size = o.optLong("size_bytes", 0L)
        if (size < 0) error("更新清单里的安装包大小不合法")
        return Info(
            versionCode = versionCode,
            versionName = o.optString("version_name", ""),
            apkUrl = BASE + apkPath,
            changelog = o.optString("changelog", ""),
            force = parseForce(o),
            sha256 = sha,
            sizeBytes = size,
        )
    }

    /** force 宽容解析：清单偶尔写 1/"true" 时 optBoolean 会误判为非强制。 */
    internal fun parseForce(o: JSONObject): Boolean = when (val v = o.opt("force")) {
        null -> false
        is Boolean -> v
        is Number -> v.toDouble() != 0.0
        is String -> v.trim().lowercase() in setOf("true", "1", "yes")
        else -> false
    }

    /**
     * cache/updates 里该清的旧包：只认 tingyu-<code>.apk(.part)，
     * keepVersionCode 为当前最新版时保留它（含下载中的 .part），
     * 为 null 表示已是最新、无包需要保留，匹配的全部清。
     * 其它文件一律不动。
     */
    internal fun staleApkFiles(files: List<File>, keepVersionCode: Int?): List<File> =
        files.filter { file ->
            val code = Regex("""tingyu-(\d+)\.apk(\.part)?""")
                .matchEntire(file.name)?.groupValues?.get(1)?.toIntOrNull()
            code != null && code != keepVersionCode
        }

    /** 清理非当前版本旧包（检查更新路径顺手做，失败静默不打扰）。 */
    fun cleanupStaleApks(context: Context, keepVersionCode: Int?) {
        runCatching {
            val dir = File(context.cacheDir, "updates")
            val files = dir.listFiles()?.toList().orEmpty()
            staleApkFiles(files, keepVersionCode).forEach { it.delete() }
        }
    }

    fun installedVersionCode(context: Context): Long = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode
        else @Suppress("DEPRECATION") info.versionCode.toLong()
    }.getOrDefault(0L)

    suspend fun fetchLatest(): Info = withContext(Dispatchers.IO) {
        val conn = (URL(LATEST_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "Tingyu-Android")
            // 清单不许吃缓存，否则推了新版也查不到
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            if (conn.responseCode != 200) error("更新服务器返回 ${conn.responseCode}")
            parse(conn.inputStream.bufferedReader().readText())
        } finally {
            conn.disconnect()
        }
    }

    fun apkFile(context: Context, info: Info): File =
        File(File(context.cacheDir, "updates").apply { mkdirs() },
            "tingyu-${info.versionCode}.apk")

    /** 已下载且 sha256 对得上就不用重下。任何 IO 异常都当没下载，不崩。 */
    fun isDownloaded(context: Context, info: Info): Boolean = runCatching {
        val file = apkFile(context, info)
        if (!file.exists() || file.length() == 0L) return@runCatching false
        if (info.sizeBytes > 0 && file.length() != info.sizeBytes) return@runCatching false
        val expected = info.sha256 ?: return@runCatching true
        sha256Of(file).equals(expected, ignoreCase = true)
    }.getOrDefault(false)

    suspend fun download(
        context: Context,
        info: Info,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val target = apkFile(context, info)
        if (isDownloaded(context, info)) {
            onProgress(1f)
            return@withContext target
        }
        val tmp = File(target.parentFile, target.name + ".part")
        val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "Tingyu-Android")
        }
        try {
            if (conn.responseCode != 200) error("下载失败（${conn.responseCode}）")
            val total = if (info.sizeBytes > 0) info.sizeBytes
                else conn.contentLengthLong
            val deadlineMs = System.currentTimeMillis() + 5 * 60_000L
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        if (System.currentTimeMillis() > deadlineMs) {
                            error("下载超时，检查网络后重新下载")
                        }
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (info.sizeBytes > 0 && done > info.sizeBytes) {
                            error("安装包大小与清单不符，已停止下载")
                        }
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        } catch (e: CancellationException) {
            tmp.delete()
            throw e
        } catch (e: Exception) {
            tmp.delete()
            throw e
        } finally {
            conn.disconnect()
        }
        if (info.sizeBytes > 0 && tmp.length() != info.sizeBytes) {
            tmp.delete()
            error("安装包没下载完整，请重新下载")
        }
        val expected = info.sha256
        if (expected != null && !sha256Of(tmp).equals(expected, ignoreCase = true)) {
            tmp.delete()
            error("安装包校验没通过，请重新下载")
        }
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        onProgress(1f)
        target
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** 拉系统安装器；没开「安装未知应用」先跳设置页授权。 */
    fun install(context: Context, file: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val uri = FileProvider.getUriForFile(
            context, "${context.packageName}.fileprovider", file,
        )
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    // 稍后提醒记录：记下被推迟的版本号，同版本不再弹，新版本照常弹。
    private const val PREFS = "tingyu_update"
    private const val KEY_DISMISSED = "dismissed_version_code"

    fun dismissedCode(context: Context): Int = runCatching {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_DISMISSED, 0)
    }.getOrDefault(0)

    fun recordDismissed(context: Context, versionCode: Int) {
        // commit：点了「以后再说」立刻杀进程也不能丢记录反复弹。
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_DISMISSED, versionCode).commit()
    }
}

private enum class UpdatePhase { Available, Downloading, Ready, Failed }

/**
 * 启动检查更新弹窗。自绘遮罩 + 卡片（不用 Miuix OverlayDialog，
 * Y cam 实测它真 show() 时全黑）。挂在 AppRoot 最外层，
 * 检查失败静默（断网不打扰听书）。
 */
@Composable
fun UpdateCheckOverlay(
    manualCheckKey: Int = 0,
    fetchLatest: suspend () -> TingyuUpdate.Info = { TingyuUpdate.fetchLatest() },
    installedVersionCode: (Context) -> Long = { TingyuUpdate.installedVersionCode(it) },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<TingyuUpdate.Info?>(null) }
    var phase by remember { mutableStateOf(UpdatePhase.Available) }
    var progress by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }

    var manualMessage by remember { mutableStateOf<String?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(manualCheckKey) {
        val manual = manualCheckKey > 0
        if (!manual) delay(900) // 等首页先出来，别一开屏就挡
        val latest = runCatching { fetchLatest() }.getOrNull()
        if (latest == null) {
            if (manual) manualMessage = "检查更新失败，检查网络后重试"
            return@LaunchedEffect
        }
        val installed = installedVersionCode(context)
        // 顺手清非当前版本旧包：有新版只留新版的包（推迟安装还要用），
        // 已是最新则下载过的包都已无用、全清。放 IO 线程不卡启动。
        withContext(Dispatchers.IO) {
            TingyuUpdate.cleanupStaleApks(
                context,
                keepVersionCode = if (latest.versionCode > installed) {
                    latest.versionCode
                } else {
                    null
                },
            )
        }
        if (latest.versionCode <= installed) {
            if (manual) manualMessage = "已经是最新版本"
            return@LaunchedEffect
        }
        // 手动检查忽略「以后再说」记录，否则推迟过的版本再也装不上。
        if (!manual && !latest.force &&
            latest.versionCode <= TingyuUpdate.dismissedCode(context)
        ) return@LaunchedEffect
        // sha256 校验挪 IO 线程，别在启动时卡主线程读整包。
        val downloaded = withContext(Dispatchers.IO) {
            TingyuUpdate.isDownloaded(context, latest)
        }
        phase = if (downloaded) UpdatePhase.Ready else UpdatePhase.Available
        error = null
        progress = 0f
        info = latest
    }

    val update = info
    if (update == null) {
        if (manualMessage != null) {
            androidx.activity.compose.BackHandler(enabled = true) {
                manualMessage = null
            }
        }
        manualMessage?.let { msg ->
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { manualMessage = null },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 32.dp)
                        .clip(RoundedCornerShape(28.dp)).background(XmlyColors.Card)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {}
                        .padding(24.dp),
                ) {
                    Text(msg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        color = XmlyColors.TextPrimary)
                    Spacer(Modifier.height(18.dp))
                    Box(
                        Modifier.fillMaxWidth().clip(CircleShape)
                            .background(XmlyColors.Accent)
                            .pressClickable(scale = 0.97f) { manualMessage = null }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("知道了", fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            color = Color.White)
                    }
                }
            }
        }
        return
    }

    fun dismiss() {
        // 下载中不许遮罩/返回推迟：旧版会记下版本号，下载完也不再弹，
        // 这个版本从此装不上。
        if (update.force || phase == UpdatePhase.Downloading) return
        TingyuUpdate.recordDismissed(context, update.versionCode)
        info = null
    }

    fun startDownload() {
        phase = UpdatePhase.Downloading
        error = null
        progress = 0f
        downloadJob = scope.launch {
            try {
                TingyuUpdate.download(context, update) { progress = it }
                phase = UpdatePhase.Ready
            } catch (e: CancellationException) {
                phase = UpdatePhase.Available
                progress = 0f
            } catch (e: Exception) {
                phase = UpdatePhase.Failed
                error = e.message ?: "下载失败，检查网络后重试"
            }
        }
    }

    // 返回键 = 以后再说（force 时不响应）
    // force 时也消费返回键，别让底下路由在弹窗后面导航。
    androidx.activity.compose.BackHandler(enabled = true) { dismiss() }

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { dismiss() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .padding(horizontal = 32.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(XmlyColors.Card)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { /* 吃掉卡片点击，别穿透到遮罩关闭 */ }
                .padding(24.dp),
        ) {
            Text(
                "发现新版本 ${update.versionName}",
                fontSize = 19.sp, fontWeight = FontWeight.Bold,
                color = XmlyColors.TextPrimary,
            )
            if (update.changelog.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    update.changelog,
                    fontSize = 14.5.sp, lineHeight = 21.sp,
                    color = XmlyColors.TextSecondary,
                    modifier = Modifier.heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                )
            }
            if (update.sizeBytes > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "安装包约 ${"%.1f".format(update.sizeBytes / 1024.0 / 1024.0)} MB",
                    fontSize = 12.5.sp, color = XmlyColors.TextTertiary,
                )
            }

            when (phase) {
                UpdatePhase.Downloading -> {
                    Spacer(Modifier.height(20.dp))
                    Box(
                        Modifier.fillMaxWidth().height(6.dp)
                            .clip(CircleShape).background(XmlyColors.ChipBg)
                    ) {
                        Box(
                            Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f))
                                .height(6.dp).clip(CircleShape)
                                .background(XmlyColors.Accent)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "正在下载 ${(progress * 100).toInt()}%",
                            fontSize = 13.sp, color = XmlyColors.TextSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            Modifier.clip(CircleShape)
                                .background(XmlyColors.ChipBg)
                                .pressClickable(scale = 0.97f) { downloadJob?.cancel() }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                "取消下载", fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = XmlyColors.TextPrimary,
                            )
                        }
                    }
                }
                UpdatePhase.Failed -> {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        error ?: "下载失败",
                        fontSize = 13.5.sp, color = XmlyColors.AccentDeep,
                    )
                }
                else -> Unit
            }

            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth()) {
                if (!update.force && phase != UpdatePhase.Downloading) {
                    Box(
                        Modifier.weight(1f).clip(CircleShape)
                            .background(XmlyColors.ChipBg)
                            .pressClickable(scale = 0.97f) { dismiss() }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "以后再说", fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = XmlyColors.TextPrimary,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                }
                val primaryLabel = when (phase) {
                    UpdatePhase.Available -> "立即更新"
                    UpdatePhase.Downloading -> "下载中…"
                    UpdatePhase.Ready -> "立即安装"
                    UpdatePhase.Failed -> "重新下载"
                }
                Box(
                    Modifier.weight(1f).clip(CircleShape)
                        .background(
                            if (phase == UpdatePhase.Downloading) {
                                XmlyColors.Accent.copy(alpha = 0.45f)
                            } else {
                                XmlyColors.Accent
                            }
                        )
                        .pressClickable(scale = 0.97f) {
                            when (phase) {
                                UpdatePhase.Available, UpdatePhase.Failed -> startDownload()
                                UpdatePhase.Ready -> scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        TingyuUpdate.isDownloaded(context, update)
                                    }
                                    if (ok) {
                                        runCatching {
                                            TingyuUpdate.install(
                                                context, TingyuUpdate.apkFile(context, update),
                                            )
                                        }.onFailure {
                                            phase = UpdatePhase.Failed
                                            error = "拉起安装器失败，重新下载再试"
                                        }
                                    } else {
                                        // 缓存被系统清掉：回落重新下载，不卡在假 Ready。
                                        phase = UpdatePhase.Available
                                        error = "安装包已失效，请重新下载"
                                    }
                                }
                                UpdatePhase.Downloading -> Unit
                            }
                        }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        primaryLabel, fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold, color = Color.White,
                    )
                }
            }
        }
    }
}

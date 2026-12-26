package com.lin.xmly.feedback

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.StatFs
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 反馈诊断日志（2026-12-26 lin 要求自动附带最近错误日志）：
 * 本机环形记录页面轨迹 + 关键错误 + 崩溃，落 filesDir 持久化，
 * 提交反馈时自动带最近若干行。只记页面名/错误类型/脱敏消息，
 * 不记 Cookie、账号、播放地址、搜索词等隐私内容。
 */
object DiagnosticsLog {
    private const val MAX_LINES = 200
    private const val MAX_LINE_CHARS = 600
    private var logFile: File? = null
    private val lock = Any()
    @Volatile private var crashHandlerInstalled = false

    fun init(context: Context) {
        synchronized(lock) {
            if (logFile == null) {
                logFile = File(context.filesDir, "diagnostics.log")
            }
        }
        if (!crashHandlerInstalled) {
            crashHandlerInstalled = true
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                runCatching {
                    recordError("崩溃", "${thread.name}: ${error.javaClass.name}: ${error.message}")
                    error.stackTrace.take(12).forEach { frame ->
                        record("崩溃栈", frame.toString())
                    }
                }
                previous?.uncaughtException(thread, error)
            }
        }
    }

    fun record(tag: String, message: String) {
        val file = logFile ?: return
        val time = SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(Date())
        val line = "$time [$tag] ${sanitize(message).take(MAX_LINE_CHARS)}"
        synchronized(lock) {
            runCatching {
                file.appendText(line + "\n")
                // 环形截断：超过上限只留最近 MAX_LINES 行
                val lines = file.readLines()
                if (lines.size > MAX_LINES + 40) {
                    file.writeText(lines.takeLast(MAX_LINES).joinToString("\n") + "\n")
                }
            }
        }
    }

    fun recordError(tag: String, message: String?) =
        record(tag, message?.takeIf { it.isNotBlank() } ?: "未知错误")

    fun recordError(tag: String, error: Throwable) =
        record(tag, "${error.javaClass.simpleName}: ${error.message ?: ""}")

    /** 最近日志文本（提交反馈自动附带），无记录返回空串。 */
    fun recent(maxLines: Int = 80): String {
        val file = logFile ?: return ""
        return synchronized(lock) {
            runCatching { file.readLines().takeLast(maxLines).joinToString("\n") }
                .getOrDefault("")
        }
    }

    /** 脱敏：抹掉 Cookie/token/长串密钥样文本与 URL 查询串。 */
    internal fun sanitize(text: String): String = text
        .replace(Regex("(?i)(cookie|token|authorization|xm-sign)\\s*[:=]\\s*\\S+"), "$1=***")
        .replace(Regex("https?://\\S+\\?\\S+")) { it.value.substringBefore('?') + "?***" }
        .replace(Regex("[A-Za-z0-9_\\-]{40,}"), "***")
        .replace(Regex("\\s+"), " ")
        .trim()
}

/**
 * 收集系统/网络诊断信息（提交反馈自动附带）：
 * 机型厂商、Android 版本、ABI、屏幕、语言时区、网络类型、电池、剩余存储。
 * 不含账号、位置、设备唯一标识。
 */
fun collectDiagnostics(context: Context): JSONObject {
    val metrics = context.resources.displayMetrics
    val battery = runCatching {
        val intent = context.registerReceiver(
            null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        JSONObject()
            .put("level_percent", if (level >= 0 && scale > 0) level * 100 / scale else -1)
            .put("charging", status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL)
    }.getOrDefault(JSONObject())
    val storageFreeMb = runCatching {
        StatFs(context.filesDir.path).availableBytes / 1024 / 1024
    }.getOrDefault(-1L)
    return JSONObject()
        .put("manufacturer", Build.MANUFACTURER.orEmpty())
        .put("brand", Build.BRAND.orEmpty())
        .put("model", Build.MODEL.orEmpty())
        .put("device", Build.DEVICE.orEmpty())
        .put("product", Build.PRODUCT.orEmpty())
        .put("android_release", Build.VERSION.RELEASE.orEmpty())
        .put("android_sdk", Build.VERSION.SDK_INT)
        .put("abi", Build.SUPPORTED_ABIS.firstOrNull().orEmpty())
        .put("screen_px", "${metrics.widthPixels}x${metrics.heightPixels}")
        .put("density", metrics.density.toDouble())
        .put("font_scale", context.resources.configuration.fontScale.toDouble())
        .put("locale", Locale.getDefault().toLanguageTag())
        .put("timezone", TimeZone.getDefault().id)
        .put("network", networkInfo(context))
        .put("battery", battery)
        .put("storage_free_mb", storageFreeMb)
}

private fun networkInfo(context: Context): JSONObject {
    val result = JSONObject().put("type", "unknown")
    runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return result
        val network = cm.activeNetwork ?: return result.put("type", "none")
        val caps = cm.getNetworkCapabilities(network) ?: return result
        val type = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
            else -> "other"
        }
        result.put("type", type)
            .put("vpn", caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
            .put("metered", !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
            .put("validated", caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
            .put("downstream_kbps", caps.linkDownstreamBandwidthKbps)
            .put("upstream_kbps", caps.linkUpstreamBandwidthKbps)
    }
    return result
}

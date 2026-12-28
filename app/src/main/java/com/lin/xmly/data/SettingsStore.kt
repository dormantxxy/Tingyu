package com.lin.xmly.data

import android.content.Context

/**
 * 播放音质偏好：决定 baseInfo playUrlList 的挑选顺序（XimalayaApi），
 * 只在服务端按账号权限下发的地址里选，不绕过付费/VIP 权限。
 */
enum class AudioQuality { HIGH, STANDARD, DATA_SAVER }

/**
 * 基础设置本机持久化（音质、诊断日志开关、Bug 反馈草稿与匿名安装 ID）。
 * 外观模式在 ThemeStore，离线缓存文件在 DownloadStore。
 */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("xmly_settings", Context.MODE_PRIVATE)

    var quality: AudioQuality
        get() = runCatching {
            AudioQuality.valueOf(
                prefs.getString(KEY_QUALITY, AudioQuality.HIGH.name) ?: AudioQuality.HIGH.name
            )
        }.getOrDefault(AudioQuality.HIGH)
        set(value) = prefs.edit().putString(KEY_QUALITY, value.name).apply()

    /**
     * 诊断日志开关：默认关，平时不生成日志；遇到 Bug 时用户打开、
     * 复现一次，提交反馈自动附带本次日志（DiagnosticsLog）。
     */
    var diagnosticsLogEnabled: Boolean
        // 类型损坏（旧版本/备份恢复写错类型）时回默认值，不崩启动。
        get() = runCatching { prefs.getBoolean(KEY_DIAGNOSTICS_LOG, false) }
            .getOrDefault(false)
        set(value) {
            // 关键键 commit：开关刚打开进程就被杀也不能丢（复现 Bug 靠它）。
            prefs.edit().putBoolean(KEY_DIAGNOSTICS_LOG, value).commit()
        }

    /** Bug 反馈草稿：输入即存本机，提交成功后清空，失败保留重试。 */
    val feedbackDraft: String
        get() = runCatching { prefs.getString(KEY_FEEDBACK, "") }.getOrNull().orEmpty()
    val feedbackSavedAtMs: Long
        get() = runCatching { prefs.getLong(KEY_FEEDBACK_AT, 0L) }.getOrDefault(0L)

    fun saveFeedback(text: String) {
        prefs.edit()
            .putString(KEY_FEEDBACK, text)
            .putLong(KEY_FEEDBACK_AT, System.currentTimeMillis())
            .apply()
    }

    /**
     * 匿名安装 ID：首次用到时随机生成，Bug 反馈（限流防刷/查本人进度）
     * 与启动上报（统计使用人数）共用同一个，与喜马拉雅账号无关，
     * 不发送任何账号信息。
     */
    val feedbackInstallId: String
        get() {
            val existing = runCatching { prefs.getString(KEY_FEEDBACK_INSTALL, null) }
                .getOrNull()
            if (!existing.isNullOrBlank()) return existing
            val id = java.util.UUID.randomUUID().toString()
            // 关键键 commit：生成后立刻同步落盘，避免进程被杀后换一个 ID、
            // 使用人数统计把同一台机器算成两个人。
            prefs.edit().putString(KEY_FEEDBACK_INSTALL, id).commit()
            return id
        }

    private companion object {
        const val KEY_QUALITY = "audio_quality"
        const val KEY_DIAGNOSTICS_LOG = "diagnostics_log_enabled"
        const val KEY_FEEDBACK = "feedback_draft"
        const val KEY_FEEDBACK_AT = "feedback_saved_at"
        const val KEY_FEEDBACK_INSTALL = "feedback_install_id"
    }
}

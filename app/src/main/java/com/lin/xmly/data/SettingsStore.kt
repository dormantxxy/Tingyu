package com.lin.xmly.data

import android.content.Context

/**
 * 播放音质偏好：决定 baseInfo playUrlList 的挑选顺序（XimalayaApi），
 * 只在服务端按账号权限下发的地址里选，不绕过付费/VIP 权限。
 */
enum class AudioQuality { HIGH, STANDARD, DATA_SAVER }

/** 音效预设：助眠（压高频）/清澈人声（提中高频）/环绕（虚拟环绕）。 */
enum class AudioEffectPreset { OFF, SLEEP, VOCAL, SURROUND }

/** 跳过片头/片尾自定义秒数上限（10 分钟），0=关。 */
const val MAX_SKIP_SEC = 600

/** 单本专辑的跳过片头/片尾秒数（每本书独立，0=关）。 */
data class AlbumSkip(val introSec: Int = 0, val outroSec: Int = 0)

/**
 * 基础设置本机持久化（音质、诊断日志开关、Bug 反馈草稿与匿名安装 ID）。
 * 外观模式在 ThemeStore，离线缓存文件在 DownloadStore。
 */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("xmly_settings", Context.MODE_PRIVATE)

    var duckNotifications: Boolean
        get() = prefs.getBoolean("duck_notifications", false)
        set(value) { prefs.edit().putBoolean("duck_notifications", value).apply() }

    var quality: AudioQuality
        get() = runCatching {
            AudioQuality.valueOf(
                prefs.getString(KEY_QUALITY, AudioQuality.HIGH.name) ?: AudioQuality.HIGH.name
            )
        }.getOrDefault(AudioQuality.HIGH)
        set(value) = prefs.edit().putString(KEY_QUALITY, value.name).apply()

    var audioEffect: AudioEffectPreset
        get() = runCatching {
            AudioEffectPreset.valueOf(
                prefs.getString(KEY_AUDIO_EFFECT, AudioEffectPreset.OFF.name)
                    ?: AudioEffectPreset.OFF.name
            )
        }.getOrDefault(AudioEffectPreset.OFF)
        set(value) = prefs.edit().putString(KEY_AUDIO_EFFECT, value.name).apply()

    /**
     * 备用音源（番茄畅听）：开启后播放地址优先从番茄畅听源解析，
     * 喜马拉雅账号无权限的付费/VIP 集也能听到。
     * 由设置页「播放 → 备用音源」的切换按钮控制，默认关。
     */
    var altSourceEnabled: Boolean
        get() = prefs.getBoolean(KEY_ALT_SOURCE, false)
        set(value) = prefs.edit().putBoolean(KEY_ALT_SOURCE, value).apply()

    /** 某本书上次成功的备用源（fanqie_pro / l）；没记过默认番茄。 */
    fun altSourceFor(bookKey: String): String =
        prefs.getString(KEY_ALT_SOURCE_PREFIX + bookKey, "fanqie_pro") ?: "fanqie_pro"

    fun rememberAltSource(bookKey: String, sourceId: String) {
        prefs.edit().putString(KEY_ALT_SOURCE_PREFIX + bookKey, sourceId).apply()
    }

    /**
     * 每本专辑独立的跳过片头/片尾（2026-12-29 lin 要求：每本书片头
     * 片尾不一样，设置放播放页、按专辑存）。没设过的专辑默认关，
     * 不继承旧全局值——全局值套到每本书正是要改掉的问题。
     * albumId<=0（无专辑信息）一律关，不写不读。
     */
    fun albumSkip(albumId: Long): AlbumSkip {
        if (albumId <= 0) return AlbumSkip()
        return AlbumSkip(
            introSec = runCatching { prefs.getInt(skipIntroKey(albumId), 0) }
                .getOrDefault(0).coerceIn(0, MAX_SKIP_SEC),
            outroSec = runCatching { prefs.getInt(skipOutroKey(albumId), 0) }
                .getOrDefault(0).coerceIn(0, MAX_SKIP_SEC),
        )
    }

    fun setAlbumSkipIntro(albumId: Long, seconds: Int) {
        if (albumId <= 0) return
        prefs.edit()
            .putInt(skipIntroKey(albumId), seconds.coerceIn(0, MAX_SKIP_SEC))
            .apply()
    }

    fun setAlbumSkipOutro(albumId: Long, seconds: Int) {
        if (albumId <= 0) return
        prefs.edit()
            .putInt(skipOutroKey(albumId), seconds.coerceIn(0, MAX_SKIP_SEC))
            .apply()
    }

    private fun skipIntroKey(albumId: Long) = "skip_intro_album_$albumId"
    private fun skipOutroKey(albumId: Long) = "skip_outro_album_$albumId"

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

    /**
     * 播放进度回写官方云端历史开关：默认开（2026-12-28 lin 改定）。
     * 网页端只有只读历史接口，回写要走非官方上报路径，有账号风控
     * 风险；用户可在设置里关闭，关时只存本机断点。
     */
    var cloudProgressWritebackEnabled: Boolean
        get() = runCatching { prefs.getBoolean(KEY_CLOUD_WRITEBACK, true) }
            .getOrDefault(true)
        set(value) {
            prefs.edit().putBoolean(KEY_CLOUD_WRITEBACK, value).commit()
        }

    /**
     * 进度回写设备标识：扫码 Cookie 里通常没有官方 App 的原设备 ID，
     * 本机生成一个 UUID 持久化复用，避免每次上报换设备触发风控。
     */
    val progressSyncDeviceId: String
        get() {
            val existing = runCatching { prefs.getString(KEY_SYNC_DEVICE_ID, null) }
                .getOrNull()?.trim().orEmpty()
            if (existing.matches(Regex("[A-Za-z0-9_.:\\-]{1,128}"))) return existing
            val created = java.util.UUID.randomUUID().toString()
            prefs.edit().putString(KEY_SYNC_DEVICE_ID, created).commit()
            return created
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
        const val KEY_AUDIO_EFFECT = "audio_effect_preset"
        const val KEY_ALT_SOURCE = "alt_source_enabled"
        const val KEY_ALT_SOURCE_PREFIX = "alt_source_book_"
        const val KEY_DIAGNOSTICS_LOG = "diagnostics_log_enabled"
        const val KEY_CLOUD_WRITEBACK = "cloud_progress_writeback_enabled"
        const val KEY_SYNC_DEVICE_ID = "progress_sync_device_id"
        const val KEY_FEEDBACK = "feedback_draft"
        const val KEY_FEEDBACK_AT = "feedback_saved_at"
        const val KEY_FEEDBACK_INSTALL = "feedback_install_id"
    }
}

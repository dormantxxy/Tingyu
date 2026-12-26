package com.lin.xmly.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 启动上报（2026-12-26 lin 要求统计使用人数）：冷启动时向服务器报一次
 * 匿名 install_id + 版本 + 机型，服务器 tingyu_installs 表统计累计人数/
 * 今日与 7 日活跃/累计启动，反馈空间与管理后台中控台看数。
 * 与 Bug 反馈共用同一个匿名安装 ID（SettingsStore.feedbackInstallId），
 * 不发送喜马拉雅账号、Cookie、收听历史或搜索词。
 * 失败静默：上报是统计，不能打扰听书，更不能弹错。
 */
object LaunchReporter {
    const val REPORT_URL = "http://47.96.86.180/api/v1/tingyu/report"

    /** 组请求 JSON（纯函数，单测覆盖字段与截断）。 */
    fun buildPayload(
        installId: String,
        versionName: String,
        versionCode: Long,
        model: String,
    ): String = JSONObject()
        .put("install_id", installId.take(64))
        .put("version_name", versionName.take(64))
        .put("version_code", versionCode)
        .put("model", model.take(128))
        .toString()

    /** 真上报。任何失败都吞掉返回 false，调用方不用处理。 */
    suspend fun report(
        installId: String,
        versionName: String,
        versionCode: Long,
        model: String,
    ): Boolean = withContext(Dispatchers.IO) {
        if (installId.isBlank()) return@withContext false
        val payload = buildPayload(installId, versionName, versionCode, model)
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(REPORT_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            conn.responseCode in 200..299
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
    }
}

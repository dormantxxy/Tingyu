package com.lin.xmly.feedback

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 反馈页输入：正文 + 复现步骤 + 可选截图 + 是否附带诊断日志。
 * includeDiagnostics 跟随诊断日志开关（默认关）：关时不附日志与
 * 系统诊断信息，只带正文/步骤/截图/版本/机型/页面。
 */
data class FeedbackInput(
    val content: String,
    val steps: String = "",
    val screenshotBase64: String? = null,
    val includeDiagnostics: Boolean = false,
)

/** 我的反馈一条：服务器按 install_id 返回的本人反馈进度。 */
data class MyFeedback(
    val id: Long,
    val summary: String,
    /** pending / processing / fixed / rejected（服务器 canonical）。 */
    val status: String,
    val createdAtSec: Long,
    val statusUpdatedAtSec: Long,
)

/**
 * Bug 反馈提交（2026-12-26 lin 要求接服务器；同日改诊断日志开关默认关）：
 * POST http://47.96.86.180/api/v1/tingyu/feedback（与在线更新同一台服务器，
 * 明文只对该 IP 放行）。版本、机型、系统、所在页面随反馈附带；
 * 网络状态等系统诊断与最近错误日志只在用户打开诊断日志开关、
 * 复现问题后才附带，平时不记录不上传；截图由用户主动选图附带。
 * 不发送喜马拉雅账号、Cookie、收听历史或搜索词。
 * 服务器存 SQLite，lin 在管理后台中控台查看/删除。
 */
object FeedbackClient {
    const val FEEDBACK_URL = "http://47.96.86.180/api/v1/tingyu/feedback"
    const val MY_FEEDBACK_URL = "http://47.96.86.180/api/v1/tingyu/feedback/mine"
    const val MAX_CHARS = 2000

    /** 组请求 JSON（纯函数，单测覆盖转义与诊断字段）。 */
    fun buildPayload(
        content: String,
        versionName: String,
        versionCode: Long,
        model: String,
        androidSdk: Int,
        installId: String,
        steps: String = "",
        page: String = "",
        diagnostics: JSONObject? = null,
        log: String = "",
        screenshotBase64: String? = null,
    ): String {
        val o = JSONObject()
            .put("content", content.trim().take(MAX_CHARS))
            .put("steps", steps.trim().take(MAX_CHARS))
            .put("page", page.take(200))
            .put("version_name", versionName)
            .put("version_code", versionCode)
            .put("model", model)
            .put("android_sdk", androidSdk)
            .put("install_id", installId)
            .put("log", log.takeLast(20_000))
        if (diagnostics != null) o.put("diagnostics", diagnostics)
        if (!screenshotBase64.isNullOrBlank()) {
            o.put("screenshot_base64", screenshotBase64)
        }
        return o.toString()
    }

    /** 解析成功响应里的反馈编号；不合法返回 null。 */
    fun parseFeedbackId(json: String): Long? = runCatching {
        val o = JSONObject(json)
        if (!o.optBoolean("ok", false)) null
        else o.optLong("id", 0L).takeIf { it > 0 }
    }.getOrNull()

    /** 状态中文名；未知状态按待处理显示，不编造进度。 */
    fun statusLabel(status: String): String = when (status) {
        "processing", "in_progress" -> "处理中"
        "fixed" -> "已修复"
        "rejected" -> "已拒绝"
        else -> "待处理"
    }

    /** 解析「我的反馈」响应（纯函数，单测覆盖）；不合法返回 null。 */
    fun parseMyFeedback(json: String): List<MyFeedback>? = runCatching {
        val o = JSONObject(json)
        if (!o.optBoolean("ok", false)) return@runCatching null
        val arr = o.optJSONArray("items") ?: return@runCatching null
        buildList<MyFeedback> {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optLong("id", 0L)
                if (id <= 0) continue
                add(
                    MyFeedback(
                        id = id,
                        summary = item.optString("summary"),
                        status = item.optString("status", "pending"),
                        createdAtSec = item.optDouble("created_at", 0.0).toLong(),
                        statusUpdatedAtSec =
                            item.optDouble("status_updated_at", 0.0).toLong(),
                    )
                )
            }
        }
    }.getOrNull()

    /**
     * 拉本机反馈进度（按 install_id，服务器只返回本人的）。
     * 失败抛带中文原因的异常，调用方显示失败态可重试。
     */
    suspend fun fetchMine(installId: String): List<MyFeedback> =
        withContext(Dispatchers.IO) {
            require(installId.isNotBlank()) { "本机标识缺失" }
            val url = MY_FEEDBACK_URL + "?install_id=" +
                java.net.URLEncoder.encode(installId, "UTF-8")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
            }
            try {
                val code = conn.responseCode
                val body = runCatching {
                    (if (code in 200..299) conn.inputStream else conn.errorStream)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull().orEmpty()
                if (code !in 200..299) {
                    throw IllegalStateException("服务器返回 $code")
                }
                parseMyFeedback(body)
                    ?: throw IllegalStateException("服务器响应不完整")
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                throw e
            } catch (e: Exception) {
                throw IllegalStateException("网络不通，稍后再试", e)
            } finally {
                conn.disconnect()
            }
        }

    /**
     * 真提交。成功返回反馈编号；失败抛带中文原因的异常，
     * 调用方保留草稿让用户重试，绝不假装已发送。
     */
    suspend fun submit(
        input: FeedbackInput,
        versionName: String,
        versionCode: Long,
        model: String,
        androidSdk: Int,
        installId: String,
        page: String = "",
        diagnostics: JSONObject? = null,
        log: String = "",
    ): Long = withContext(Dispatchers.IO) {
        val text = input.content.trim()
        require(text.isNotEmpty()) { "反馈内容不能为空" }
        val payload = buildPayload(
            text, versionName, versionCode, model, androidSdk, installId,
            steps = input.steps,
            page = page,
            diagnostics = if (input.includeDiagnostics) diagnostics else null,
            log = if (input.includeDiagnostics) log else "",
            screenshotBase64 = input.screenshotBase64,
        )
        val conn = (URL(FEEDBACK_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = runCatching {
                (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull().orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException(
                    when (code) {
                        429 -> "今天提交太多次了，明天再试"
                        413 -> "截图太大了，换一张小一点的"
                        400 -> "反馈内容不合要求（正文 1–2000 字，截图需为图片）"
                        else -> "服务器返回 $code"
                    }
                )
            }
            parseFeedbackId(body) ?: throw IllegalStateException("服务器响应不完整")
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException("网络不通，稍后再试", e)
        } finally {
            conn.disconnect()
        }
    }
}

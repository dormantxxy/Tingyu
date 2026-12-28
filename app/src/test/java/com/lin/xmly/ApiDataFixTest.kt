package com.lin.xmly

import android.content.Context
import android.os.Looper
import com.lin.xmly.api.CurrentUserResult
import com.lin.xmly.api.Track
import com.lin.xmly.api.XimalayaApi
import com.lin.xmly.data.AudioQuality
import com.lin.xmly.data.CookieStore
import com.lin.xmly.data.DownloadStore
import com.lin.xmly.data.SettingsStore
import com.lin.xmly.update.TingyuUpdate
import kotlinx.coroutines.CompletableDeferred
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * 2026-12-28 基础功能修复回归：分页判据、currentUser 三态、播放地址
 * 兜底、评论 total、布尔宽容解析、Cookie normalize、DownloadStore
 * 对账/损坏隔离/并发、SettingsStore 损坏兜底、更新旧包清理。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ApiDataFixTest {

    // ---- 分页判据 ----

    @Test
    fun pageHasMoreUsesRawCountNotFiltered() {
        // 原始满页 50、过滤后只剩 47：仍有下一页
        assertTrue(XimalayaApi.pageHasMore(rawCount = 50, page = 1, pageSize = 50))
        assertFalse(XimalayaApi.pageHasMore(rawCount = 49, page = 1, pageSize = 50))
        assertFalse(XimalayaApi.pageHasMore(rawCount = 0, page = 1, pageSize = 50))
        // 服务端 hasMore 优先于满页猜测
        assertFalse(
            XimalayaApi.pageHasMore(50, 1, 50, serverHasMore = false)
        )
        assertTrue(
            XimalayaApi.pageHasMore(10, 1, 50, serverHasMore = true)
        )
        // total 判据
        assertTrue(XimalayaApi.pageHasMore(50, 1, 50, total = 120))
        assertFalse(XimalayaApi.pageHasMore(20, 3, 50, total = 120))
        assertFalse(XimalayaApi.pageHasMore(0, 1, 50, total = 120))
    }

    @Test
    fun pagingInfoReadsLenientHasMoreAndTotal() {
        val (hasMore, total) = XimalayaApi.pagingInfo(
            rawCount = 50, page = 1, pageSize = 50,
            containers = listOf(JSONObject("""{"hasMore":1,"totalCount":"120"}""")),
        )
        assertTrue(hasMore)
        assertEquals(120, total)
        val (hasMore2, total2) = XimalayaApi.pagingInfo(
            rawCount = 50, page = 1, pageSize = 50,
            containers = listOf(JSONObject("""{"hasMore":"false"}""")),
        )
        assertFalse(hasMore2)
        assertEquals(null, total2)
    }

    @Test
    fun booleanLenientParsing() {
        val o = JSONObject(
            """{"a":1,"b":0,"c":"true","d":"false","e":true,"f":"0","g":"yes","h":""}"""
        )
        assertEquals(true, XimalayaApi.optBooleanLenientOrNull(o, "a"))
        assertEquals(false, XimalayaApi.optBooleanLenientOrNull(o, "b"))
        assertEquals(true, XimalayaApi.optBooleanLenientOrNull(o, "c"))
        assertEquals(false, XimalayaApi.optBooleanLenientOrNull(o, "d"))
        assertEquals(true, XimalayaApi.optBooleanLenientOrNull(o, "e"))
        assertEquals(false, XimalayaApi.optBooleanLenientOrNull(o, "f"))
        assertEquals(true, XimalayaApi.optBooleanLenientOrNull(o, "g"))
        assertEquals(null, XimalayaApi.optBooleanLenientOrNull(o, "h"))
        assertEquals(null, XimalayaApi.optBooleanLenientOrNull(o, "missing"))
        assertTrue(XimalayaApi.optBooleanLenient(o, "missing", true))
        // is_paid 优先于 isPaid
        val paid = JSONObject("""{"is_paid":1,"isPaid":false}""")
        assertTrue(XimalayaApi.firstBooleanLenient(paid, false, "is_paid", "isPaid"))
    }

    // ---- currentUser 三态 ----

    @Test
    fun currentUserTriState() {
        val api = XimalayaApi(cookieProvider = { "1&_token=1&x" })
        assertEquals(
            CurrentUserResult.NotLoggedIn,
            api.parseCurrentUser(JSONObject("""{"ret":401,"msg":"need login"}""")),
        )
        assertEquals(
            CurrentUserResult.NotLoggedIn,
            api.parseCurrentUser(JSONObject("""{"ret":200,"isNeedLogin":1}""")),
        )
        assertEquals(
            CurrentUserResult.NotLoggedIn,
            api.parseCurrentUser(JSONObject("""{"ret":200,"data":{"isNeedLogin":"true"}}""")),
        )
        // 空 data / uid 不合法 = 异常，不是未登录
        val empty = api.parseCurrentUser(JSONObject("""{"ret":200}"""))
        assertTrue(empty is CurrentUserResult.Error && empty.malformed)
        val badUid = api.parseCurrentUser(
            JSONObject("""{"ret":200,"data":{"uid":0,"nickname":"x"}}""")
        )
        assertTrue(badUid is CurrentUserResult.Error && badUid.malformed)
        // 服务端错误 = 异常（非 malformed，旧 currentUser 会抛）
        val serverErr = api.parseCurrentUser(
            JSONObject("""{"ret":500,"msg":"繁忙"}""")
        )
        assertTrue(serverErr is CurrentUserResult.Error && !serverErr.malformed)
        // 正常 + isVip 宽容解析
        val ok = api.parseCurrentUser(
            JSONObject("""{"ret":200,"data":{"uid":42,"nickname":"听友","isVip":1}}""")
        )
        assertTrue(ok is CurrentUserResult.LoggedIn)
        assertEquals(42L, (ok as CurrentUserResult.LoggedIn).profile.uid)
        assertTrue(ok.profile.isVip)
    }

    // ---- 播放地址 ----

    @Test
    fun plainAudioUrlRelaxedButRejectsNonAudio() {
        assertTrue(XimalayaApi.isPlainAudioUrl("https://a.xmcdn.com/x.m4a?sign=1"))
        assertTrue(XimalayaApi.isPlainAudioUrl("https://cdn.example.com/a/b.ogg"))
        assertTrue(XimalayaApi.isPlainAudioUrl("https://cdn.example.com/a/b.opus?token=x"))
        // 无扩展名带签名参数的 https CDN 地址
        assertTrue(XimalayaApi.isPlainAudioUrl("https://cdn.example.com/stream/123?sign=abc"))
        assertTrue(XimalayaApi.isPlainAudioUrl("https://cdn.example.com/audio/123"))
        assertFalse(XimalayaApi.isPlainAudioUrl("https://www.ximalaya.com/sound/123"))
        assertFalse(XimalayaApi.isPlainAudioUrl("https://cdn.example.com/page.html"))
        assertFalse(XimalayaApi.isPlainAudioUrl("https://cdn.example.com/data.json?sign=abc"))
        assertFalse(XimalayaApi.isPlainAudioUrl("https://cdn.example.com/cover.jpg"))
        assertFalse(XimalayaApi.isPlainAudioUrl("not a url"))
        assertFalse(XimalayaApi.isPlainAudioUrl(""))
        assertFalse(XimalayaApi.isPlainAudioUrl(null))
        assertTrue(XimalayaApi.isPreviewUrl("https://a.xmcdn.com/x_preview_30.m4a"))
        assertFalse(XimalayaApi.isPreviewUrl("https://a.xmcdn.com/x.m4a"))
    }

    @Test
    fun qualitySortUnknownBitrateLast() {
        val types = listOf("MP3_64", "UNKNOWN", "M4A_128", "MP3_32")
        fun sorted(q: AudioQuality) =
            XimalayaApi.sortByQuality(types, q) { XimalayaApi.bitrateOf(it) }
        assertEquals(
            listOf("M4A_128", "MP3_64", "MP3_32", "UNKNOWN"),
            sorted(AudioQuality.HIGH),
        )
        // 省流量档未知码率也不能当最低档先选
        assertEquals(
            listOf("MP3_32", "MP3_64", "M4A_128", "UNKNOWN"),
            sorted(AudioQuality.DATA_SAVER),
        )
        assertEquals("UNKNOWN", sorted(AudioQuality.STANDARD).last())
        assertEquals(null, XimalayaApi.bitrateOf("M4A"))
        assertEquals(null, XimalayaApi.bitrateOf("MP3"))
        assertEquals(128, XimalayaApi.bitrateOf("M4A_128"))
        assertEquals(32, XimalayaApi.bitrateOf("MP3_32"))
    }

    @Test
    fun decryptStripsWhitespace() {
        val cipher = "_xqhQMsBNrZHoRqJvkCCjDyH9zBrEoZez4FbzUWeqlZnYRKQeYBAqN5yvaJF4nnb"
        val wrapped = "  " + cipher.chunked(16).joinToString("\n ") + "  "
        assertEquals(
            "https://a.xmcdn.com/test.m4a?sign=abc",
            XimalayaApi.decryptPlayUrl(wrapped),
        )
    }

    // ---- 评论分页 ----

    @Test
    fun commentTotalMissingUsesRawFullPage() {
        val api = XimalayaApi(cookieProvider = { null })
        // 原始满页 20 条，其中 1 条空内容被过滤：仍应有下一页
        val list = JSONArray().apply {
            for (i in 1..19) put(JSONObject("""{"id":$i,"nickname":"甲","content":"好$i"}"""))
            put(JSONObject("""{"id":99,"nickname":"空","content":"  "}"""))
        }
        val page = api.parseAlbumCommentPage(
            JSONObject().put("data", JSONObject().put("comments",
                JSONObject().put("list", list))),
            page = 1, pageSize = 20,
        )
        assertEquals(19, page.comments.size)
        assertTrue(page.hasMore)
        // 不满页 = 到底
        val short = api.parseTrackCommentPage(
            JSONObject("""{"comment":{"list":[{"id":1,"nickname":"甲","content":"好"}]}}"""),
            page = 1, pageSize = 20,
        )
        assertFalse(short.hasMore)
        // total 为字符串也能读
        val withTotal = api.parseTrackCommentPage(
            JSONObject(
                """{"comment":{"totalCount":"45","list":[{"id":1,"nickname":"甲","content":"好"}]}}"""
            ),
            page = 2, pageSize = 20,
        )
        assertTrue(withTotal.hasMore)
        assertEquals(45, withTotal.total)
    }

    // ---- Cookie ----

    @Test
    fun cookieNormalizeStripsPrefixPerLineAndDedups() {
        val raw = """
            Host: www.ximalaya.com
            Cookie: a=1; b=2
            cookie: 1&_token=123&abc; a=9
            Referer: https://www.ximalaya.com/?x=1
        """.trimIndent()
        val normalized = CookieStore.normalize(raw)
        assertEquals("a=9; b=2; 1&_token=123&abc", normalized)
        assertTrue(CookieStore.looksValid(raw))
        // 同名去重后值胜
        assertEquals("a=2", CookieStore.normalize("a=1; a=2"))
        // 空 token 不算登录态
        assertEquals("b=2", CookieStore.normalize("1&_token=; b=2"))
        assertFalse(CookieStore.looksValid("1&_token=; b=2"))
        assertFalse(CookieStore.looksValid("1&_token="))
        assertTrue(CookieStore.looksValid("uid=12345; a=1"))
    }

    // ---- SettingsStore ----

    @Test
    fun settingsStoreSurvivesTypeCorruption() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("xmly_settings", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("diagnostics_log_enabled", "yes")
            .putInt("feedback_install_id", 123)
            .putInt("feedback_draft", 7)
            .putString("feedback_saved_at", "soon")
            .putInt("audio_quality", 3)
            .commit()
        val store = SettingsStore(context)
        assertFalse(store.diagnosticsLogEnabled)
        assertEquals("", store.feedbackDraft)
        assertEquals(0L, store.feedbackSavedAtMs)
        assertEquals(AudioQuality.HIGH, store.quality)
        // install_id 类型损坏时重新生成并落盘，新实例读到同一个
        val id = store.feedbackInstallId
        assertTrue(id.isNotBlank())
        assertEquals(id, SettingsStore(context).feedbackInstallId)
        // 诊断开关 commit 后新实例可读
        store.diagnosticsLogEnabled = true
        assertTrue(SettingsStore(context).diagnosticsLogEnabled)
    }

    // ---- DownloadStore ----

    private fun downloadsDir(context: Context) =
        File(context.filesDir, "downloads").apply { mkdirs() }

    @Test
    fun downloadReconcileOnlyFirstInstance() {
        val context = RuntimeEnvironment.getApplication()
        DownloadStore.resetReconcileGateForTest()
        val first = DownloadStore(context)
        first.clearAll()
        val dir = downloadsDir(context)
        val part = File(dir, "555.1.part").apply { writeText("half") }
        val orphan = File(dir, "556.audio").apply { writeText("orphan") }
        // 后续实例只读，不删正在下载的 .part / 孤儿
        DownloadStore(context)
        assertTrue(part.exists())
        assertTrue(orphan.exists())
        // 新进程首次实例对账清理
        DownloadStore.resetReconcileGateForTest()
        DownloadStore(context)
        assertFalse(part.exists())
        assertFalse(orphan.exists())
    }

    @Test
    fun downloadMetadataCorruptQuarantinedNotWiped() {
        val context = RuntimeEnvironment.getApplication()
        val dir = downloadsDir(context)
        val audio = File(dir, "42.audio").apply { writeBytes(ByteArray(16) { 1 }) }
        val part = File(dir, "42.1.part").apply { writeText("half") }
        val prefs = context.getSharedPreferences("xmly_downloads", Context.MODE_PRIVATE)
        prefs.edit().putString("downloads_json", "{broken json").commit()
        DownloadStore.resetReconcileGateForTest()
        val store = DownloadStore(context)
        assertTrue(store.items.isEmpty())
        // 原串隔离备份、原键不被空表覆盖、文件不删
        assertEquals("{broken json", prefs.getString("downloads_json_corrupt_backup", null))
        assertEquals("{broken json", prefs.getString("downloads_json", null))
        assertTrue(audio.exists())
        assertTrue(part.exists())
        // 显式清空后 .part 一并清、元数据回空表
        store.clearAll()
        assertFalse(part.exists())
        assertEquals("[]", prefs.getString("downloads_json", null))
    }

    @Test
    fun downloadConcurrencyCappedAtTwo() {
        val context = RuntimeEnvironment.getApplication()
        DownloadStore.resetReconcileGateForTest()
        val store = DownloadStore(context)
        store.clearAll()
        val started = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()
        for (id in 1L..3L) {
            store.download(Track(id, 99, "第${id}集", 60, 0), "专辑", null) {
                started.incrementAndGet()
                gate.await()
                throw IllegalStateException("stop")
            }
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(2, started.get())
        gate.complete(Unit)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        store.clearAll()
    }

    @Test
    fun downloadCapturesQualityAtStartAndFailureClearsPart() {
        val context = RuntimeEnvironment.getApplication()
        DownloadStore.resetReconcileGateForTest()
        var quality = AudioQuality.HIGH
        val store = DownloadStore(context, qualityProvider = { quality })
        store.clearAll()
        // 本地 HTTP 服务回一小段合法音频头
        val body = "ID3".toByteArray() + ByteArray(64)
        val server = ServerSocket(0)
        val port = server.localPort
        val thread = thread {
            runCatching {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val out = socket.getOutputStream()
                    out.write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: audio/mpeg\r\n" +
                            "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n")
                            .toByteArray()
                    )
                    out.write(body)
                    out.flush()
                }
            }
        }
        store.download(Track(77, 99, "第77集", 60, 0), "专辑", null) {
            // 下载途中改档：完成时不能把文件标成新档
            quality = AudioQuality.DATA_SAVER
            "http://127.0.0.1:$port/77.mp3"
        }
        val deadline = System.currentTimeMillis() + 8_000
        while (!store.isCached(77) && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }
        thread.join(2_000)
        server.close()
        assertTrue("download should finish, error=${store.lastError}", store.isCached(77))
        assertEquals(AudioQuality.HIGH, store.cachedQuality(77))
        store.clearAll()
    }

    // ---- UpdateChecker ----

    @Test
    fun updateStaleApkCleanupAndForceParsing() {
        val files = listOf(
            File("tingyu-17.apk"), File("tingyu-18.apk"),
            File("tingyu-18.apk.part"), File("tingyu-19.apk.part"),
            File("other.apk"), File("notes.txt"),
        )
        assertEquals(
            listOf("tingyu-17.apk", "tingyu-19.apk.part"),
            TingyuUpdate.staleApkFiles(files, keepVersionCode = 18).map { it.name },
        )
        assertEquals(4, TingyuUpdate.staleApkFiles(files, keepVersionCode = null).size)
        assertTrue(TingyuUpdate.parseForce(JSONObject("""{"force":1}""")))
        assertTrue(TingyuUpdate.parseForce(JSONObject("""{"force":"true"}""")))
        assertFalse(TingyuUpdate.parseForce(JSONObject("""{"force":0}""")))
        assertFalse(TingyuUpdate.parseForce(JSONObject("""{}""")))
    }

    @Test
    fun isDownloadedNeverCrashes() {
        val context = RuntimeEnvironment.getApplication()
        val info = TingyuUpdate.Info(
            versionCode = 999, versionName = "x", apkUrl = "http://x",
            changelog = "", force = false,
            sha256 = "a".repeat(64), sizeBytes = 0,
        )
        assertFalse(TingyuUpdate.isDownloaded(context, info))
        // 目标路径是个目录（sha256 读取必抛）也不能崩
        val dirAsFile = File(File(context.cacheDir, "updates"), "tingyu-999.apk")
        dirAsFile.mkdirs()
        assertFalse(TingyuUpdate.isDownloaded(context, info))
        dirAsFile.delete()
    }
}

package com.lin.xmly

import com.lin.xmly.feedback.DiagnosticsLog
import com.lin.xmly.feedback.FeedbackClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeedbackClientTest {
    @Test
    fun payloadEscapesAndTrims() {
        val json = FeedbackClient.buildPayload(
            content = "  播放页\"上一集\"没反应\n第二行  ",
            versionName = "0.5.0",
            versionCode = 10,
            model = "Xiaomi 15 Pro",
            androidSdk = 36,
            installId = "abc-123",
        )
        val o = JSONObject(json)
        assertEquals("播放页\"上一集\"没反应\n第二行", o.getString("content"))
        assertEquals("0.5.0", o.getString("version_name"))
        assertEquals(10, o.getInt("version_code"))
        assertEquals("Xiaomi 15 Pro", o.getString("model"))
        assertEquals(36, o.getInt("android_sdk"))
        assertEquals("abc-123", o.getString("install_id"))
    }

    @Test
    fun payloadCapsLength() {
        val json = FeedbackClient.buildPayload(
            content = "x".repeat(FeedbackClient.MAX_CHARS + 500),
            versionName = "", versionCode = 0, model = "", androidSdk = 0, installId = "",
        )
        assertEquals(FeedbackClient.MAX_CHARS, JSONObject(json).getString("content").length)
    }

    @Test
    fun payloadCarriesDiagnostics() {
        val json = FeedbackClient.buildPayload(
            content = "下一集没反应",
            versionName = "0.5.0", versionCode = 10, model = "Xiaomi 15 Pro",
            androidSdk = 36, installId = "abc",
            steps = "1. 打开播放页 2. 点下一集",
            page = "播放页",
            diagnostics = JSONObject().put("network", JSONObject().put("type", "wifi")),
            log = "12-26 12:00 [播放] 失败",
            screenshotBase64 = "aGVsbG8=",
        )
        val o = JSONObject(json)
        assertEquals("播放页", o.getString("page"))
        assertEquals("1. 打开播放页 2. 点下一集", o.getString("steps"))
        assertEquals("wifi", o.getJSONObject("diagnostics")
            .getJSONObject("network").getString("type"))
        assertEquals("12-26 12:00 [播放] 失败", o.getString("log"))
        assertEquals("aGVsbG8=", o.getString("screenshot_base64"))
    }

    @Test
    fun sanitizeRedactsSecrets() {
        val out = DiagnosticsLog.sanitize(
            "Cookie=abc123 token: xyz https://a.b/c?sign=secret " +
                "key=abcdefghijklmnopqrstuvwxyz0123456789ABCD")
        assert(!out.contains("abc123")) { out }
        assert(!out.contains("sign=secret")) { out }
        assert(!out.contains("abcdefghijklmnopqrstuvwxyz0123456789ABCD")) { out }
    }

    @Test
    fun parseMyFeedbackAndLabels() {
        val items = FeedbackClient.parseMyFeedback(
            """{"ok":true,"items":[
              {"id":7,"summary":"播放卡顿","status":"processing","created_at":1798264800.5,"status_updated_at":1798264900.5},
              {"id":6,"summary":"闪退","status":"fixed","created_at":1798264700,"status_updated_at":1798264750},
              {"id":0,"summary":"坏行","status":"pending","created_at":1,"status_updated_at":1}
            ]}""")
        assertEquals(2, items!!.size)
        assertEquals(7L, items[0].id)
        assertEquals("processing", items[0].status)
        assertEquals(1798264800L, items[0].createdAtSec)
        assertEquals("待处理", FeedbackClient.statusLabel("pending"))
        assertEquals("处理中", FeedbackClient.statusLabel("processing"))
        assertEquals("处理中", FeedbackClient.statusLabel("in_progress"))
        assertEquals("已修复", FeedbackClient.statusLabel("fixed"))
        assertEquals("已拒绝", FeedbackClient.statusLabel("rejected"))
        assertEquals("待处理", FeedbackClient.statusLabel("bogus"))
        assertEquals(0, FeedbackClient.parseMyFeedback(
            """{"ok":true,"items":[]}""")!!.size)
        assertNull(FeedbackClient.parseMyFeedback("""{"ok":false,"items":[]}"""))
        assertNull(FeedbackClient.parseMyFeedback("not json"))
    }

    @Test
    fun parseId() {
        assertEquals(42L, FeedbackClient.parseFeedbackId("""{"ok":true,"id":42}"""))
        assertNull(FeedbackClient.parseFeedbackId("""{"ok":false,"id":42}"""))
        assertNull(FeedbackClient.parseFeedbackId("""{"ok":true}"""))
        assertNull(FeedbackClient.parseFeedbackId("not json"))
    }
}

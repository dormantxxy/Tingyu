package com.lin.xmly

import android.content.Context
import com.lin.xmly.api.Track
import com.lin.xmly.api.XimalayaApi
import com.lin.xmly.data.CookieStore
import com.lin.xmly.data.PendingCloudProgress
import com.lin.xmly.data.ProgressSyncStore
import com.lin.xmly.data.ProgressWritebackManager
import com.lin.xmly.data.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 2026-12-28 进度回写（默认开）+ 官方领时长入口回归：
 * 开关默认开且关时不入队；队列同集只留最新、成功才删、失败退避、
 * 接口不支持冷却；历史签名 ASCII 小写；上下文从 Cookie 解析。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProgressSyncTest {

    private fun track(id: Long) = Track(id, 99, "第${id}集", 1200, 0)

    @Before
    fun clear() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("xmly_settings", Context.MODE_PRIVATE)
            .edit().clear().commit()
        app.getSharedPreferences("xmly_account", Context.MODE_PRIVATE)
            .edit().clear().commit()
        ProgressSyncStore(app).clear()
    }

    @Test
    fun writebackSwitchDefaultsOnAndOffDoesNotEnqueue() {
        val app = RuntimeEnvironment.getApplication()
        val settings = SettingsStore(app)
        assertTrue(settings.cloudProgressWritebackEnabled)
        settings.cloudProgressWritebackEnabled = false

        val cookies = CookieStore(app)
        cookies.cookie = "1&_token=12345&abcdef; 1&_device=android&dev-1&3.4.10"
        val manager = ProgressWritebackManager(
            context = app,
            apiProvider = { XimalayaApi(cookieProvider = { cookies.cookie }) },
            settingsStore = settings,
            cookieStore = cookies,
        )
        manager.onFlush(track(7), "专辑", null, 600_000)
        assertEquals(0, ProgressSyncStore(app).pending().size)

        // 打开但未登录同样不入队
        settings.cloudProgressWritebackEnabled = true
        cookies.clear()
        manager.onFlush(track(7), "专辑", null, 600_000)
        assertEquals(0, ProgressSyncStore(app).pending().size)
    }

    @Test
    fun shouldEnqueueGate() {
        assertTrue(ProgressSyncStore.shouldEnqueue(true, true, 7, 0))
        assertFalse(ProgressSyncStore.shouldEnqueue(false, true, 7, 1000))
        assertFalse(ProgressSyncStore.shouldEnqueue(true, false, 7, 1000))
        assertFalse(ProgressSyncStore.shouldEnqueue(true, true, 0, 1000))
        assertFalse(ProgressSyncStore.shouldEnqueue(true, true, 7, -1))
    }

    @Test
    fun pendingKeepsLatestPerTrackAndCaps() {
        val app = RuntimeEnvironment.getApplication()
        val store = ProgressSyncStore(app)
        store.enqueue(track(7), "专辑", null, 100_000, nowMs = 1_000)
        store.enqueue(track(7), "专辑", null, 200_000, nowMs = 2_000)
        store.enqueue(track(8), "专辑", null, 50_000, nowMs = 3_000)
        val pending = store.pending()
        assertEquals(2, pending.size)
        assertEquals(200_000L, pending.first { it.trackId == 7L }.positionMs)

        for (id in 100L..160L) {
            store.enqueue(track(id), "专辑", null, 1_000, nowMs = id)
        }
        assertTrue(store.pending().size <= ProgressSyncStore.MAX_PENDING)
    }

    @Test
    fun successDeletesOnlyReportedVersion() {
        val app = RuntimeEnvironment.getApplication()
        val store = ProgressSyncStore(app)
        store.enqueue(track(7), "专辑", null, 100_000, nowMs = 1_000)
        val reported = store.pending().single()
        // 上报期间用户又听了新位置：成功只能删旧版本，新位置保留。
        store.enqueue(track(7), "专辑", null, 300_000, nowMs = 2_000)
        store.markSuccess(reported, nowMs = 3_000)
        val pending = store.pending()
        assertEquals(1, pending.size)
        assertEquals(300_000L, pending.single().positionMs)
        assertEquals(3_000L, store.status().lastSuccessAtMs)
    }

    @Test
    fun failureBacksOffAndUnsupportedCoolsDown() {
        val app = RuntimeEnvironment.getApplication()
        val store = ProgressSyncStore(app)
        store.enqueue(track(7), "专辑", null, 100_000, nowMs = 1_000)
        val item = store.pending().single()
        store.markFailure(item, "网络超时", unsupported = false, nowMs = 10_000)
        assertNull(store.nextDue(nowMs = 10_000))
        assertNotNull(store.nextDue(nowMs = 10_000 + 30_000))
        assertEquals("网络超时", store.status().lastError)

        val retry = store.pending().single()
        store.markFailure(retry, "接口已变更", unsupported = true, nowMs = 50_000)
        assertNull(store.nextDue(nowMs = 50_000 + 60_000))
        store.clearUnsupportedCooldown()
        assertNotNull(store.nextDue(nowMs = System.currentTimeMillis() + 1_000))

        assertEquals(30_000L, ProgressSyncStore.retryDelayMs(1))
        assertEquals(60_000L, ProgressSyncStore.retryDelayMs(2))
        assertEquals(30 * 60 * 1000L, ProgressSyncStore.retryDelayMs(99))
    }

    @Test
    fun historyContextParsesCookieAndFallbackDevice() {
        val api = XimalayaApi(cookieProvider = { null })
        val ctx = api.historyContext(
            "1&_token=12345&AbC_def-1; 1&_device=android&dev-9&3.4.10; channel=and-f5",
            fallbackDeviceId = "fallback-1",
        )
        assertNotNull(ctx)
        assertEquals("12345", ctx!!["uid"])
        assertEquals("AbC_def-1", ctx["token"])
        assertEquals("dev-9", ctx["deviceId"])
        assertEquals("com.ximalaya.ting.lite", ctx["impl"])

        val fallback = api.historyContext(
            "1&_token=12345&AbC_def-1",
            fallbackDeviceId = "fallback-1",
        )
        assertEquals("fallback-1", fallback!!["deviceId"])

        assertNull(api.historyContext("uid=12345", "fallback-1"))
        assertNull(api.historyContext("1&_token=12345&abc", "bad device!"))
    }

    @Test
    fun historySignatureIsAsciiLowerMd5() {
        val api = XimalayaApi(cookieProvider = { null })
        val upper = api.historySignature(mapOf("mergeRecords" to "ABC", "uid" to "12345"))
        val lower = api.historySignature(mapOf("mergeRecords" to "abc", "uid" to "12345"))
        assertEquals(lower, upper)
        assertTrue(upper.matches(Regex("[0-9a-f]{32}")))
        // 参数顺序不影响签名（按 key 排序）
        val reordered = api.historySignature(mapOf("uid" to "12345", "mergeRecords" to "abc"))
        assertEquals(lower, reordered)
    }

    @Test
    fun pendingRoundTripsThroughStore() {
        val app = RuntimeEnvironment.getApplication()
        val store = ProgressSyncStore(app)
        val item = PendingCloudProgress(
            trackId = 7, albumId = 99, title = "第7集", albumTitle = "专辑",
            coverUrl = "https://example.com/c.jpg", durationSec = 1200,
            positionMs = 600_000, updatedAtMs = 123_456,
        )
        store.enqueue(item.toTrack(), item.albumTitle, item.coverUrl, item.positionMs, item.updatedAtMs)
        val loaded = ProgressSyncStore(app).pending().single()
        assertEquals(7L, loaded.trackId)
        assertEquals(99L, loaded.albumId)
        assertEquals(600_000L, loaded.positionMs)
        assertEquals("https://example.com/c.jpg", loaded.coverUrl)
    }
}

package com.lin.xmly

import android.os.Looper
import com.lin.xmly.api.CloudHistoryItem
import com.lin.xmly.api.Track
import com.lin.xmly.api.XimalayaApi
import com.lin.xmly.data.HistoryStore
import com.lin.xmly.data.PlaybackPrefs
import com.lin.xmly.data.QueueKind
import com.lin.xmly.data.QueueSnapshot
import com.lin.xmly.data.QueueStore
import com.lin.xmly.data.nextPageForWindowEnd
import com.lin.xmly.player.PlayerController
import com.lin.xmly.player.accumulateDelta
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * 2026-12-28 lin 反馈回归：「播放记录有时候没法延续上次播放、
 * 有些书无法下一曲」。
 * 根源一：专辑曲目接口服务端每页只回 30 集，旧版按 100 集判分页。
 * 根源二：队列只在 UI 内存，进程被杀后无恢复、后台播完不接下一集。
 * 根源三：云端/本机断点取较远者，倒回去重听续不回新位置。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ResumeNextRegressionTest {
    private fun track(id: Long) = Track(id, 99, "第${id}集", 1200, 0)

    @After
    fun clearStoresAfter() = clearStores()

    @Before
    fun clearStores() {
        val app = RuntimeEnvironment.getApplication()
        QueueStore(app).clear()
        HistoryStore(app).clear()
        HistoryStore(app).clearCloudHistory()
        PlaybackPrefs.saveSpeed(app, 1.0f)
        PlaybackPrefs.saveSleepEndsAtMs(app, 0L)
    }

    @Test
    fun albumTrackPageSizeMatchesServerCap() {
        // 2026-12-28 实测 size=100 只回 30 集、data.pageSize=30。
        assertEquals(30, XimalayaApi.ALBUM_TRACK_PAGE_SIZE)
    }

    @Test
    fun queueSnapshotRestoresAfterProcessDeath() {
        val app = RuntimeEnvironment.getApplication()
        val first = PlayerController(app, connectService = false).apply {
            resolveUrl = { "https://example.com/${it.id}.m4a" }
        }
        first.playQueue(
            (28L..32L).map { track(it) }, 2, "长篇专辑", null,
            hasMore = true, albumId = 99, nextPage = 2,
        )
        first.release()

        // 新进程：迷你播放器应恢复当前集与队列（暂停态），不是空白。
        val restored = PlayerController(app, connectService = false)
        assertEquals(30L, restored.currentTrack?.id)
        assertEquals(5, restored.queueSize)
        assertTrue(restored.hasPrev)
        assertTrue(restored.hasNext)
        restored.resumePositionFor = { 600_000L }
        restored.applyRestoredBreakpoint()
        assertEquals(600_000L, restored.positionMs)
        assertEquals(30L, restored.consumeRestoredTrack()?.id)
        assertNull(restored.consumeRestoredTrack())
        restored.release()
    }

    @Test
    fun queueStoreWindowKeepsCurrentAndHasMore() {
        val app = RuntimeEnvironment.getApplication()
        val store = QueueStore(app)
        store.save(
            QueueSnapshot(
                tracks = (1L..1000L).map { track(it) }, index = 500,
                albumId = 99, albumTitle = "长篇", coverUrl = null,
                hasMore = false, nextPage = 18,
            )
        )
        val loaded = store.load()
        assertNotNull(loaded)
        assertEquals(501L, loaded!!.current?.id)
        // 窗口外还有集：hasMore 必须为真，下一曲才能继续接分页。
        assertTrue(loaded.hasMore)
        assertTrue(loaded.truncatedBefore)
    }

    @Test
    fun cloudMergeUsesNewerSideNotFartherPosition() {
        val app = RuntimeEnvironment.getApplication()
        val store = HistoryStore(app)
        // 本机先听到 20 分钟（updatedAt 旧），官方 App 后来倒回
        // 5 分钟重听（startedAt 新）：合并后应续 5 分钟处。
        store.record(track(7), "专辑", null, positionMs = 1_200_000)
        // 把本机记录时间改旧：直接再合并一条更新的云端记录验证取舍
        store.mergeCloud(
            listOf(
                CloudHistoryItem(
                    track = track(7), albumTitle = "专辑", coverUrl = null,
                    breakSecond = 300,
                    startedAtMs = System.currentTimeMillis() + 60_000,
                    group = "今天",
                )
            )
        )
        assertEquals(300_000L, store.positionFor(7))

        // 反过来：本机记录更新时云端旧断点不能把进度倒退。
        store.upsertPosition(track(7), "专辑", null, 900_000)
        store.mergeCloud(
            listOf(
                CloudHistoryItem(
                    track = track(7), albumTitle = "专辑", coverUrl = null,
                    breakSecond = 300, startedAtMs = 1_000, group = "更早",
                )
            )
        )
        assertEquals(900_000L, store.positionFor(7))

        // 云端同一会话（startedAt 不变）breakSecond 推进后要跟上：
        // 上次合并的副本不能把旧位置守住。
        val started = System.currentTimeMillis() + 120_000
        store.mergeCloud(listOf(CloudHistoryItem(
            track = track(8), albumTitle = "专辑", coverUrl = null,
            breakSecond = 300, startedAtMs = started, group = "今天")))
        store.mergeCloud(listOf(CloudHistoryItem(
            track = track(8), albumTitle = "专辑", coverUrl = null,
            breakSecond = 900, startedAtMs = started, group = "今天")))
        assertEquals(900_000L, store.positionFor(8))
    }

    @Test
    fun upsertPositionCreatesMissingHistoryRecord() {
        val app = RuntimeEnvironment.getApplication()
        val store = HistoryStore(app)
        // 解析期间 flush 时记录还没建，断点不能丢。
        store.upsertPosition(track(9), "专辑", null, 456_000)
        assertEquals(456_000L, store.positionFor(9))
    }

    @Test
    fun autoAdvanceSkipsPaidEpisode() {
        val app = RuntimeEnvironment.getApplication()
        val player = PlayerController(app, connectService = false).apply {
            resolveUrl = { t ->
                if (t.id == 2L) throw IllegalStateException("这一集只能试听，当前账号未购买")
                "https://example.com/${t.id}.m4a"
            }
        }
        player.playQueue(listOf(track(1), track(2), track(3)), 0, "专辑", null)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        player.playNext(autoAdvance = true)
        // 解析失败在协程里跳集，推进主 looper 直到落到第 3 集。
        repeat(20) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (player.currentTrack?.id == 3L) return@repeat
            Thread.sleep(10)
        }
        assertEquals(3L, player.currentTrack?.id)
        player.release()
    }

    @Test
    fun manualNextDoesNotSkipPaidEpisode() {
        val app = RuntimeEnvironment.getApplication()
        val player = PlayerController(app, connectService = false).apply {
            resolveUrl = { t ->
                if (t.id == 2L) throw IllegalStateException("这一集只能试听，当前账号未购买")
                "https://example.com/${t.id}.m4a"
            }
        }
        player.playQueue(listOf(track(1), track(2), track(3)), 0, "专辑", null)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        player.playNext()
        repeat(10) { Shadows.shadowOf(Looper.getMainLooper()).idle() }
        // 手动点播停在这一集并报错，让用户知道为什么播不了。
        assertEquals(2L, player.currentTrack?.id)
        assertNotNull(player.errorMessage)
        player.release()
    }

    // ---- 2026-12-28 播放基础功能修复回归 ----

    @Test
    fun queueKindInferAndLegacySnapshotCompat() {
        assertEquals(QueueKind.ALBUM, QueueKind.infer(99, 1))
        assertEquals(QueueKind.PLAYLIST, QueueKind.infer(0, 5))
        assertEquals(QueueKind.SINGLE, QueueKind.infer(0, 1))
        // 旧快照 JSON 没有 queueKind/playlistId 字段：按 albumId 推断。
        val app = RuntimeEnvironment.getApplication()
        fun writeLegacy(albumId: Long, count: Int) {
            val arr = JSONArray()
            for (i in 1..count) {
                arr.put(JSONObject().put("id", i.toLong())
                    .put("albumId", albumId).put("title", "第${i}集")
                    .put("durationSec", 1200))
            }
            val obj = JSONObject().put("tracks", arr).put("index", 0)
                .put("albumId", albumId).put("albumTitle", "旧")
                .put("hasMore", false).put("nextPage", 2)
            app.getSharedPreferences("xmly_queue", 0).edit()
                .putString("queue_snapshot_json", obj.toString()).commit()
        }
        writeLegacy(99, 3)
        assertEquals(QueueKind.ALBUM, QueueStore(app).load()?.queueKind)
        writeLegacy(0, 3)
        val playlistSnap = QueueStore(app).load()
        assertEquals(QueueKind.PLAYLIST, playlistSnap?.queueKind)
        assertEquals(0L, playlistSnap?.playlistId)
    }

    @Test
    fun playlistSnapshotNotTruncatedAndRestoresKind() {
        val app = RuntimeEnvironment.getApplication()
        val store = QueueStore(app)
        // 400 集播放列表超过专辑窗口上限 300：整表存，不截断丢集。
        store.save(
            QueueSnapshot(
                tracks = (1L..400L).map { track(it) }, index = 350,
                albumId = 0, albumTitle = "我的列表", coverUrl = null,
                hasMore = false, nextPage = 1,
                queueKind = QueueKind.PLAYLIST, playlistId = 42,
            ),
            durable = true,
        )
        val loaded = store.load()
        assertEquals(400, loaded?.tracks?.size)
        assertEquals(351L, loaded?.current?.id)
        assertEquals(QueueKind.PLAYLIST, loaded?.queueKind)
        assertEquals(42L, loaded?.playlistId)
        assertFalse(loaded!!.hasMore)

        // 恢复后不触发补专辑队列：consumeRestoredTrack 返回 null，
        // 上层可读 restoredQueueKind/restoredPlaylistId。
        val restored = PlayerController(app, connectService = false)
        assertEquals(QueueKind.PLAYLIST, restored.restoredQueueKind)
        assertEquals(42L, restored.restoredPlaylistId)
        assertEquals(400, restored.queueSize)
        assertNull(restored.consumeRestoredTrack())
        restored.release()
    }

    @Test
    fun windowTruncationNextPageMatchesWindowEnd() {
        // 窗口末尾绝对集数 -> 下一页：591 集落在第 20 页中间，
        // 必须重拉第 20 页接回 592..600，不能直接拉第 21 页跳集。
        assertEquals(20, nextPageForWindowEnd(591))
        assertEquals(21, nextPageForWindowEnd(600))
        assertEquals(1, nextPageForWindowEnd(0))
        assertEquals(2, nextPageForWindowEnd(30))

        val app = RuntimeEnvironment.getApplication()
        val store = QueueStore(app)
        store.save(
            QueueSnapshot(
                tracks = (1L..1000L).map { track(it) }, index = 500,
                albumId = 99, albumTitle = "长篇", coverUrl = null,
                hasMore = false, nextPage = 34,
            ),
            durable = true,
        )
        val loaded = store.load()!!
        assertEquals(501L, loaded.current?.id)
        assertEquals(470, loaded.queueStartAbsIndex)
        // 窗口 [470, 591)，nextPage 对齐窗口末尾而不是原队列末尾。
        assertEquals(20, loaded.nextPage)
        assertTrue(loaded.hasMore)
        // 服务补第 20 页（571..600）distinct 合并后集数连续不跳。
        val merged = (loaded.tracks + (571L..600L).map { track(it) })
            .distinctBy { it.id }
        assertEquals((471L..600L).toList(), merged.map { it.id })
    }

    @Test
    fun autoSkipAtQueueEndLoadsNextPageAndContinues() {
        val app = RuntimeEnvironment.getApplication()
        val player = PlayerController(app, connectService = false).apply {
            resolveUrl = { t ->
                if (t.id == 2L || t.id == 3L) {
                    throw IllegalStateException("这一集只能试听，当前账号未购买")
                }
                "https://example.com/${t.id}.m4a"
            }
        }
        // 队列末尾是付费集且还有下一页：转待执行切集，不停在付费集。
        player.playQueue(
            listOf(track(1), track(2)), 0, "专辑", null,
            hasMore = true, albumId = 99, nextPage = 2,
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        player.playNext(autoAdvance = true)
        repeat(20) { Shadows.shadowOf(Looper.getMainLooper()).idle() }
        assertEquals(2L, player.currentTrack?.id)
        // 下一页回来首集仍是付费集：带额度继续跳到第 4 集。
        player.appendQueue(listOf(track(3), track(4)), hasMore = false, nextPage = 3)
        repeat(20) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (player.currentTrack?.id == 4L) return@repeat
            Thread.sleep(10)
        }
        assertEquals(4L, player.currentTrack?.id)
        player.release()
    }

    @Test
    fun autoSkipCapFiveAcrossPageBoundary() {
        val app = RuntimeEnvironment.getApplication()
        val player = PlayerController(app, connectService = false).apply {
            resolveUrl = { t ->
                if (t.id in 2L..8L) {
                    throw IllegalStateException("这一集只能试听，当前账号未购买")
                }
                "https://example.com/${t.id}.m4a"
            }
        }
        player.playQueue(
            listOf(track(1), track(2)), 0, "专辑", null,
            hasMore = true, albumId = 99, nextPage = 2,
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        player.playNext(autoAdvance = true)
        repeat(20) { Shadows.shadowOf(Looper.getMainLooper()).idle() }
        player.appendQueue(
            (3L..9L).map { track(it) }, hasMore = false, nextPage = 3,
        )
        // 最多跳 5 集：2->3->4->5->6->7 后额度用完停在 7 报错，
        // 不能一路跳到 9。
        repeat(30) { Shadows.shadowOf(Looper.getMainLooper()).idle() }
        assertEquals(7L, player.currentTrack?.id)
        assertNotNull(player.errorMessage)
        player.release()
    }

    @Test
    fun recordCloudOverwritesByTimeNotMax() {
        val app = RuntimeEnvironment.getApplication()
        val store = HistoryStore(app)
        store.record(track(7), "专辑", null, positionMs = 1_200_000)
        // 云端断点更靠前（倒回去重听）：覆盖，不取较远者。
        store.recordCloud(track(7), "专辑", null, 300_000)
        assertEquals(300_000L, store.positionFor(7))
        // 给了云端时间且本机更新：保留本机。
        store.upsertPosition(track(7), "专辑", null, 900_000)
        store.recordCloud(
            track(7), "专辑", null, 300_000,
            startedAtMs = System.currentTimeMillis() - 60_000,
        )
        assertEquals(900_000L, store.positionFor(7))
        // 云端时间更新：覆盖本机，哪怕位置更靠前。
        store.recordCloud(
            track(7), "专辑", null, 240_000,
            startedAtMs = System.currentTimeMillis() + 60_000,
        )
        assertEquals(240_000L, store.positionFor(7))
    }

    @Test
    fun recordWithoutTouchKeepsUpdatedAtAndOrder() {
        val app = RuntimeEnvironment.getApplication()
        val store = HistoryStore(app)
        store.record(track(1), "专辑", null, positionMs = 100_000)
        Thread.sleep(5)
        store.record(track(2), "专辑", null, positionMs = 100_000)
        val before = store.list().first { it.track.id == 1L }.updatedAtMs
        // 未起播补记不刷 updatedAt、不挪到最前。
        store.record(track(1), "专辑", null, touchUpdatedAt = false)
        val items = store.list()
        assertEquals(2L, items.first().track.id)
        assertEquals(before, items.first { it.track.id == 1L }.updatedAtMs)
    }

    @Test
    fun speedAndSleepTimerPersistAcrossControllers() {
        val app = RuntimeEnvironment.getApplication()
        val first = PlayerController(app, connectService = false)
        first.cycleSpeed()
        assertEquals(1.25f, first.speed)
        first.cycleSleepTimer()
        assertEquals(15, first.sleepTimerMinutes)
        val deadline = PlaybackPrefs.loadSleepEndsAtMs(app)
        assertTrue(deadline > System.currentTimeMillis())
        first.release()

        // 冷启动恢复倍速与睡眠倒计时。
        val restored = PlayerController(app, connectService = false)
        assertEquals(1.25f, restored.speed)
        assertTrue(restored.sleepRemainingMs in 1..15 * 60_000L)
        restored.release()

        // 过期截止时间恢复时清掉，不误暂停。
        PlaybackPrefs.saveSleepEndsAtMs(app, System.currentTimeMillis() - 1_000)
        val expired = PlayerController(app, connectService = false)
        assertEquals(0L, expired.sleepRemainingMs)
        assertEquals(0L, PlaybackPrefs.loadSleepEndsAtMs(app))
        expired.release()
        assertTrue(PlaybackPrefs.sleepExpired(100, 100))
        assertFalse(PlaybackPrefs.sleepExpired(0, 100))
        assertEquals(1.0f, PlaybackPrefs.normalizeSpeed(3.7f))
    }

    @Test
    fun perTrackBlockClassification() {
        assertTrue(PlayerController.isPerTrackBlock("这一集只能试听，当前账号未购买"))
        assertTrue(PlayerController.isPerTrackBlock("这个内容在当前地区暂时不能播放"))
        assertTrue(PlayerController.isPerTrackBlock("这一集需要登录后播放"))
        assertTrue(PlayerController.isPerTrackBlock("这个内容已下架"))
        // 全局问题不跳集。
        assertFalse(PlayerController.isPerTrackBlock("登录已失效。去「我的」重新扫码登录"))
        assertFalse(PlayerController.isPerTrackBlock("网络连接失败"))
        assertFalse(PlayerController.isPerTrackBlock("平台接口繁忙，稍后再试"))
        // 流过期分类。
        assertTrue(PlayerController.isStreamExpiredError(
            androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 403))
        assertTrue(PlayerController.isStreamExpiredError(0, 404))
        assertFalse(PlayerController.isStreamExpiredError(
            androidx.media3.common.PlaybackException
                .ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, null))
    }

    @Test
    fun serviceDeltaAccumulates() {
        assertEquals(3, accumulateDelta(2, 1))
        assertEquals(0, accumulateDelta(1, -1))
        assertEquals(20, accumulateDelta(20, 1))
        assertEquals(-20, accumulateDelta(-20, -1))
    }

    @Test
    fun explicitQueueKindSetterPersists() {
        val app = RuntimeEnvironment.getApplication()
        val player = PlayerController(app, connectService = false).apply {
            resolveUrl = { "https://example.com/${it.id}.m4a" }
        }
        // 单集播放列表启发式会推断 SINGLE，显式 setter 纠正并落盘。
        player.playQueue(listOf(track(5)), 0, "列表", null, albumId = 0)
        assertEquals(QueueKind.SINGLE, player.queueKind)
        player.setQueueKind(QueueKind.PLAYLIST, playlistId = 7)
        val loaded = QueueStore(app).load()
        assertEquals(QueueKind.PLAYLIST, loaded?.queueKind)
        assertEquals(7L, loaded?.playlistId)
        player.release()
    }
}

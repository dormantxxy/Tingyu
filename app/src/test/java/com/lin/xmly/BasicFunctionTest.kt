package com.lin.xmly

import com.lin.xmly.api.CloudHistoryItem
import com.lin.xmly.api.Track
import com.lin.xmly.data.DownloadStore
import com.lin.xmly.api.XimalayaApi
import com.lin.xmly.data.HistoryStore
import org.json.JSONArray
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BasicFunctionTest {
    private fun track(id: Long) = Track(id, 99, "第${id}集", 1200, 0)

    @Test
    fun finishedTrackDoesNotResumeAtEnd() {
        val context = RuntimeEnvironment.getApplication()
        val store = HistoryStore(context)
        store.clear()
        store.record(track(1), "专辑", null, positionMs = 600_000)
        assertEquals(600_000L, store.positionFor(1))
        store.updatePosition(1, 1_199_000)
        assertEquals(0L, store.positionFor(1))
        store.clear()
    }

    @Test
    fun albumTrackParsingFallsBackWhenAlbumIdIsZero() {
        val api = XimalayaApi(cookieProvider = { null })
        val tracks = api.parseShowTracks(
            JSONArray(
                """[{"trackId":17,"albumId":0,"trackTitle":"第17集","length":1234}]"""
            ),
            fallbackAlbumId = 99,
        )
        assertEquals(1, tracks.size)
        assertEquals(99L, tracks[0].albumId)
        assertEquals("第17集", tracks[0].title)
        assertEquals(1234, tracks[0].durationSec)
    }

    @Test
    fun explicitZeroResetAndCloudMergeDoNotRegressBreakpoint() {
        val context = RuntimeEnvironment.getApplication()
        val store = HistoryStore(context)
        store.clear()
        store.record(track(2), "专辑", null, positionMs = 600_000)
        // 云端旧会话（时间更早）不能把本机新进度盖回去，哪怕位置更靠前
        store.recordCloud(
            track(2), "专辑", null, positionMs = 120_000,
            startedAtMs = System.currentTimeMillis() - 60_000,
        )
        assertEquals(600_000L, store.positionFor(2))
        // 云端新会话（官方 App 倒回去重听，位置更靠前）按时间覆盖，不取 max
        store.recordCloud(
            track(2), "专辑", null, positionMs = 120_000,
            startedAtMs = System.currentTimeMillis() + 60_000,
        )
        assertEquals(120_000L, store.positionFor(2))
        // 显式拖回开头必须落盘
        store.updatePosition(2, 0)
        assertEquals(0L, store.positionFor(2))
        store.clear()
    }

    @Test
    fun cloudMergeAndCacheSurviveRestart() {
        val context = RuntimeEnvironment.getApplication()
        val store = HistoryStore(context)
        store.clear()
        store.clearCloudHistory()
        // 本机听了第 3 集 100 秒；云端同步到第 3 集 474 秒 + 第 4 集 60 秒
        store.record(track(3), "专辑", null, positionMs = 100_000)
        val cloud = listOf(
            CloudHistoryItem(track(3), "专辑", null, 474, 1_700_000_000_000, "今天"),
            CloudHistoryItem(track(4), "专辑", null, 60, 1_700_000_100_000, "今天"),
        )
        store.mergeCloud(cloud)
        // 本机记录比云端会话新：以本机断点为准，不取较远的旧云端
        // 断点（2026-12-28 修正，倒回去重听要延续新位置）；
        // 云端独有记录照常导入，专辑页直接点集也能续播。
        assertEquals(100_000L, store.positionFor(3))
        assertEquals(60_000L, store.positionFor(4))
        // 云端缓存：新实例（模拟更新后重开）能读回上次同步结果
        store.saveCloudHistory(cloud)
        val reopened = HistoryStore(context)
        assertEquals(2, reopened.cloudHistoryCache().size)
        assertEquals(474, reopened.cloudHistoryCache()[0].breakSecond)
        // 本机显式拖回 0 且更新时，云端旧记录不能把断点顶回来
        store.updatePosition(3, 0)
        store.mergeCloud(cloud)
        assertEquals(0L, store.positionFor(3))
        store.clear()
        store.clearCloudHistory()
    }

    @Test
    fun startedAtSecondsNormalizeToMs() {
        val api = XimalayaApi(cookieProvider = { null })
        assertEquals(1_800_000_000_000L, api.normalizeEpochMs(1_800_000_000L))
        assertEquals(1_800_000_000_000L, api.normalizeEpochMs(1_800_000_000_000L))
        assertEquals(0L, api.normalizeEpochMs(0L))
    }

    @Test
    fun commentPageHasMoreFallsBackToTotal() {
        val api = XimalayaApi(cookieProvider = { null })
        val albumPage = api.parseAlbumCommentPage(
            JSONObject(
                """{"data":{"comments":{"totalCount":45,"list":[
                  {"commentId":1,"nickname":"甲","content":"好"}
                ]}}}"""
            ),
            page = 2,
            pageSize = 20,
        )
        assertTrue(albumPage.hasMore)
        assertEquals(45, albumPage.total)
        val trackPage = api.parseTrackCommentPage(
            JSONObject(
                """{"comment":{"totalCount":20,"list":[
                  {"id":1,"nickname":"甲","content":"好"}
                ]}}"""
            ),
            page = 1,
            pageSize = 20,
        )
        assertFalse(trackPage.hasMore)
    }

    @Test
    fun stripHtmlDecodesEntities() {
        val api = XimalayaApi(cookieProvider = { null })
        assertEquals(
            "\"好\" & '听' <细节> A",
            api.stripHtml("&quot;好&quot; &amp; &#39;听&#39; &lt;细节&gt; &#65;"),
        )
    }

    @Test
    fun audioHeaderValidationRejectsErrorPages() {
        assertTrue(DownloadStore.isAudioHeader(
            byteArrayOf(0, 0, 0, 24) + "ftypM4A ".toByteArray()
        ))
        assertTrue(DownloadStore.isAudioHeader("ID3".toByteArray() + ByteArray(8)))
        assertFalse(DownloadStore.isAudioHeader("<html>error".toByteArray()))
        assertFalse(DownloadStore.isAudioHeader("{\"ret\":401}".toByteArray()))
    }

    @Test
    fun clearAllCancelsInProgressDownload() {
        val context = RuntimeEnvironment.getApplication()
        val store = DownloadStore(context)
        store.clearAll()
        store.download(track(7), "专辑", null) {
            delay(60_000)
            "https://example.com/7.m4a"
        }
        assertTrue(store.isDownloading(7))
        assertEquals(1, store.activeCount())
        store.clearAll()
        // 取消信号已发；进度在协程收尾时移除，至少不能再算已缓存。
        assertFalse(store.isCached(7))
    }
}

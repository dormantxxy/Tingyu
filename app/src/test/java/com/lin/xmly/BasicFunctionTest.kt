package com.lin.xmly

import com.lin.xmly.api.CloudHistoryItem
import com.lin.xmly.api.Track
import com.lin.xmly.data.DownloadStore
import com.lin.xmly.api.XimalayaApi
import com.lin.xmly.data.HistoryStore
import com.lin.xmly.data.SettingsStore
import com.lin.xmly.ui.albumHeaderCollapse
import com.lin.xmly.ui.vipRemainingText
import com.lin.xmly.data.AudioEffectPreset
import com.lin.xmly.player.applySkipIntro
import com.lin.xmly.player.eqGainMb
import com.lin.xmly.player.shouldSkipOutro
import com.lin.xmly.player.bassBoostStrength
import com.lin.xmly.player.loudnessGainMb
import com.lin.xmly.player.parseSkipSeconds
import com.lin.xmly.player.rampValue
import com.lin.xmly.player.virtualizerStrength
import org.junit.Assert.assertNull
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
    fun vipRemainingTextHandlesSecondsMillisAndUnknown() {
        val now = 1_767_000_000_000L // 固定时刻，避免日期随运行日漂移
        val day = 24L * 3600 * 1000
        // 毫秒到期时间：剩余整天数 + 到期日
        assertTrue(vipRemainingText(now + 23 * day, now)!!.startsWith("剩余 23 天 · "))
        // 秒级到期时间同样识别
        assertTrue(vipRemainingText((now + 23 * day) / 1000, now)!!.startsWith("剩余 23 天 · "))
        assertTrue(vipRemainingText(now + 5 * 3600_000L, now)!!.startsWith("剩余 5 小时 · "))
        assertTrue(vipRemainingText(now + 30 * 60_000L, now)!!.startsWith("剩余不到 1 小时"))
        // isVip=true 时到期字段过期是旧残留，不误报已过期，走兜底
        assertNull(vipRemainingText(now - day, now, isVip = true))
        assertEquals("VIP 已过期", vipRemainingText(now - day, now, isVip = false))
        // 不合理小值（可能是天数）不编造
        assertNull(vipRemainingText(30, now))
        // 平台没给到期时间不编造
        assertNull(vipRemainingText(0, now))
    }

    @Test
    fun audioEffectPresetsAndSkipIntroOutro() {
        // 三款音效细化（2026-12-29）：锚点曲线平滑插值、增益适度，
        // 不再拉满阶梯跳变；仍明显可听但不闷死/不刺/不轰头
        // 助眠：高频渐进收柔且单调下降，低频保厚度
        assertTrue(eqGainMb(AudioEffectPreset.SLEEP, 8000) in -900..-700)
        assertTrue(eqGainMb(AudioEffectPreset.SLEEP, 250) >= -100)
        val sleepFreqs = listOf(500, 1000, 2000, 4000, 8000, 12000)
        val sleepGains = sleepFreqs.map { eqGainMb(AudioEffectPreset.SLEEP, it) }
        assertEquals(sleepGains.sortedDescending(), sleepGains)
        // 平滑：相邻频率不阶梯跳变（旧版 3k->4k 跳 400mB）
        assertTrue(
            kotlin.math.abs(
                eqGainMb(AudioEffectPreset.SLEEP, 4000) -
                    eqGainMb(AudioEffectPreset.SLEEP, 3000)
            ) < 200
        )
        // 清澈人声：收浑浊、临场峰值适度不刺
        assertTrue(eqGainMb(AudioEffectPreset.VOCAL, 60) <= -500)
        assertTrue(eqGainMb(AudioEffectPreset.VOCAL, 3500) in 300..450)
        assertTrue(eqGainMb(AudioEffectPreset.VOCAL, 3500) >
            eqGainMb(AudioEffectPreset.VOCAL, 10000))
        // 环绕：浅微笑，中频不挖空、低高不拉满
        assertTrue(eqGainMb(AudioEffectPreset.SURROUND, 60) in 250..450)
        assertTrue(eqGainMb(AudioEffectPreset.SURROUND, 1000) >= -150)
        assertTrue(eqGainMb(AudioEffectPreset.SURROUND, 12000) in 250..450)
        // 强度适度不拉满
        assertTrue(virtualizerStrength(AudioEffectPreset.SURROUND).toInt() in 400..800)
        assertTrue(bassBoostStrength(AudioEffectPreset.SURROUND).toInt() in 1..500)
        assertTrue(loudnessGainMb(AudioEffectPreset.VOCAL) in 100..400)
        assertEquals(0, eqGainMb(AudioEffectPreset.OFF, 2000))
        assertEquals(0, virtualizerStrength(AudioEffectPreset.SLEEP).toInt())
        // 切换过渡：端点准确、中间单调缓入缓出
        assertEquals(0, rampValue(0, 400, 0f))
        assertEquals(400, rampValue(0, 400, 1f))
        assertTrue(rampValue(0, 400, 0.25f) < rampValue(0, 400, 0.5f))
        assertTrue(rampValue(0, 400, 0.5f) < rampValue(0, 400, 0.75f))
        // 片头：断点在片头内跳过，已过片头不动，短集不跳
        assertEquals(30_000L, applySkipIntro(0, 1_800_000, 30))
        assertEquals(45_000L, applySkipIntro(45_000, 1_800_000, 30))
        assertEquals(0L, applySkipIntro(0, 35_000, 30))
        assertEquals(0L, applySkipIntro(0, 1_800_000, 0))
        // 片尾：剩余进入片尾且播过一半才跳
        assertTrue(shouldSkipOutro(1_780_000, 1_800_000, 30))
        assertFalse(shouldSkipOutro(1_700_000, 1_800_000, 30))
        assertFalse(shouldSkipOutro(20_000, 40_000, 30))
        assertFalse(shouldSkipOutro(1_780_000, 1_800_000, 0))
        // 自定义秒数解析：任意秒数、0=关、超上限截断、非法不保存
        assertEquals(47, parseSkipSeconds("47"))
        assertEquals(0, parseSkipSeconds("0"))
        assertEquals(600, parseSkipSeconds("9999"))
        assertNull(parseSkipSeconds(""))
        assertNull(parseSkipSeconds("12a"))
        assertEquals(47_000L, applySkipIntro(0, 1_800_000, 47))
    }

    @Test
    fun albumSkipIsIndependentPerAlbum() {
        val store = SettingsStore(RuntimeEnvironment.getApplication())
        // 没设过的书默认关，不继承别的书的值
        store.setAlbumSkipIntro(91001, 0); store.setAlbumSkipOutro(91001, 0)
        store.setAlbumSkipIntro(91002, 0); store.setAlbumSkipOutro(91002, 0)
        store.setAlbumSkipIntro(91001, 47)
        store.setAlbumSkipOutro(91001, 15)
        assertEquals(47, store.albumSkip(91001).introSec)
        assertEquals(15, store.albumSkip(91001).outroSec)
        assertEquals(0, store.albumSkip(91002).introSec)
        assertEquals(0, store.albumSkip(91002).outroSec)
        store.setAlbumSkipIntro(91002, 90)
        assertEquals(47, store.albumSkip(91001).introSec)
        assertEquals(90, store.albumSkip(91002).introSec)
        // 无专辑信息一律关、写不进去；超上限截断
        assertEquals(0, store.albumSkip(0).introSec)
        store.setAlbumSkipIntro(0, 30)
        assertEquals(0, store.albumSkip(0).introSec)
        store.setAlbumSkipOutro(91001, 9999)
        assertEquals(600, store.albumSkip(91001).outroSec)
    }

    @Test
    fun albumHeaderCollapseFollowsScroll() {
        assertEquals(0f, albumHeaderCollapse(0, 0, 3f), 0.001f)
        assertEquals(0.5f, albumHeaderCollapse(0, 240, 3f), 0.001f)
        assertEquals(1f, albumHeaderCollapse(0, 9999, 3f), 0.001f)
        assertEquals(1f, albumHeaderCollapse(2, 0, 3f), 0.001f)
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

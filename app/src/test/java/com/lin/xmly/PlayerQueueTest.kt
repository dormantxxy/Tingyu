package com.lin.xmly

import com.lin.xmly.api.Track
import com.lin.xmly.player.PlayerController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 上一/下一集回归（2026-12-26）：历史入口曾只传单集队列，
 * 播放页两个按钮必然无反应。单集先播后 attachQueue 必须接回
 * 同专辑队列，加载窗口内的点击也不能丢。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerQueueTest {
    private fun track(id: Long) = Track(id, 99, "第${id}集", 1200, 0)

    private fun player(): PlayerController =
        PlayerController(RuntimeEnvironment.getApplication(), connectService = false).apply {
            resolveUrl = { "https://example.com/${it.id}.m4a" }
        }

    @Test
    fun historySingleTrackAttachesAlbumQueue() {
        val player = player()
        player.playQueue(
            listOf(track(17)), 0, "明朝那些事儿", null, contextLoading = true,
        )
        assertFalse(player.hasPrev)
        assertFalse(player.hasNext)

        assertTrue(player.attachQueue(listOf(track(16), track(17), track(18)), 17, false))
        assertEquals(1, player.queueIndex)
        assertEquals(3, player.queueSize)
        assertTrue(player.hasPrev)
        assertTrue(player.hasNext)

        player.playPrev()
        assertEquals(16L, player.currentTrack?.id)
        player.playNext()
        assertEquals(17L, player.currentTrack?.id)
        player.playNext()
        assertEquals(18L, player.currentTrack?.id)
        assertFalse(player.hasNext)
        player.release()
    }

    @Test
    fun skipDuringQueueAttachIsNotLost() {
        val player = player()
        player.playQueue(
            listOf(track(17)), 0, "明朝那些事儿", null, contextLoading = true,
        )
        player.playPrev()
        assertTrue(player.attachQueue(listOf(track(16), track(17), track(18)), 17, false))
        assertEquals(16L, player.currentTrack?.id)
        player.release()
    }

    @Test
    fun nextAtLoadedEndAppendsFollowingPage() {
        val player = player()
        player.onQueueNearEnd = {
            player.appendQueue(listOf(track(101)), hasMore = false)
        }
        player.playQueue(
            listOf(track(99), track(100)), 1, "长篇专辑", null, hasMore = true,
        )
        player.playNext()
        assertEquals(101L, player.currentTrack?.id)
        assertEquals(2, player.queueIndex)
        assertFalse(player.hasNext)
        player.release()
    }

    @Test
    fun nextAtExactPageEndWithEmptyNextPageDoesNotReplayLast() {
        val player = player()
        player.onQueueNearEnd = {
            player.appendQueue(emptyList(), hasMore = false)
        }
        player.playQueue(
            listOf(track(99), track(100)), 1, "长篇专辑", null, hasMore = true,
        )
        player.playNext()
        // 下一页为空：停在末集等待用户操作，不能钳位重播末集。
        assertEquals(100L, player.currentTrack?.id)
        assertEquals(1, player.queueIndex)
        player.release()
    }

    @Test
    fun seekSupersedesPendingSkip() {
        val player = player()
        player.playQueue(
            listOf(track(17)), 0, "明朝那些事儿", null, contextLoading = true,
        )
        player.playNext() // 补队列期间记下下一集意图
        player.seekTo(60_000) // 用户改主意拖进度，旧意图作废
        assertTrue(player.attachQueue(listOf(track(16), track(17), track(18)), 17, false))
        assertEquals(17L, player.currentTrack?.id)
        player.release()
    }

    @Test
    fun toggleDuringResolvingFlipsIntentWithoutRestart() {
        val player = player()
        player.resolveUrl = {
            kotlinx.coroutines.delay(60_000)
            "https://example.com/${it.id}.m4a"
        }
        player.playQueue(listOf(track(1)), 0, "专辑", null)
        assertTrue(player.isResolving)
        assertTrue(player.playWhenReady)
        player.toggle()
        assertFalse(player.playWhenReady)
        assertTrue(player.isResolving)
        player.toggle()
        assertTrue(player.playWhenReady)
        player.release()
    }

    @Test
    fun seekClampsToDuration() {
        val player = player()
        player.playQueue(listOf(track(1)), 0, "专辑", null)
        player.seekTo(999_999_999)
        // 钳到结尾前 0.5 秒，手动拖到最右不直接触发 ENDED 跳集
        assertEquals(1_199_500L, player.positionMs)
        player.seekBy(-999_999_999)
        assertEquals(0L, player.positionMs)
        player.release()
    }

    @Test
    fun continueCardBreakpointCapturedBeforeResolving() {
        val player = player()
        player.resolveUrl = {
            kotlinx.coroutines.delay(60_000)
            "https://example.com/${it.id}.m4a"
        }
        // 卡片显示剩 19 分钟（时长 20 分钟、断点 1 分钟处为示例值
        // 用 474 秒）：解析地址期间位置必须停在断点，不能先归零，
        // 否则窗口期落盘会把断点覆盖成开头。
        player.resumePositionFor = { 0L }
        player.playQueue(
            listOf(track(23)), 0, "明朝那些事儿", null,
            startPositionMs = 474_000,
        )
        assertTrue(player.isResolving)
        assertEquals(474_000L, player.positionMs)
        player.release()
    }

    @Test
    fun historyBreakpointCapturedBeforeResolving() {
        val player = player()
        player.resolveUrl = {
            kotlinx.coroutines.delay(60_000)
            "https://example.com/${it.id}.m4a"
        }
        player.resumePositionFor = { 600_000L }
        player.playQueue(listOf(track(23)), 0, "明朝那些事儿", null)
        assertEquals(600_000L, player.positionMs)
        player.release()
    }

    @Test
    fun resumeNormalizationAndToggleTarget() {
        // 贴近结尾 3 秒内视为听完；结尾前 5 秒暂停仍续播
        assertEquals(0L, PlayerController.normalizeResume(1_198_000, 1_200_000, false))
        assertEquals(1_195_000L, PlayerController.normalizeResume(1_195_000, 1_200_000, false))
        assertEquals(0L, PlayerController.normalizeResume(3_000, 1_200_000, false))
        assertEquals(3_000L, PlayerController.normalizeResume(3_000, 1_200_000, true))
        assertEquals(474_000L, PlayerController.normalizeResume(474_000, 1_200_000, false))
        // 播放器停在开头 + 有断点 -> 点播放先跳断点
        assertEquals(474_000L, PlayerController.toggleResumeTarget(0, 474_000, 1_200_000))
        // 已在断点附近/已播过断点 -> 不跳；停在 60 秒而断点在
        // 474 秒仍要跳回断点（旧版只认开头 5 秒内，续不回去）
        assertEquals(null, PlayerController.toggleResumeTarget(474_000, 474_000, 1_200_000))
        assertEquals(474_000L, PlayerController.toggleResumeTarget(60_000, 474_000, 1_200_000))
        assertEquals(null, PlayerController.toggleResumeTarget(500_000, 474_000, 1_200_000))
        assertEquals(null, PlayerController.toggleResumeTarget(0, 0, 1_200_000))
    }
}

package com.lin.xmly

import com.lin.xmly.api.Track
import com.lin.xmly.data.PlaylistStore
import com.lin.xmly.data.decodePlaylists
import com.lin.xmly.data.encodePlaylists
import com.lin.xmly.player.PlayerController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 播放列表（2026-12-26 lin 要求）：多列表 CRUD、加集去重、
 * 排序、持久化往返，跨专辑连播时专辑名/封面跟曲目切。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaylistTest {
    private fun track(id: Long, albumId: Long = 99, album: String? = null) = Track(
        id = id, albumId = albumId, title = "第${id}集", durationSec = 1200,
        playCount = 0, coverUrl = "https://example.com/$id.jpg", albumTitle = album,
    )

    private fun store(): PlaylistStore =
        PlaylistStore(RuntimeEnvironment.getApplication()).apply { clear() }

    @Test
    fun createAddDedupMoveRemoveRenameDelete() {
        val store = store()
        val playlist = store.create("睡前听")!!
        assertEquals("睡前听", playlist.name)
        assertTrue(store.addTrack(playlist.id, track(1), "专辑甲", "https://example.com/a.jpg"))
        assertTrue(store.addTrack(playlist.id, track(2, albumId = 100), "专辑乙", null))
        // 去重：同一集再加不重复
        assertFalse(store.addTrack(playlist.id, track(1), "专辑甲", null))
        var saved = store.list().single()
        assertEquals(listOf(1L, 2L), saved.items.map { it.track.id })
        // 入口专辑信息补进曲目，跨专辑播放不串名
        assertEquals("专辑甲", saved.items[0].track.albumTitle)
        assertEquals("专辑乙", saved.items[1].track.albumTitle)
        assertTrue(store.contains(playlist.id, 2))

        // 排序：下移第一集、到尾再移不动
        assertTrue(store.moveTrack(playlist.id, 1, 1))
        assertEquals(listOf(2L, 1L), store.list().single().items.map { it.track.id })
        assertFalse(store.moveTrack(playlist.id, 1, 1))
        assertTrue(store.moveTrack(playlist.id, 1, -1))
        assertFalse(store.moveTrack(playlist.id, 1, -1))

        assertTrue(store.removeTrack(playlist.id, 2))
        assertFalse(store.removeTrack(playlist.id, 2))
        assertTrue(store.rename(playlist.id, "通勤听"))
        assertFalse(store.rename(playlist.id, "  "))
        saved = store.list().single()
        assertEquals("通勤听", saved.name)
        assertEquals(1, saved.items.size)

        assertTrue(store.delete(playlist.id))
        assertTrue(store.list().isEmpty())
        assertFalse(store.delete(playlist.id))
        store.clear()
    }

    @Test
    fun blankNameFallsBackAndEncodeRoundTrips() {
        val store = store()
        val playlist = store.create("  ")!!
        assertTrue(playlist.name.startsWith("我的播放列表"))
        store.addTrack(playlist.id, track(7, album = "明朝那些事儿"), null, null)
        val decoded = decodePlaylists(encodePlaylists(store.list()))
        assertEquals(store.list().size, decoded.size)
        assertEquals(playlist.id, decoded.single().id)
        assertEquals("明朝那些事儿", decoded.single().items.single().track.albumTitle)
        assertEquals(1200, decoded.single().totalDurationSec)
        // 损坏数据不崩，返回空
        assertTrue(decodePlaylists("not json").isEmpty())
        assertTrue(decodePlaylists("[]").isEmpty())
        store.clear()
    }

    @Test
    fun crossAlbumQueueFollowsTrackAlbumAndCover() {
        val player = PlayerController(
            RuntimeEnvironment.getApplication(), connectService = false,
        ).apply { resolveUrl = { "https://example.com/${it.id}.m4a" } }
        val a = track(1, albumId = 99, album = "专辑甲")
        val b = track(2, albumId = 100, album = "专辑乙")
        player.playQueue(listOf(a, b), 0, "专辑甲", a.coverUrl)
        assertEquals("专辑甲", player.currentAlbumTitle)
        assertEquals(a.coverUrl, player.currentCoverUrl)
        player.playNext()
        assertEquals(2L, player.currentTrack?.id)
        assertEquals("专辑乙", player.currentAlbumTitle)
        assertEquals(b.coverUrl, player.currentCoverUrl)
        player.playPrev()
        assertEquals("专辑甲", player.currentAlbumTitle)
        player.release()
    }

    @Test
    fun addToMissingPlaylistFails() {
        val store = store()
        assertFalse(store.addTrack(404, track(1), null, null))
        assertNull(store.list().firstOrNull())
        store.clear()
    }
}

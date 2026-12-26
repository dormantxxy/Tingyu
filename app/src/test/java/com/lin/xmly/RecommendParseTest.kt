package com.lin.xmly

import com.lin.xmly.api.XimalayaApi
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 真推荐流/真分类解析：字段名以 2026-12-26 官网接口实测为准。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecommendParseTest {
    private val api = XimalayaApi(cookieProvider = { null })

    @Test
    fun parseExploreAlbumsMapsRealFields() {
        val arr = JSONArray(
            """
            [
              {"albumId":113663919,"albumPlayCount":1649366,"albumTrackCount":202,
               "albumCoverPath":"//imagev2.xmcdn.com/storages/x.jpeg",
               "albumTitle":"新姨","albumUserNickName":"一路听天下精品",
               "anchorId":59757696,"isDeleted":false,"isPaid":true,"intro":"婆媳邻里"},
              {"albumId":1,"albumTitle":"已删","isDeleted":true},
              {"albumId":113663919,"albumTitle":"重复","albumCoverPath":"group1/a.jpg"},
              {"albumId":0,"albumTitle":"无 id"}
            ]
            """.trimIndent()
        )
        val albums = api.parseExploreAlbums(arr)
        assertEquals(1, albums.size)
        val a = albums[0]
        assertEquals(113663919L, a.id)
        assertEquals("新姨", a.title)
        assertEquals("https://imagev2.xmcdn.com/storages/x.jpeg", a.coverUrl)
        assertEquals("一路听天下精品", a.anchorName)
        assertEquals(1649366L, a.playCount)
        assertEquals(202, a.trackCount)
        assertTrue(a.isPaid)
        assertEquals(59757696L, a.anchorUid)
    }

    @Test
    fun parseCategoriesSortsAndFiltersHidden() {
        val arr = JSONArray(
            """
            [
              {"id":2,"name":"music","title":"音乐","orderNum":4,"isDisplay":true},
              {"id":3,"name":"book","title":"有声书","orderNum":1,"isDisplay":true},
              {"id":99,"name":"hidden","title":"隐藏","orderNum":0,"isDisplay":false},
              {"id":3,"name":"book","title":"有声书重复","orderNum":1,"isDisplay":true}
            ]
            """.trimIndent()
        )
        val cats = api.parseCategories(arr)
        assertEquals(listOf("有声书", "音乐"), cats.map { it.title })
        assertEquals(3L, cats[0].id)
    }
}

package com.lin.xmly

import com.lin.xmly.api.XimalayaApi
import com.lin.xmly.ui.coverBucketPx
import com.lin.xmly.ui.coverSampleSize
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 首页精选大卡曾全是橙色占位（2026-12-26）：示例数据 coverUrl=null
 * 且从未回填；各接口封面字段叫法不一、空串还会挡住 optString 的
 * default。extractCoverUrl 统一认全字段并跳过空串。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoverUrlTest {
    @Test
    fun recognizesEachInterfacesCoverField() {
        assertEquals(
            "https://imagev2.xmcdn.com/group1/a.jpg",
            XimalayaApi.extractCoverUrl(JSONObject("""{"cover_path":"group1/a.jpg"}""")),
        )
        assertEquals(
            "https://imagev2.xmcdn.com/group1/b.jpg",
            XimalayaApi.extractCoverUrl(JSONObject("""{"coverPath":"/group1/b.jpg"}""")),
        )
        assertEquals(
            "https://imagev2.xmcdn.com/group1/c.jpg",
            XimalayaApi.extractCoverUrl(JSONObject("""{"cover":"//imagev2.xmcdn.com/group1/c.jpg"}""")),
        )
        assertEquals(
            "https://imagev2.xmcdn.com/group1/d.jpg",
            XimalayaApi.extractCoverUrl(JSONObject("""{"itemCoverUrl":"http://imagev2.xmcdn.com/group1/d.jpg"}""")),
        )
    }

    @Test
    fun blankFieldDoesNotShadowLaterField() {
        assertEquals(
            "https://imagev2.xmcdn.com/group1/e.jpg",
            XimalayaApi.extractCoverUrl(
                JSONObject("""{"cover_path":"","cover":"group1/e.jpg"}""")
            ),
        )
        assertNull(XimalayaApi.extractCoverUrl(JSONObject("""{"cover_path":"  "}""")))
        assertNull(XimalayaApi.extractCoverUrl(JSONObject("""{}""")))
    }

    @Test
    fun coverDecodesByDisplayBucketNotFullSize() {
        // 行内小图 60dp@3x=180px 走 192 档，缓存装得下几百张，
        // 不再统一解 1400px 划走几屏就被挤掉重加载
        assertEquals(192, coverBucketPx(180))
        assertEquals(384, coverBucketPx(300))
        assertEquals(768, coverBucketPx(700))
        assertEquals(1024, coverBucketPx(1080))
        // 1400px 源图解 192 档采样 4 倍得 350px，内存约 0.5MB
        assertEquals(4, coverSampleSize(1400, 1400, 192))
        assertEquals(1, coverSampleSize(1400, 1400, 1024))
        assertEquals(2, coverSampleSize(1400, 1400, 384))
    }
}

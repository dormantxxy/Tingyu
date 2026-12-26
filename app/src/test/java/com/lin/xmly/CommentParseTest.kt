package com.lin.xmly

import com.lin.xmly.api.XimalayaApi
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CommentParseTest {
    @Test
    fun parseAlbumAndTrackCommentShapes() {
        val api = XimalayaApi(cookieProvider = { null })
        val list = JSONArray(
            """
            [
              {"commentId": 346266, "nickname": "听友甲", "content": "讲得好",
               "createdAt": 1522451455000, "likes": 3643, "replyCount": 897,
               "smallHeader": "http://imagev2.xmcdn.com/a.jpg!op_type=5", "isHighQuality": true},
              {"id": 1081388665, "nickname": "可喜哥", "content": "不错",
               "createdAt": 1798177302000, "likes": 0, "replyCount": 0,
               "region": "江苏", "smallHeader": "https://imagev2.xmcdn.com/b.jpg"},
              {"id": 1, "nickname": "空", "content": "  "}
            ]
            """.trimIndent()
        )
        val comments = api.parseComments(list)
        assertEquals(2, comments.size)
        assertEquals(346266L, comments[0].id)
        assertEquals(3643, comments[0].likes)
        assertEquals(true, comments[0].isHighQuality)
        assertEquals("江苏", comments[1].region)
    }

    @Test
    fun missingIdsDoNotCollapseComments() {
        val api = XimalayaApi(cookieProvider = { null })
        val comments = api.parseComments(JSONArray(
            """[{"nickname":"甲","content":"第一条"},{"nickname":"乙","content":"第二条"}]"""
        ))
        assertEquals(2, comments.size)
        assertEquals(2, comments.map { it.id }.distinct().size)
    }
}

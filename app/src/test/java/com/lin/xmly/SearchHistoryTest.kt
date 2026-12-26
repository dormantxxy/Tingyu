package com.lin.xmly

import com.lin.xmly.data.SearchHistoryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SearchHistoryTest {

    @Test
    fun recordPersistsNewestFirstAndDedupes() {
        val store = SearchHistoryStore(RuntimeEnvironment.getApplication())
        store.clear()
        store.record("明朝那些事儿")
        store.record("  三体   广播剧 ")
        assertEquals(listOf("三体 广播剧", "明朝那些事儿"), store.list())
        // 重搜旧词只移到最前，不产生副本
        store.record("明朝那些事儿")
        assertEquals(listOf("明朝那些事儿", "三体 广播剧"), store.list())
        // 英文大小写视为同词，保留最新写法
        store.record("BBC")
        store.record("bbc")
        assertEquals("bbc", store.list().first())
        assertEquals(1, store.list().count { it.equals("bbc", ignoreCase = true) })
        store.clear()
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun blankIgnoredAndCapEnforced() {
        assertNull(SearchHistoryStore.normalize("   "))
        var items = emptyList<String>()
        repeat(SearchHistoryStore.MAX + 5) { i ->
            items = SearchHistoryStore.merge(items, "词$i")
        }
        assertEquals(SearchHistoryStore.MAX, items.size)
        assertEquals("词${SearchHistoryStore.MAX + 4}", items.first())
        // 过长词截断，不把整段粘贴塞进历史
        val long = SearchHistoryStore.normalize("长".repeat(200))!!
        assertEquals(50, long.length)
    }

    @Test
    fun removeSingleEntry() {
        val store = SearchHistoryStore(RuntimeEnvironment.getApplication())
        store.clear()
        store.record("甲")
        store.record("乙")
        assertEquals(listOf("甲"), store.remove("乙"))
        assertEquals(listOf("甲"), store.list())
        store.clear()
    }
}

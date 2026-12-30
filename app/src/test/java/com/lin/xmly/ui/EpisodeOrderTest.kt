package com.lin.xmly.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class EpisodeOrderTest {
    private val titles = listOf("渡口 2", "夜航", "渡口 3", "灯塔")

    @Test fun displayAndPlaybackIndicesRoundTrip() {
        for (count in listOf(1, 12, 1001)) for (reverse in listOf(true, false)) {
            repeat(count) { index ->
                val displayed = episodeIndex(index, count, reverse)
                assertEquals(index, episodeIndex(displayed, count, reverse))
            }
        }
        assertEquals(3, episodeIndex(0, 4, true))
        assertEquals(4, episodeIndex(0, 5, true))
    }

    @Test fun filteringKeepsQueueIndicesAndPrioritizesExactNumber() {
        assertEquals(listOf(1, 0), matchingEpisodes(titles, " 2 ", false))
        assertEquals(listOf(2, 0), matchingEpisodes(titles, "渡口", true))
        assertEquals(listOf(3, 2, 1, 0), matchingEpisodes(titles, "", true))
        assertEquals(emptyList<Int>(), matchingEpisodes(titles, "不存在", true))
        assertEquals(emptyList<Int>(), matchingEpisodes(emptyList(), "1", false))
    }

    @Test fun selectAllAndDeselectOnlyChangeTheFilteredGroup() {
        val previous = setOf(12L, 14L)
        val visible = setOf(12L, 15L)
        val combined = toggleVisibleSelection(previous, visible)
        assertEquals(setOf(12L, 14L, 15L), combined)
        assertEquals(setOf(14L), toggleVisibleSelection(combined, visible))
        assertEquals(previous, toggleVisibleSelection(previous, emptySet()))
    }
}

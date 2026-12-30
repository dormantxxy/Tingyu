package com.lin.xmly.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AlbumHeaderTest {
    @Test fun followsScrollAndClampsAtThreeRows() {
        assertEquals(0f, albumHeaderCollapse(0, 0, 190), 0.001f)
        assertEquals(0.5f, albumHeaderCollapse(1, 95, 190), 0.001f)
        assertEquals(1f, albumHeaderCollapse(3, 0, 190), 0.001f)
        assertEquals(1f, albumHeaderCollapse(100, 10, 190), 0.001f)
    }

    @Test fun continuousWhenAdjacentRowsHaveDifferentHeights() {
        for (i in 0..2) {
            assertEquals(albumHeaderCollapse(i, 189, 190),
                albumHeaderCollapse(i + 1, 0, 212), 0.002f)
        }
    }

    @Test fun unmeasuredListAndOverscroll() {
        assertEquals(0f, albumHeaderCollapse(0, 10, 0), 0.001f)
        assertEquals(0f, albumHeaderCollapse(0, -10, 64), 0.001f)
        assertEquals(1f, albumHeaderCollapse(0, 9999, 64), 0.001f)
    }
}

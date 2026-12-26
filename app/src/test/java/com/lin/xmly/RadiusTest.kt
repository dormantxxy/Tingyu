package com.lin.xmly

import androidx.compose.ui.unit.dp
import com.lin.xmly.ui.XmlyRadius
import com.lin.xmly.ui.concentricRadius
import org.junit.Assert.assertEquals
import org.junit.Test

/** 同心圆角（2026-12-26）：内 = 外 − 内边距 − 描边，8dp 保底，大间距脱钩。 */
class RadiusTest {
    @Test
    fun concentricSubtractsInsetAndBorder() {
        assertEquals(16.dp, concentricRadius(28.dp, 12.dp))
        assertEquals(9.5.dp, concentricRadius(24.dp, 14.dp, 0.5.dp))
        assertEquals(15.5.dp, concentricRadius(24.dp, 8.dp, 0.5.dp))
    }

    @Test
    fun floorAtEightAndDecoupleWhenSpacious() {
        assertEquals(8.dp, concentricRadius(24.dp, 20.dp, 0.5.dp))
        assertEquals(20.dp, concentricRadius(44.dp, 40.dp, decoupled = 20.dp))
        // 没给脱钩值时大间距也只锁保底，不算成直角
        assertEquals(8.dp, concentricRadius(44.dp, 40.dp))
    }

    @Test
    fun nestedTokensFollowRule() {
        assertEquals(16.dp, XmlyRadius.HeroGlass)
        assertEquals(9.5.dp, XmlyRadius.ContinueCover)
        assertEquals(8.dp, XmlyRadius.NestedInput)
        // 行卡封面：22 − 12 − 0.5 = 9.5，token 取整 10
        assertEquals(10.dp, XmlyRadius.CoverSmall)
    }
}

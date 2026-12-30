package com.lin.xmly.ui

/** 以三行的滚动距离折叠，行高受字号和屏幕密度影响。 */
internal fun albumHeaderCollapse(firstIndex: Int, firstOffsetPx: Int, rowPx: Int): Float {
    val fraction = if (rowPx > 0) firstOffsetPx.toFloat() / rowPx else 0f
    return ((firstIndex + fraction) / 3f).coerceIn(0f, 1f)
}

package com.lin.xmly.ui

/** 显示位置和队列下标之间的双向映射。倒序只影响浏览，不改变专辑连播方向。 */
internal fun episodeIndex(index: Int, count: Int, reversed: Boolean): Int {
    require(index in 0 until count)
    return if (reversed) count - 1 - index else index
}

internal fun matchingEpisodes(titles: List<String>, input: String, reversed: Boolean): List<Int> {
    val query = input.trim()
    val number = query.toIntOrNull()
    val order = if (reversed) titles.indices.reversed() else titles.indices
    return order.filter { i ->
        query.isEmpty() || number == i + 1 || titles[i].contains(query, ignoreCase = true)
    }.sortedByDescending { it + 1 == number }
}

/** 只操作筛选结果里的可下载项目，保留在其他筛选条件下已选的项目。 */
internal fun toggleVisibleSelection(selected: Set<Long>, visible: Set<Long>): Set<Long> =
    if (selected.containsAll(visible)) selected - visible else selected + visible

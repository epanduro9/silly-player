package com.sillyplayer.app.widget

/**
 * v4.1 mood/smart-radio widget paging: pure math (no Android types).
 *
 * RemoteViews has no horizontal scrolling list, so the wide widget
 * pages left/right through its tiles with ‹ › buttons — one page of
 * big readable tiles at a time, wrapping around at both ends, which
 * is the closest honest equivalent of a horizontal scroll strip.
 * Page state is stored per widget id by the provider; this file only
 * decides counts, clamping and which items a page shows.
 */
object WidgetPaging {

    /** Tiles on the strip: Smart Radio + the eight moods. */
    const val ITEM_COUNT = 9

    /** Layout slots available in the RemoteViews (max per page). */
    const val MAX_PER_PAGE = 5

    /** Tiles per page for the widget's current width in dp. */
    fun perPageForWidthDp(widthDp: Int): Int = when {
        widthDp >= 430 -> 5
        widthDp >= 340 -> 4
        widthDp >= 250 -> 3
        else -> 2
    }

    fun pageCount(itemCount: Int = ITEM_COUNT, perPage: Int): Int {
        val pp = perPage.coerceIn(1, MAX_PER_PAGE)
        if (itemCount <= 0) return 1
        return (itemCount + pp - 1) / pp
    }

    /** Any stored page (stale after a resize) folded into range. */
    fun clampPage(page: Int, itemCount: Int = ITEM_COUNT, perPage: Int): Int {
        val pages = pageCount(itemCount, perPage)
        return ((page % pages) + pages) % pages
    }

    fun nextPage(page: Int, itemCount: Int = ITEM_COUNT, perPage: Int): Int =
        clampPage(page + 1, itemCount, perPage)

    fun prevPage(page: Int, itemCount: Int = ITEM_COUNT, perPage: Int): Int =
        clampPage(page - 1, itemCount, perPage)

    /** Item indexes shown on [page] (last page may be short). */
    fun pageItems(page: Int, itemCount: Int = ITEM_COUNT, perPage: Int): List<Int> {
        val pp = perPage.coerceIn(1, MAX_PER_PAGE)
        val p = clampPage(page, itemCount, pp)
        val start = p * pp
        val end = minOf(start + pp, itemCount)
        return if (start >= end) emptyList() else (start until end).toList()
    }

    /** "1 / 3" page indicator text. */
    fun pageLabel(page: Int, itemCount: Int = ITEM_COUNT, perPage: Int): String =
        "${clampPage(page, itemCount, perPage) + 1} / ${pageCount(itemCount, perPage)}"
}

package com.sillyplayer.app.ui

import com.sillyplayer.app.data.CarLayoutMode
import kotlin.math.max
import kotlin.math.min

/**
 * v3.3 car / landscape layout geometry — pure functions, no Android or
 * Compose types, so the decision table and size math can be exercised by
 * a plain JVM harness (there is no head unit or emulator here; the owner's
 * the head unit double-DIN is the real test).
 *
 * The head unit is a 9" 1280x720 or 1024x600 panel. Depending on the
 * density it reports, that is 1280x720dp / 1024x600dp at mdpi, ~853x480
 * / ~683x400 at 1.5x, or 640x360 / 512x300 at 2x. The layout is designed
 * against the whole range; phone portrait (~412x915dp) must never
 * trigger it in AUTO.
 */
object CarLayoutMath {

    /** AUTO needs landscape and at least this much width. 560dp keeps
     *  small landscape phones-in-split-screen out while every realistic
     *  head-unit density (down to 640x360dp) qualifies. A 1024x600 panel
     *  reporting 2x density (512x300dp) would miss AUTO — that is what
     *  the Settings ON override is for. */
    const val AUTO_MIN_WIDTH_DP = 560

    fun carLayoutActive(mode: CarLayoutMode, widthDp: Int, heightDp: Int): Boolean =
        when (mode) {
            CarLayoutMode.ON -> true
            CarLayoutMode.OFF -> false
            CarLayoutMode.AUTO -> widthDp > heightDp && widthDp >= AUTO_MIN_WIDTH_DP
        }

    /** Side navigation rail width in car layout. */
    const val RAIL_WIDTH_DP = 88

    /**
     * Player art stage: the square-ish area on the left of the landscape
     * player. Bounded by height (controls must fit without scrolling)
     * and by 42% of the content width (the right column needs room for
     * big transport buttons). [contentWidthDp] is after the rail.
     */
    fun artStageDp(contentWidthDp: Int, heightDp: Int): Int {
        val byHeight = heightDp - 32
        val byWidth = (contentWidthDp * 0.42f).toInt()
        return max(180, min(470, min(byHeight, byWidth)))
    }

    /** Right-hand player column width for a given content width/height. */
    fun playerColumnDp(contentWidthDp: Int, heightDp: Int): Int =
        contentWidthDp - artStageDp(contentWidthDp, heightDp) - 48

    /**
     * Transport button sizes for the car player, derived from the right
     * column width so five buttons always fit one row: shuffle/repeat
     * smallest, prev/next big, play biggest. Driving-safe floors:
     * play >= 64dp, prev/next >= 56dp, shuffle/repeat >= 48dp.
     * Returns (shuffleRepeat, prevNext, play) in dp.
     */
    fun transportSizesDp(columnWidthDp: Int): Triple<Int, Int, Int> {
        val unit = columnWidthDp / 5.2f
        var play = min(96, max(64, (unit * 1.5f).toInt()))
        var prevNext = min(76, max(56, (unit * 1.08f).toInt()))
        var shuffleRepeat = min(60, max(48, (unit * 0.88f).toInt()))
        // Narrow columns (small height at high density, or forced ON):
        // scale the whole row down proportionally rather than clipping.
        // The driving-safe floors give way only when physics demands it.
        val row = shuffleRepeat * 2 + prevNext * 2 + play
        if (row > columnWidthDp && row > 0) {
            val f = columnWidthDp.toFloat() / row
            play = max(36, (play * f).toInt())
            prevNext = max(34, (prevNext * f).toInt())
            shuffleRepeat = max(30, (shuffleRepeat * f).toInt())
        }
        return Triple(shuffleRepeat, prevNext, play)
    }

    /** Total width the five transport buttons occupy (for fit checks). */
    fun transportRowWidthDp(columnWidthDp: Int): Int {
        val (sr, pn, play) = transportSizesDp(columnWidthDp)
        return sr * 2 + pn * 2 + play
    }

    /** Album/playlist grid columns: phone keeps 2; car uses the width. */
    fun gridColumns(contentWidthDp: Int, car: Boolean): Int =
        if (!car) 2
        else if (contentWidthDp < 560) 2 // forced-ON tiny panel: keep cards readable
        else max(3, min(6, contentWidthDp / 210))

    /** Song-list columns: 2 side-by-side rows in car layout when wide
     *  enough for each row to stay readable (>= ~380dp per row). */
    fun songColumns(contentWidthDp: Int, car: Boolean): Int =
        if (car && contentWidthDp >= 760) 2 else 1

    /** Mood tiles per row on Home in car layout (8 moods). */
    fun moodColumns(contentWidthDp: Int, car: Boolean): Int =
        if (!car) 0
        else if (contentWidthDp < 560) 3
        else max(4, min(8, contentWidthDp / 190))

    /**
     * Vertical budget of the car player's right column above the queue:
     * title + artist + seek + times + transport + action pills + gaps.
     * Must stay under the screen height at every head-unit size so the
     * controls are reachable with no scrolling (queue scrolls below).
     */
    fun playerControlsHeightDp(columnWidthDp: Int): Int {
        val play = transportSizesDp(columnWidthDp).third
        return 38 + // title line (30sp)
            4 + 24 + // artist (18sp)
            10 + 36 + // seek bar
            18 + // times
            8 + play + // transport row
            12 + 52 + // action pills
            4 + 56 + // v3.8 volume row (56dp mute target in car layout)
            16 // top/bottom padding
    }
}

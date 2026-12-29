package com.sillyplayer.app

import com.sillyplayer.app.ui.GhibliGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression guard for the v4.2 Ghibli giant-shapes bug: the seek
 * painters size motifs as multiples of a scale unit (1dp in px).
 * The call site once passed the playhead X (hundreds of px), so
 * motifs rendered thousands of px across and covered the artwork,
 * title and controls. The unit must depend on density only.
 */
class GhibliSeekScaleTest {

    @Test fun seekUnitIsOneDpInPx() {
        assertEquals(1f, GhibliGeometry.seekUnitPx(1f), 0.0001f)
        assertEquals(2.625f, GhibliGeometry.seekUnitPx(2.625f), 0.0001f)
        assertEquals(2.8f, GhibliGeometry.seekUnitPx(2.8f), 0.0001f)
        assertEquals(3.5f, GhibliGeometry.seekUnitPx(3.5f), 0.0001f)
    }

    @Test fun seekUnitIsClampedAgainstCoordinateSizedValues() {
        // A playhead X or canvas width must never become the unit.
        assertTrue(GhibliGeometry.seekUnitPx(260f) <= 4f)
        assertTrue(GhibliGeometry.seekUnitPx(1011f) <= 4f)
        assertTrue(GhibliGeometry.seekUnitPx(0f) >= 0.5f)
    }

    @Test fun seekMotifsFitInsideSeekStripPlusClipMargin() {
        // ThemedSeekBar canvas is 36dp tall, clipped with a 10dp
        // margin, so a motif may reach 18 + 10 = 28dp from the
        // centre line. Every Ghibli seek motif stays inside that at
        // any density, because extent scales with the unit (1dp).
        val availableDp = 36f / 2f + 10f
        assertTrue(
            GhibliGeometry.SEEK_MAX_EXTENT_UNITS <= availableDp
        )
        for (density in listOf(1f, 1.5f, 2.625f, 2.8f, 3.5f)) {
            val extentPx =
                GhibliGeometry.SEEK_MAX_EXTENT_UNITS *
                    GhibliGeometry.seekUnitPx(density)
            assertTrue(extentPx <= availableDp * density)
        }
    }
}

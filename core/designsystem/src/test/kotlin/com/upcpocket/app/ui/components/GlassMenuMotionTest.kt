package com.upcpocket.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassMenuMotionTest {
    @Test
    fun firstItemStartsAtGeometricThreshold() {
        for (duration in listOf(250, 380)) {
            val start = menuItemStartMillis(duration, 0)
            val scale = 0.02f + 0.98f * CampusMotion.EaseDrawer.transform(start / duration)
            assertEquals(0.45f, scale, 0.001f)
            assertEquals(0f, menuItemAlpha(start, duration, 0), 0.001f)
        }
    }

    @Test
    fun longViewportKeepsSpacingAndFinishesEveryItem() {
        for (duration in listOf(250, 380)) {
            val count = 15
            for (index in 1 until count) {
                assertEquals(25f, menuItemStartMillis(duration, index) - menuItemStartMillis(duration, index - 1), 0.001f)
            }
            val end = menuEntryDurationMillis(duration, count)
            assertTrue(end > duration)
            assertEquals(1f, menuItemAlpha(end.toFloat(), duration, count - 1), 0.001f)
        }
    }

    @Test
    fun pivotTracksEachAnchorSideAndOverlap() {
        assertEquals(0f, menuPivot(0, 20, 20, 100), 0f)
        assertEquals(1f, menuPivot(80, 100, 0, 80), 0f)
        assertEquals(0f, menuPivot(0, 30, 30, 150), 0f)
        assertEquals(1f, menuPivot(120, 150, 0, 120), 0f)
        assertEquals(0.5f, menuPivot(40, 60, 0, 100), 0f)
    }
}

package com.upcpocket.app.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {

    @Test
    fun compactWidthUsesBottomDockAndSinglePane() {
        val phone = adaptiveLayoutInfoFor(390.dp, 844.dp)
        assertEquals(WindowWidthClass.COMPACT, phone.widthClass)
        assertFalse(phone.useNavigationRail)
        assertFalse(phone.useTwoPaneLayout)
        assertEquals(20.dp, phone.horizontalPadding)

        val boundary = adaptiveLayoutInfoFor(599.dp, 800.dp)
        assertEquals(WindowWidthClass.COMPACT, boundary.widthClass)
        assertFalse(boundary.useNavigationRail)
    }

    @Test
    fun mediumWidthUsesNavigationRailWithoutTwoPane() {
        val portraitTablet = adaptiveLayoutInfoFor(600.dp, 960.dp)
        assertEquals(WindowWidthClass.MEDIUM, portraitTablet.widthClass)
        assertTrue(portraitTablet.useNavigationRail)
        assertFalse(portraitTablet.useTwoPaneLayout)
        assertEquals(24.dp, portraitTablet.horizontalPadding)

        val upperMedium = adaptiveLayoutInfoFor(839.dp, 960.dp)
        assertEquals(WindowWidthClass.MEDIUM, upperMedium.widthClass)
        assertTrue(upperMedium.useNavigationRail)
        assertFalse(upperMedium.useTwoPaneLayout)
    }

    @Test
    fun expandedWidthUsesNavigationRailAndTwoPane() {
        val landscapeTablet = adaptiveLayoutInfoFor(840.dp, 600.dp)
        assertEquals(WindowWidthClass.EXPANDED, landscapeTablet.widthClass)
        assertTrue(landscapeTablet.useNavigationRail)
        assertTrue(landscapeTablet.useTwoPaneLayout)
        assertEquals(28.dp, landscapeTablet.horizontalPadding)

        val largeTablet = adaptiveLayoutInfoFor(1280.dp, 800.dp)
        assertEquals(WindowWidthClass.EXPANDED, largeTablet.widthClass)
        assertTrue(largeTablet.useNavigationRail)
        assertTrue(largeTablet.useTwoPaneLayout)
    }
}

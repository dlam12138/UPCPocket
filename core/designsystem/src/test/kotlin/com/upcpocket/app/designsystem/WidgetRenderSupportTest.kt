package com.upcpocket.app.designsystem

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class WidgetRenderSupportTest {

    @Test
    fun `surface text contrast meets 4 point 5 on light and dark wallpapers`() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        fun luminance(color: Int): Double {
            fun linear(v: Int): Double {
                val x = v / 255.0
                return if (x <= 0.04045) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4)
            }
            return .2126 * linear(Color.red(color)) + .7152 * linear(Color.green(color)) + .0722 * linear(Color.blue(color))
        }
        fun composite(fg: Int, bg: Int): Int {
            val a = Color.alpha(fg) / 255.0
            return Color.rgb((Color.red(fg) * a + Color.red(bg) * (1 - a)).toInt(),
                (Color.green(fg) * a + Color.green(bg) * (1 - a)).toInt(),
                (Color.blue(fg) * a + Color.blue(bg) * (1 - a)).toInt())
        }
        for (night in listOf(false, true)) {
            val config = Configuration(app.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            val context = app.createConfigurationContext(config)
            val colors = listOf(R.color.widget_primary, R.color.widget_secondary, R.color.widget_tertiary, R.color.widget_accent, R.color.widget_error)
            for (appearance in WidgetAppearance.entries) {
                val backgrounds = when (appearance) {
                    WidgetAppearance.SOLID -> listOf(R.color.widget_surface)
                    WidgetAppearance.TRANSLUCENT -> listOf(R.color.widget_surface_translucent)
                    WidgetAppearance.GLASS -> listOf(R.color.widget_surface_glass)
                    WidgetAppearance.FROSTED_GLASS -> listOf(R.color.widget_frosted_top, R.color.widget_frosted_mid, R.color.widget_frosted_bottom)
                }
                for (wallpaper in listOf(Color.BLACK, Color.WHITE)) for (background in backgrounds) for (color in colors) {
                    val bg = composite(context.getColor(background), wallpaper)
                    val fg = context.getColor(appearance.textColorResource(color))
                    val a = luminance(bg)
                    val b = luminance(fg)
                    val contrast = (maxOf(a, b) + .05) / (minOf(a, b) + .05)
                    assertTrue("night=$night appearance=$appearance color=$color contrast=$contrast", contrast >= 4.5)
                }
            }
        }
    }


    @Test
    fun `only frosted glass remaps secondary and semantic text colors`() {
        assertEquals(
            R.color.widget_frosted_secondary,
            WidgetAppearance.FROSTED_GLASS.textColorResource(R.color.widget_secondary),
        )
        assertEquals(
            R.color.widget_frosted_tertiary,
            WidgetAppearance.FROSTED_GLASS.textColorResource(R.color.widget_tertiary),
        )
        assertEquals(
            R.color.widget_frosted_accent,
            WidgetAppearance.FROSTED_GLASS.textColorResource(R.color.widget_accent),
        )
        assertEquals(
            R.color.widget_frosted_error,
            WidgetAppearance.FROSTED_GLASS.textColorResource(R.color.widget_error),
        )
        assertEquals(
            R.color.widget_primary,
            WidgetAppearance.FROSTED_GLASS.textColorResource(R.color.widget_primary),
        )
        val originalColorResources = listOf(
            R.color.widget_primary,
            R.color.widget_secondary,
            R.color.widget_tertiary,
            R.color.widget_accent,
            R.color.widget_error,
        )
        listOf(WidgetAppearance.SOLID, WidgetAppearance.TRANSLUCENT, WidgetAppearance.GLASS)
            .forEach { appearance ->
                originalColorResources.forEach { colorResource ->
                    assertEquals(colorResource, appearance.textColorResource(colorResource))
                }
            }
    }

    @Test
    fun `unknown widget appearance falls back to the solid launcher surface`() {
        assertEquals(WidgetAppearance.SOLID, WidgetAppearance.fromStoredValue(null))
        assertEquals(WidgetAppearance.SOLID, WidgetAppearance.fromStoredValue("UNKNOWN"))
        assertEquals(WidgetAppearance.SOLID, WidgetAppearance.fromStoredValue("SOLID"))
        assertEquals(WidgetAppearance.TRANSLUCENT, WidgetAppearance.fromStoredValue("TRANSLUCENT"))
        assertEquals(WidgetAppearance.GLASS, WidgetAppearance.fromStoredValue("GLASS"))
        assertEquals(WidgetAppearance.SOLID, WidgetAppearance.fromStoredValue("FROSTED_GLASS"))
    }

    @Test
    fun `query time is one line with day context only when needed`() {
        val zone = ZoneId.of("Asia/Shanghai")
        fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
            ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone)
                .toInstant()
                .toEpochMilli()

        assertEquals(
            "17:20",
            WidgetRenderSupport.queryTimeShort(
                fetchedAt = at(2026, 10, 29, 17, 20),
                now = at(2026, 10, 29, 20, 0),
                zone = zone,
            ),
        )
        assertEquals(
            "10-29 17:20",
            WidgetRenderSupport.queryTimeShort(
                fetchedAt = at(2026, 10, 29, 17, 20),
                now = at(2026, 10, 30, 8, 0),
                zone = zone,
            ),
        )
        assertEquals(
            "2025-12-31 23:59",
            WidgetRenderSupport.queryTimeShort(
                fetchedAt = at(2025, 12, 31, 23, 59),
                now = at(2026, 1, 1, 0, 5),
                zone = zone,
            ),
        )
    }
}

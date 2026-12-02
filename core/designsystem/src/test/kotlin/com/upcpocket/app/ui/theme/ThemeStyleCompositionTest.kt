package com.upcpocket.app.ui.theme

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.luminance
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.ThemePreset
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.components.CampusPanel
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassSwitch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class ThemeStyleCompositionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(sdk = [31])
    fun material3ThemeProvidesOnSurfaceContentColorToRootCardAndPanel() {
        val expectedColor = AtomicReference(Color.Unspecified)
        val rootColor = AtomicReference(Color.Unspecified)
        val cardColor = AtomicReference(Color.Unspecified)
        val panelColor = AtomicReference(Color.Unspecified)

        composeRule.setContent {
            UpcPocketTheme(darkMode = DarkMode.DARK, preset = ThemePreset.BLUE) {
                val onSurface = MaterialTheme.colorScheme.onSurface
                val inherited = LocalContentColor.current
                SideEffect {
                    expectedColor.set(onSurface)
                    rootColor.set(inherited)
                }
                GlassCard { RecordContentColor(cardColor) }
                CampusPanel(modifier = Modifier.size(120.dp)) { RecordContentColor(panelColor) }
                Column { Button(onClick = {}) { Text("Material 3") } }
            }
        }

        composeRule.waitForIdle()
        val expected = expectedColor.get()
        assertNotEquals(Color.Unspecified, expected)
        assertEquals(expected, rootColor.get())
        assertEquals(expected, cardColor.get())
        assertEquals(expected, panelColor.get())
    }

    @Test
    @Config(sdk = [31])
    fun upcStyleUsesBlueWhitePaletteWithEnhancedContrastInLightAndDarkModes() {
        val lightSchemeRef = AtomicReference<androidx.compose.material3.ColorScheme?>(null)
        val darkSchemeRef = AtomicReference<androidx.compose.material3.ColorScheme?>(null)
        val upcHeadlineWeight = AtomicReference<androidx.compose.ui.text.font.FontWeight?>(null)
        val m3HeadlineWeight = AtomicReference<androidx.compose.ui.text.font.FontWeight?>(null)

        composeRule.setContent {
            UpcPocketTheme(darkMode = DarkMode.LIGHT, preset = ThemePreset.GREEN) {
                val weight = MaterialTheme.typography.headlineMedium.fontWeight
                SideEffect { m3HeadlineWeight.set(weight) }
            }
            CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                UpcPocketTheme(darkMode = DarkMode.LIGHT, preset = ThemePreset.GREEN) {
                    val scheme = MaterialTheme.colorScheme
                    val weight = MaterialTheme.typography.headlineMedium.fontWeight
                    SideEffect {
                        lightSchemeRef.set(scheme)
                        upcHeadlineWeight.set(weight)
                    }
                }
                UpcPocketTheme(darkMode = DarkMode.DARK, preset = ThemePreset.GREEN) {
                    val scheme = MaterialTheme.colorScheme
                    SideEffect { darkSchemeRef.set(scheme) }
                }
            }
        }

        composeRule.waitForIdle()
        val light = checkNotNull(lightSchemeRef.get())
        val dark = checkNotNull(darkSchemeRef.get())

        // Brand identity anchors
        assertEquals(UPC_BRAND_BLUE.value, light.primary.value)
        assertEquals(UPC_BRAND_BLUE.value, dark.primaryContainer.value)
        assertEquals(Color.White.value, dark.onPrimaryContainer.value)

        // Neutral light canvas + pure white elevated cards; OLED black dark canvas + elevated dark cards
        assertTrue(light.surface.luminance() > 0.9f)
        assertEquals(Color.White.value, light.surfaceContainerLow.value)
        assertEquals(Color.Black.value, dark.surface.value)
        assertTrue(dark.surfaceContainerLow.luminance() > dark.surface.luminance())

        // WCAG AAA text & accent legibility with clear primary-vs-secondary hierarchy
        assertTrue(contrastRatio(light.onSurface, light.surface) >= 15f)
        assertTrue(contrastRatio(light.onSurfaceVariant, light.surface) >= 7f)
        assertTrue(contrastRatio(light.onSurface, light.surface) > (contrastRatio(light.onSurfaceVariant, light.surface) + 6f))
        assertTrue(contrastRatio(light.primary, light.surfaceContainerLow) >= 10f)
        assertTrue(contrastRatio(Color.White, UPC_BRAND_BLUE) >= 10f)
        assertTrue(UPC_LIGHT_SWITCH_UNCHECKED_TRACK.luminance() < Color.White.luminance() - 0.15f)
        assertTrue(contrastRatio(light.error, light.surfaceContainerLow) >= 5f)

        assertTrue(contrastRatio(dark.onSurface, dark.surface) >= 15f)
        assertTrue(contrastRatio(dark.onSurface, dark.surfaceContainerLow) >= 15f)
        assertTrue(contrastRatio(dark.onSurfaceVariant, dark.surface) >= 7f)
        assertTrue(contrastRatio(dark.onSurfaceVariant, dark.surfaceContainerLow) >= 7f)
        assertTrue(contrastRatio(dark.primary, dark.surfaceContainerLow) >= 5.5f)
        assertTrue(contrastRatio(dark.primary, dark.surfaceContainerHigh) >= 4.5f)
        assertTrue(contrastRatio(dark.onSecondaryContainer, dark.secondaryContainer) >= 8f)
        assertTrue(dark.secondaryContainer.luminance() > dark.surfaceContainerLow.luminance())
        assertTrue(dark.outlineVariant.luminance() > dark.surfaceContainerHigh.luminance())
        assertTrue(contrastRatio(dark.error, dark.surfaceContainerLow) >= 5.5f)
        assertTrue(contrastRatio(Color.White, UPC_DARK_FILLED_BUTTON_BLUE) >= 6.5f)
        assertTrue(contrastRatio(Color.White, UPC_DARK_SELECTED_CHIP_BLUE) >= 7f)

        // Editorial typography weight applied only to UPC style
        assertEquals(androidx.compose.ui.text.font.FontWeight.Bold, upcHeadlineWeight.get())
        assertEquals(androidx.compose.ui.text.font.FontWeight.SemiBold, m3HeadlineWeight.get())
    }

    @Test
    @Config(sdk = [31])
    fun isDarkThemeAndUpcGlassSwitchUncheckedThumbIconContrast() {
        val lightDetectedDark = AtomicBoolean(true)
        val darkDetectedDark = AtomicBoolean(false)
        val lightUncheckedIconColor = AtomicReference(Color.Unspecified)
        val darkUncheckedIconColor = AtomicReference(Color.Unspecified)

        composeRule.setContent {
            CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                UpcPocketTheme(darkMode = DarkMode.LIGHT, preset = ThemePreset.GREEN) {
                    val darkFlag = isDarkTheme()
                    SideEffect { lightDetectedDark.set(darkFlag) }
                    GlassSwitch(
                        checked = false,
                        onCheckedChange = {},
                        thumbContent = { RecordContentColor(lightUncheckedIconColor) },
                    )
                }
                UpcPocketTheme(darkMode = DarkMode.DARK, preset = ThemePreset.GREEN) {
                    val darkFlag = isDarkTheme()
                    SideEffect { darkDetectedDark.set(darkFlag) }
                    GlassSwitch(
                        checked = false,
                        onCheckedChange = {},
                        thumbContent = { RecordContentColor(darkUncheckedIconColor) },
                    )
                }
            }
        }

        composeRule.waitForIdle()
        assertFalse(lightDetectedDark.get())
        assertTrue(darkDetectedDark.get())
        assertTrue(contrastRatio(lightUncheckedIconColor.get(), Color.White) >= 7f)
        assertTrue(contrastRatio(darkUncheckedIconColor.get(), Color(0xFFADB5C2)) >= 7f)
    }
}

private fun contrastRatio(foreground: Color, background: Color): Float {
    val l1 = maxOf(foreground.luminance(), background.luminance())
    val l2 = minOf(foreground.luminance(), background.luminance())
    return (l1 + 0.05f) / (l2 + 0.05f)
}

@Composable
private fun RecordContentColor(target: AtomicReference<Color>) {
    val contentColor = LocalContentColor.current
    SideEffect { target.set(contentColor) }
}

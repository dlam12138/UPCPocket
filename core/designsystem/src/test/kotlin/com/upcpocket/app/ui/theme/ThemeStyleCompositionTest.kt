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
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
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
        val lightPrimary = AtomicReference(Color.Unspecified)
        val lightOnSurface = AtomicReference(Color.Unspecified)
        val lightSurface = AtomicReference(Color.Unspecified)
        val lightOnSurfaceVariant = AtomicReference(Color.Unspecified)
        val darkPrimaryContainer = AtomicReference(Color.Unspecified)
        val darkOnPrimaryContainer = AtomicReference(Color.Unspecified)
        val darkSurface = AtomicReference(Color.Unspecified)
        val darkOnSurfaceVariant = AtomicReference(Color.Unspecified)

        composeRule.setContent {
            CompositionLocalProvider(LocalUiStyle provides UiStyle.UPC) {
                UpcPocketTheme(darkMode = DarkMode.LIGHT, preset = ThemePreset.GREEN) {
                    val scheme = MaterialTheme.colorScheme
                    SideEffect {
                        lightPrimary.set(scheme.primary)
                        lightOnSurface.set(scheme.onSurface)
                        lightSurface.set(scheme.surface)
                        lightOnSurfaceVariant.set(scheme.onSurfaceVariant)
                    }
                }
                UpcPocketTheme(darkMode = DarkMode.DARK, preset = ThemePreset.GREEN) {
                    val scheme = MaterialTheme.colorScheme
                    SideEffect {
                        darkPrimaryContainer.set(scheme.primaryContainer)
                        darkOnPrimaryContainer.set(scheme.onPrimaryContainer)
                        darkSurface.set(scheme.surface)
                        darkOnSurfaceVariant.set(scheme.onSurfaceVariant)
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals(UPC_BRAND_BLUE.value, lightPrimary.get().value)
        assertEquals(UPC_BRAND_BLUE.value, darkPrimaryContainer.get().value)
        assertEquals(Color.White.value, darkOnPrimaryContainer.get().value)
        assertTrue(lightSurface.get().luminance() > 0.9f)
        assertTrue(darkSurface.get().luminance() < 0.05f)
        assertTrue(contrastRatio(lightOnSurface.get(), lightSurface.get()) >= 10f)
        assertTrue(contrastRatio(lightOnSurfaceVariant.get(), lightSurface.get()) >= 7f)
        assertTrue(contrastRatio(darkOnSurfaceVariant.get(), darkSurface.get()) >= 7f)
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

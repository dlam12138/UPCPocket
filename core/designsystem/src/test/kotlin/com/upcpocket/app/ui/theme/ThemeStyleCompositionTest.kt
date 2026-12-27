package com.upcpocket.app.ui.theme

import com.upcpocket.app.ui.icons.CampusIcons
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import com.upcpocket.app.designsystem.AppFontFamily
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.ThemePreset
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.designsystem.usesGlassMaterials
import com.upcpocket.app.designsystem.usesLodyGlass
import com.upcpocket.app.ui.components.CampusPanel
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassDropdownMenu
import com.upcpocket.app.ui.components.GlassDropdownMenuItem
import com.upcpocket.app.ui.components.GlassEnvironment
import com.upcpocket.app.ui.components.GlassFloatingActionButton
import com.upcpocket.app.ui.components.GlassSwitch
import com.upcpocket.app.ui.components.GlassTopAppBar
import com.upcpocket.app.ui.components.lody.LodyGlassScaffold
import com.upcpocket.app.ui.components.lody.lodyFloatingCapsule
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

    @Test
    @Config(sdk = [31])
    fun lodyGlassUsesGroupedLodyPalettesWithHighContrastAndDistinctStyleFlags() {
        assertTrue(UiStyle.LODY_GLASS.usesLodyGlass)
        assertFalse(UiStyle.LODY_GLASS.usesGlassMaterials)

        val lightSchemeRef = AtomicReference<androidx.compose.material3.ColorScheme?>(null)
        val darkSchemeRef = AtomicReference<androidx.compose.material3.ColorScheme?>(null)

        composeRule.setContent {
            CompositionLocalProvider(LocalUiStyle provides UiStyle.LODY_GLASS) {
                UpcPocketTheme(darkMode = DarkMode.LIGHT, preset = ThemePreset.BLUE, uiStyle = UiStyle.LODY_GLASS) {
                    val scheme = MaterialTheme.colorScheme
                    SideEffect { lightSchemeRef.set(scheme) }
                }
                UpcPocketTheme(darkMode = DarkMode.DARK, preset = ThemePreset.BLUE, uiStyle = UiStyle.LODY_GLASS) {
                    val scheme = MaterialTheme.colorScheme
                    SideEffect { darkSchemeRef.set(scheme) }
                }
            }
        }

        composeRule.waitForIdle()
        val light = checkNotNull(lightSchemeRef.get())
        val dark = checkNotNull(darkSchemeRef.get())

        assertEquals(Color(0xFFF2F2F4).value, light.surface.value)
        assertEquals(Color.White.value, light.surfaceContainerLow.value)
        assertEquals(Color(0xFF111113).value, dark.surface.value)
        assertEquals(Color(0xFF1C1C1E).value, dark.surfaceContainerLow.value)
        assertTrue(contrastRatio(light.onSurface, light.surface) >= 12f)
        assertTrue(contrastRatio(light.onSurfaceVariant, light.surface) >= 4.5f)
        assertTrue(contrastRatio(dark.onSurface, dark.surface) >= 16f)
        assertTrue(contrastRatio(dark.onSurfaceVariant, dark.surfaceContainerLow) >= 7f)
    }

    @Test
    @Config(sdk = [31], qualifiers = "w400dp-h900dp")
    fun lodyGlassFloatingChromeWorksOnApi31Fallback() = verifyLodyGlassChromeComposition()

    @Test
    @Config(sdk = [35], qualifiers = "w400dp-h900dp")
    fun lodyGlassFloatingChromeWorksOnApi35() = verifyLodyGlassChromeComposition()

    @OptIn(ExperimentalMaterial3Api::class)
    private fun verifyLodyGlassChromeComposition() {
        var backClicks = 0
        var fabClicks = 0
        var menuClicks = 0

        composeRule.setContent {
            var menuExpanded by remember { mutableStateOf(false) }
            CompositionLocalProvider(LocalUiStyle provides UiStyle.LODY_GLASS) {
                UpcPocketTheme(darkMode = DarkMode.DARK, preset = ThemePreset.BLUE, uiStyle = UiStyle.LODY_GLASS) {
                    GlassEnvironment {
                        LodyGlassScaffold(
                            topBar = {
                                GlassTopAppBar(
                                    title = { Text("晶透顶栏") },
                                    navigationIcon = {
                                        IconButton(onClick = { backClicks++ }) {
                                            Icon(CampusIcons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                                        }
                                    },
                                    actions = {
                                        Box {
                                            IconButton(onClick = { menuExpanded = true }) {
                                                Icon(CampusIcons.Filled.MoreVert, contentDescription = "更多")
                                            }
                                            GlassDropdownMenu(
                                                expanded = menuExpanded,
                                                onDismissRequest = { menuExpanded = false },
                                            ) {
                                                GlassDropdownMenuItem(
                                                    text = { Text("菜单项") },
                                                    onClick = {
                                                        menuClicks++
                                                        menuExpanded = false
                                                    },
                                                )
                                            }
                                        }
                                    },
                                )
                            },
                            floatingActionButton = {
                                GlassFloatingActionButton(onClick = { fabClicks++ }) {
                                    Icon(CampusIcons.Filled.Add, contentDescription = "新建")
                                }
                            },
                        ) { padding ->
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(padding),
                            ) {
                                GlassTopAppBar(title = { Text("无图标顶栏") })
                                GlassCard { Text("卡片内容") }
                                Box(Modifier.lodyFloatingCapsule().padding(8.dp)) {
                                    Text("胶囊标签")
                                }
                                TextButton(onClick = { menuExpanded = true }) {
                                    Text("打开菜单")
                                }
                            }
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithText("晶透顶栏").assertIsDisplayed()
        composeRule.onNodeWithText("无图标顶栏").assertIsDisplayed()
        composeRule.onNodeWithText("卡片内容").assertIsDisplayed()
        composeRule.onNodeWithText("胶囊标签").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("返回").performClick()
        composeRule.onNodeWithContentDescription("新建").performClick()
        composeRule.onNodeWithContentDescription("更多").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("菜单项").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(1, backClicks)
        assertEquals(1, fabClicks)
        assertEquals(1, menuClicks)
    }

    @Test
    @Config(sdk = [31])
    fun fontFamilyAppliesToAllTypographySlotsWithSerifDefault() {
        val m3Serif = AtomicReference<androidx.compose.material3.Typography?>(null)
        val m3System = AtomicReference<androidx.compose.material3.Typography?>(null)
        val upcSerif = AtomicReference<androidx.compose.material3.Typography?>(null)
        val upcSystem = AtomicReference<androidx.compose.material3.Typography?>(null)

        val expectedSerif = AppFontFamily.SERIF.toComposeFontFamily()
        assertNotEquals(FontFamily.Default, expectedSerif)
        assertNotEquals(FontFamily.Serif, expectedSerif)
        assertTrue(expectedSerif is FontListFontFamily)
        assertEquals(4, (expectedSerif as FontListFontFamily).fonts.size)

        composeRule.setContent {
            UpcPocketTheme(darkMode = DarkMode.LIGHT, preset = ThemePreset.BLUE, uiStyle = UiStyle.MATERIAL3) {
                val t = MaterialTheme.typography
                SideEffect { m3Serif.set(t) }
                Column {
                    Text("衬线 Regular 123", fontWeight = FontWeight.Normal)
                    Text("衬线 Medium 456", fontWeight = FontWeight.Medium)
                    Text("衬线 SemiBold 789", fontWeight = FontWeight.SemiBold)
                    Text("衬线 Bold UPC", fontWeight = FontWeight.Bold)
                }
            }
            UpcPocketTheme(
                darkMode = DarkMode.LIGHT,
                preset = ThemePreset.BLUE,
                uiStyle = UiStyle.MATERIAL3,
                fontFamily = AppFontFamily.SYSTEM,
            ) {
                val t = MaterialTheme.typography
                SideEffect { m3System.set(t) }
            }
            UpcPocketTheme(darkMode = DarkMode.LIGHT, preset = ThemePreset.BLUE, uiStyle = UiStyle.UPC) {
                val t = MaterialTheme.typography
                SideEffect { upcSerif.set(t) }
            }
            UpcPocketTheme(
                darkMode = DarkMode.LIGHT,
                preset = ThemePreset.BLUE,
                uiStyle = UiStyle.UPC,
                fontFamily = AppFontFamily.SYSTEM,
            ) {
                val t = MaterialTheme.typography
                SideEffect { upcSystem.set(t) }
            }
        }

        composeRule.waitForIdle()
        fun allFamilies(t: androidx.compose.material3.Typography): List<FontFamily?> = listOf(
            t.displayLarge.fontFamily,
            t.displayMedium.fontFamily,
            t.displaySmall.fontFamily,
            t.headlineLarge.fontFamily,
            t.headlineMedium.fontFamily,
            t.headlineSmall.fontFamily,
            t.titleLarge.fontFamily,
            t.titleMedium.fontFamily,
            t.titleSmall.fontFamily,
            t.bodyLarge.fontFamily,
            t.bodyMedium.fontFamily,
            t.bodySmall.fontFamily,
            t.labelLarge.fontFamily,
            t.labelMedium.fontFamily,
            t.labelSmall.fontFamily,
        )
        assertEquals(List(15) { expectedSerif }, allFamilies(m3Serif.get()!!))
        assertEquals(List(15) { FontFamily.Default }, allFamilies(m3System.get()!!))
        assertEquals(List(15) { expectedSerif }, allFamilies(upcSerif.get()!!))
        assertEquals(List(15) { FontFamily.Default }, allFamilies(upcSystem.get()!!))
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

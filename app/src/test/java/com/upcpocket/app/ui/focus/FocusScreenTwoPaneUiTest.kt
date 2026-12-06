package com.upcpocket.app.ui.focus

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.focus.FocusService
import com.upcpocket.app.plugin.ui.LocalDockClearance
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.AdaptiveLayoutInfo
import com.upcpocket.app.ui.components.LocalAdaptiveLayoutInfo
import com.upcpocket.app.ui.components.WindowWidthClass
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UpcPocketTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1024dp-h640dp", application = Application::class)
class FocusScreenTwoPaneUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `two-pane focus screen vertically centers left timer column`() {
        val tabletAdaptive = AdaptiveLayoutInfo(
            widthDp = 1024.dp,
            heightDp = 640.dp,
            widthClass = WindowWidthClass.EXPANDED,
        )
        val service = FocusService(rule.activity.applicationContext) {
            PendingIntent.getActivity(
                rule.activity,
                0,
                Intent(rule.activity, ComponentActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        }

        rule.setContent {
            CompositionLocalProvider(
                LocalUiStyle provides UiStyle.UPC,
                LocalAdaptiveLayoutInfo provides tabletAdaptive,
                LocalPluginPageActive provides false,
                LocalDockClearance provides 0.dp,
            ) {
                UpcPocketTheme(uiStyle = UiStyle.UPC) {
                    FocusScreen(service = service)
                }
            }
        }

        rule.waitForIdle()
        val dialBounds = rule.onNodeWithText("25:00").getUnclippedBoundsInRoot()
        val tagHeaderBounds = rule.onNodeWithText("标签").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected centered left timer dial (${dialBounds.top}) to sit well below top-aligned right pane header (${tagHeaderBounds.top})",
            dialBounds.top - tagHeaderBounds.top >= 80.dp,
        )
    }
}

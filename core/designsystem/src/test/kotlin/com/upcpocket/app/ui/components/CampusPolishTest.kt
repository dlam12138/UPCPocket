package com.upcpocket.app.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31])
class CampusPolishTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun concentricCornerRadiusSubtractsPaddingAndRespectsFloor() {
        assertEquals(8.dp, concentricCornerRadius(outer = 20.dp, padding = 12.dp))
        assertEquals(12.dp, concentricCornerRadius(outer = 28.dp, padding = 16.dp))
        assertEquals(4.dp, concentricCornerRadius(outer = 12.dp, padding = 16.dp))
        assertEquals(8.dp, concentricCornerRadius(outer = 20.dp, padding = 16.dp, minRadius = 8.dp))
    }

    @Test
    fun tabularNumsSetsTnumFontFeature() {
        val style = TextStyle(fontSize = 18.sp).tabularNums()
        assertEquals("tnum", style.fontFeatureSettings)
    }

    @Test
    fun skeletonAndNumericTextRenderAndSettle() {
        rule.setContent {
            MaterialTheme {
                CampusSkeletonCardList(itemCount = 2, contentDescription = "加载测试列表")
                CampusNumericText(text = "128.50", style = MaterialTheme.typography.titleMedium)
            }
        }
        rule.onNodeWithContentDescription("加载测试列表").assertIsDisplayed()
        rule.onNodeWithText("128.50").assertIsDisplayed()
    }
}

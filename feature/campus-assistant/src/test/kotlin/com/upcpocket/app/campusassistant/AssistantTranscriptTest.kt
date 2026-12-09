package com.upcpocket.app.campusassistant

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], qualifiers = "w360dp-h640dp")
class AssistantTranscriptTest {
    private val normalMotion = object : MotionDurationScale { override val scaleFactor = 1f }
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = normalMotion)

    @Test fun boundariesKeepCombiningMarksAndEmojiTogether() {
        val text = "中e\u0301👩‍💻a"
        val offsets = assistantGraphemeBoundaries(text)
        assertEquals(listOf(0, 1, 3, 8, 9), offsets)
        assertEquals(listOf("中", "e\u0301", "👩‍💻", "a"), offsets.zipWithNext { a, b -> text.substring(a, b) })
    }

    @Test fun userScrollStopResumesOnlyAtBottom() {
        assertEquals(AssistantFollowState.Following, assistantFollowAfterUserScroll(atBottom = true))
        assertEquals(AssistantFollowState.ReadingHistory, assistantFollowAfterUserScroll(atBottom = false))
    }

    @Test fun readingHistoryFreezesRevealAndFramesAreThrottled() {
        compose.mainClock.autoAdvance = false
        val following = mutableStateOf(false)
        val progress = mutableListOf<Pair<Long, Int>>()
        compose.setContent {
            MaterialTheme {
                AssistantAnimatedInline(AnnotatedString("这是一个足够长的渐显测试，包含组合字符 e\u0301 与 emoji 👩‍💻。"),
                    MaterialTheme.typography.bodyMedium, reveal = true, following = following.value,
                    flushRevision = 0, onProgress = { progress += compose.mainClock.currentTime to it },
                    onRevealFinished = {})
            }
        }
        compose.mainClock.advanceTimeBy(160)
        compose.runOnIdle { assertTrue(progress.isEmpty()); following.value = true }
        // Let the changed following state recompose and install its frame-driven effect before
        // advancing each animation frame. A single large jump can precede effect installation.
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        repeat(40) { compose.mainClock.advanceTimeByFrame() }
        compose.runOnIdle {
            assertTrue("Expected multiple reveal frames; got $progress", progress.size >= 2)
            // The final frame may flush sooner; intermediate structure updates are throttled.
            assertTrue(progress.zipWithNext().dropLast(1).all { (a, b) -> b.first - a.first >= 33 })
            assertTrue(progress.zipWithNext().all { (a, b) -> b.second >= a.second })
        }
    }
}

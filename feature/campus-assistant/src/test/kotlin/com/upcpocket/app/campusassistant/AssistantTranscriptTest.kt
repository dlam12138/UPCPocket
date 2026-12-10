package com.upcpocket.app.campusassistant

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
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

    @Test fun disclosureKeepsTitleAtSamePositionWhileReadingHistory() {
        val expanded = mutableStateOf(false)
        lateinit var list: LazyListState
        lateinit var anchor: AssistantDisclosureAnchor
        compose.setContent {
            list = rememberLazyListState(initialFirstVisibleItemIndex = 5)
            anchor = rememberAssistantDisclosureAnchor(list, "session")
            MaterialTheme {
                LazyColumn(Modifier.height(240.dp), state = list, reverseLayout = true) {
                    repeat(24) { index ->
                        if (index == 7) item(key = "reasoning") {
                            Column {
                                AssistantDisclosureButton(expanded.value, onToggle = {
                                    anchor.toggle("reasoning") { expanded.value = !expanded.value }
                                }) { Text("思考过程") }
                                if (expanded.value) Spacer(Modifier.height(72.dp))
                            }
                        } else item(key = "message-$index") { Spacer(Modifier.height(40.dp)) }
                    }
                }
            }
        }

        fun titleOffset(): Int {
            val item = list.layoutInfo.visibleItemsInfo.first { it.key == "reasoning" }
            return item.offset + item.size
        }

        val initialOffset = compose.runOnIdle { titleOffset() }
        repeat(2) {
            compose.onNodeWithText("思考过程").performClick()
            compose.runOnIdle {
                anchor.restoreBeforeDraw()
                assertEquals(initialOffset, titleOffset())
            }
        }
    }
}

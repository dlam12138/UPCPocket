package com.upcpocket.app.lostfound

import android.app.Application
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.lostfound.ui.LostFoundComposeScreen
import com.upcpocket.app.lostfound.ui.LostFoundDetailScreen
import com.upcpocket.app.lostfound.ui.LostFoundFeedContent
import com.upcpocket.app.ui.theme.UpcPocketTheme
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [31], qualifiers = "w360dp-h800dp", application = Application::class)
class LostFoundUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun samplePosts(): List<LostFoundPost> = listOf(
        LostFoundPost(
            id = "p1",
            type = LostFoundType.LOST,
            title = "寻找黑色雨伞",
            description = "今天上午放在工科楼 B 座门口",
            campus = LostFoundCampus.TANGDAOWAN,
            location = "工科楼 B 座",
            authorNickname = "同学甲",
            images = emptyList(),
            contact = LostFoundContact(LostFoundContactType.WECHAT, "wx_sample_01", "下午有课可留言"),
            status = LostFoundStatus.OPEN,
            likeCount = 5,
            isLiked = false,
            createdAtMillis = 1_700_000_000_000L,
        ),
        LostFoundPost(
            id = "p2",
            type = LostFoundType.FOUND,
            title = "捡到学生证一张",
            description = "请联系核对学号领取",
            campus = LostFoundCampus.GUZHENKOU,
            location = "卓越楼大厅",
            authorNickname = "同学乙",
            images = emptyList(),
            contact = LostFoundContact(LostFoundContactType.QQ, "987654321"),
            status = LostFoundStatus.OPEN,
            likeCount = 12,
            isLiked = true,
            createdAtMillis = 1_700_000_100_000L,
        ),
    )

    @Test
    fun `feed renders staggered cards with author and likes and filters by type`() {
        val store = InMemoryLostFoundStore(samplePosts())
        rule.setContent {
            UpcPocketTheme {
                LostFoundFeedContent(
                    store = store,
                    searchQuery = "",
                    dockClearance = 0.dp,
                    topPadding = 0.dp,
                    onOpenDetail = {},
                    onOpenCompose = {},
                )
            }
        }

        rule.onNodeWithText("寻找黑色雨伞").assertIsDisplayed()
        rule.onNodeWithText("捡到学生证一张").assertIsDisplayed()
        rule.onNodeWithText("同学甲").assertIsDisplayed()
        rule.onNodeWithText("5").assertIsDisplayed()

        rule.onNodeWithTag("lostfound_filter_LOST").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("寻找黑色雨伞").assertIsDisplayed()
        rule.onNodeWithText("捡到学生证一张").assertDoesNotExist()
    }

    @Test
    fun `detail screen displays independent contact card and has no comments section`() {
        val store = InMemoryLostFoundStore(samplePosts())
        store.selectPost("p1")

        rule.setContent {
            UpcPocketTheme {
                LostFoundDetailScreen(
                    store = store,
                    onBack = {},
                )
            }
        }

        rule.onNodeWithText("寻找黑色雨伞").assertIsDisplayed()
        rule.onNodeWithTag("lostfound_contact_section").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("联系方式").assertIsDisplayed()
        rule.onNodeWithText("wx_sample_01").assertIsDisplayed()
        rule.onNodeWithTag("lostfound_copy_contact").assertIsDisplayed()

        // 严格确认没有任何评论功能
        assertTrue(rule.onAllNodesWithText("评论", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `compose screen validates required title and contact and submits successfully`() {
        val store = InMemoryLostFoundStore(emptyList())
        var returned = false

        rule.setContent {
            UpcPocketTheme {
                LostFoundComposeScreen(
                    store = store,
                    defaultCampus = { LostFoundCampus.TANGDAOWAN },
                    onBack = { returned = true },
                )
            }
        }

        // 未填标题直接发布应提示错误
        rule.onNodeWithTag("lostfound_submit_button").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("lostfound_compose_error").assertIsDisplayed()

        rule.onNodeWithTag("lostfound_title_input").performTextInput("捡到蓝牙耳机")
        rule.onNodeWithTag("lostfound_contact_input").performTextInput("wx_finder_99")
        rule.onNodeWithTag("lostfound_submit_button").performClick()
        rule.waitForIdle()

        assertTrue(returned)
        assertEquals(1, store.currentPosts.size)
        assertEquals("wx_finder_99", store.currentPosts.first().contact.value)
    }

    private class InMemoryLostFoundStore(initial: List<LostFoundPost>) : LostFoundStore {
        private val postsFlow = MutableStateFlow(initial)
        private val selectedFlow = MutableStateFlow<String?>(null)
        private val nicknameFlow = MutableStateFlow("小石子同学")

        val currentPosts: List<LostFoundPost> get() = postsFlow.value
        override val posts: Flow<List<LostFoundPost>> = postsFlow
        override val selectedPostId: StateFlow<String?> = selectedFlow
        override val lastAuthorNickname: StateFlow<String> = nicknameFlow

        override fun selectPost(postId: String?) {
            selectedFlow.value = postId
        }

        override fun observePost(postId: String): Flow<LostFoundPost?> =
            postsFlow.map { list -> list.firstOrNull { it.id == postId } }

        override suspend fun createPost(
            input: NewLostFoundPostInput,
            imageUris: List<Uri>,
        ): Result<LostFoundPost> {
            val created = LostFoundPost(
                id = "created-${postsFlow.value.size + 1}",
                type = input.type,
                title = input.title.trim(),
                description = input.description.trim(),
                campus = input.campus,
                location = input.location.trim(),
                authorNickname = input.authorNickname.trim().ifBlank { "小石子同学" },
                images = emptyList(),
                contact = input.contact,
                status = LostFoundStatus.OPEN,
                likeCount = 0,
                isLiked = false,
                createdAtMillis = System.currentTimeMillis(),
            )
            postsFlow.value = listOf(created) + postsFlow.value
            return Result.success(created)
        }

        override suspend fun toggleLike(postId: String) = Unit
        override suspend fun setStatus(postId: String, status: LostFoundStatus) = Unit
        override suspend fun deletePost(postId: String) = Unit
        override fun resolveImageFile(fileName: String): File? = null
    }
}

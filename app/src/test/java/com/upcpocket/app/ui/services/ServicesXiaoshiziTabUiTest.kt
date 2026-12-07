package com.upcpocket.app.ui.services

import android.app.Application
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.upcpocket.app.lostfound.LostFoundCampus
import com.upcpocket.app.lostfound.LostFoundContact
import com.upcpocket.app.lostfound.LostFoundContactType
import com.upcpocket.app.lostfound.LostFoundPost
import com.upcpocket.app.lostfound.LostFoundStatus
import com.upcpocket.app.lostfound.LostFoundStore
import com.upcpocket.app.lostfound.LostFoundType
import com.upcpocket.app.lostfound.NewLostFoundPostInput
import com.upcpocket.app.plugin.ui.LocalDockClearance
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
class ServicesXiaoshiziTabUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `services screen switches between official services and xiaoshizi lost found feed`() {
        val fakeStore = FakeLostFoundStore(
            listOf(
                LostFoundPost(
                    id = "post-1",
                    type = LostFoundType.FOUND,
                    title = "南堂 203 捡到校园卡",
                    description = "白色卡套",
                    campus = LostFoundCampus.TANGDAOWAN,
                    location = "南堂 203",
                    authorNickname = "热心同学",
                    images = emptyList(),
                    contact = LostFoundContact(LostFoundContactType.WECHAT, "upc_helper"),
                    status = LostFoundStatus.OPEN,
                    likeCount = 3,
                    isLiked = false,
                    createdAtMillis = 1_700_000_000_000L,
                ),
            ),
        )
        var openedDetailId: String? = null
        var openedCompose = false

        rule.setContent {
            UpcPocketTheme {
                CompositionLocalProvider(LocalDockClearance provides 0.dp) {
                    ServicesScreen(
                        entries = emptyList(),
                        pinnedServiceIds = emptySet(),
                        onTogglePin = {},
                        onOpenRoute = {},
                        onOpenOfficialWeb = {},
                        lostFoundStore = fakeStore,
                        onOpenLostFoundDetail = { openedDetailId = it },
                        onOpenLostFoundCompose = { openedCompose = true },
                    )
                }
            }
        }

        // 默认选中「校园官方服务」
        rule.onNodeWithText("校园官方服务").assertIsDisplayed()
        rule.onNodeWithText("小石子").assertIsDisplayed()
        rule.onNodeWithText("学习平台").assertIsDisplayed()

        // 切换到「小石子」栏目
        rule.onNodeWithTag("services_tab_xiaoshizi").performClick()
        rule.waitForIdle()

        rule.onNodeWithText("失物招领").assertIsDisplayed()
        rule.onNodeWithText("南堂 203 捡到校园卡").assertIsDisplayed()
        rule.onNodeWithText("热心同学").assertIsDisplayed()

        // 点击发布按钮和推文卡片回调正确
        rule.onNodeWithTag("lostfound_compose_button").performClick()
        rule.runOnIdle { assertTrue(openedCompose) }

        rule.onNodeWithTag("lostfound_card_post-1").performClick()
        rule.runOnIdle { assertEquals("post-1", openedDetailId) }

        // 切回「校园官方服务」
        rule.onNodeWithTag("services_tab_official").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("学习平台").assertIsDisplayed()
    }

    private class FakeLostFoundStore(initialPosts: List<LostFoundPost>) : LostFoundStore {
        private val postsFlow = MutableStateFlow(initialPosts)
        private val selectedFlow = MutableStateFlow<String?>(null)
        private val nicknameFlow = MutableStateFlow("小石子同学")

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
        ): Result<LostFoundPost> = Result.failure(UnsupportedOperationException())

        override suspend fun toggleLike(postId: String) = Unit
        override suspend fun setStatus(postId: String, status: LostFoundStatus) = Unit
        override suspend fun deletePost(postId: String) = Unit
        override fun resolveImageFile(fileName: String): File? = null
    }
}

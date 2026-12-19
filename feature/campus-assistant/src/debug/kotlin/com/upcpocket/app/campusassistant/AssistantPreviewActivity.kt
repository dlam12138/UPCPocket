package com.upcpocket.app.campusassistant

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.ThemePreset
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.mcp.AccessDecision
import com.upcpocket.app.mcp.AccessGuard
import com.upcpocket.app.mcp.CacheState
import com.upcpocket.app.mcp.ToolDefinition
import com.upcpocket.app.mcp.ToolRegistry
import com.upcpocket.app.mcp.ToolScheduler
import com.upcpocket.app.platform.crypto.ByteCrypto
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.plugin.ui.PluginPageHost
import com.upcpocket.app.plugin.ui.PluginRouteId
import com.upcpocket.app.ui.components.GlassEnvironment
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UpcPocketTheme
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Debug-only README screenshot preview for 小石子 ([AssistantScreen]).
 * Seeds a non-personal synthetic conversation with a verified curriculum.plan card;
 * no network calls, real credentials, or school accounts are ever touched.
 */
class AssistantPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
        val dark = intent.getBooleanExtra("dark", true)
        val uiStyle = intent.getStringExtra("style")
            ?.let { name -> UiStyle.entries.firstOrNull { it.name == name } }
            ?: UiStyle.LODY_GLASS
        val preset = intent.getStringExtra("preset")
            ?.let { name -> ThemePreset.entries.firstOrNull { it.name == name } }
            ?: ThemePreset.BLUE

        val previewDir = File(cacheDir, "readme-assistant-preview").apply {
            deleteRecursively()
            mkdirs()
        }
        val passthroughCrypto = object : ByteCrypto {
            override fun encrypt(plain: ByteArray): ByteArray = plain.copyOf()
            override fun decrypt(stored: ByteArray): ByteArray = stored.copyOf()
        }
        val configStore = CampusAssistantConfigStore(File(previewDir, "llm-config.enc"), passthroughCrypto)
        val conversationStore = ConversationStore(File(previewDir, "conversations.enc"), passthroughCrypto)

        val convId = "readme-preview-conv-1"
        val queriedAt = Instant.now().toString()
        val planCardData = buildJsonObject {
            put("majorName", "计算机科学与技术")
            put("cohort", "2026")
            put("graduationMinCredits", "166")
            put("totalMatched", 3)
            put("returnedCount", 3)
            put("truncated", false)
            put("checkedOn", "2026-12-02")
            put("sourceTitle", "2026级本科培养方案（公开版）")
            put(
                "courses",
                buildJsonArray {
                    add(buildJsonObject {
                        put("courseCode", "CST220311020")
                        put("courseName", "数据结构与算法")
                        put("credits", "4")
                        put("semesterRaw", "3")
                        put("required", true)
                    })
                    add(buildJsonObject {
                        put("courseCode", "CST220311040")
                        put("courseName", "操作系统原理")
                        put("credits", "3.5")
                        put("semesterRaw", "4")
                        put("required", true)
                    })
                    add(buildJsonObject {
                        put("courseCode", "CST220311080")
                        put("courseName", "毕业设计")
                        put("credits", "8")
                        put("semesterRaw", "8")
                        put("required", true)
                    })
                },
            )
        }
        val toolCard = ChatToolCard(
            index = 0,
            toolId = "curriculum.plan",
            arguments = buildJsonObject {
                put("majorId", "2026-computer-a1b2c3d4")
                put("cohort", "2026")
            },
            kind = "value",
            data = planCardData,
            source = ChatToolSource(
                id = "curriculum.plan.2026",
                link = null,
                coverage = "公开培养方案离线快照（示例）",
                queriedAt = queriedAt,
                cacheState = CacheState.VERSIONED_ASSET.name,
            ),
        )
        val conversation = ChatConversation(
            id = convId,
            title = "2026 级计算机毕业学分要求",
            containsPersonal = false,
            updatedAtEpochMillis = System.currentTimeMillis(),
            messages = listOf(
                ChatMessage(
                    role = "user",
                    content = "帮我查一下 2026 级计算机科学与技术的毕业最低学分和核心必修课（示例查询）",
                ),
                ChatMessage(
                    role = "assistant",
                    content = """
根据离线公开培养方案（示例数据），**2026 级计算机科学与技术（普通本科）** 毕业最低学分要求为 **166 学分**。

### 核心必修课摘录

| 课程名称 | 学期 | 学分 |
| --- | --- | --- |
| 数据结构与算法 | 第 3 学期 | 4.0 |
| 操作系统原理 | 第 4 学期 | 3.5 |
| 毕业设计 | 第 8 学期 | 8.0 |

> 以上为 README 演示用合成对话，实际学分与课程安排请以教务处最新公开原文为准。
                    """.trimIndent(),
                    reasoning = "用户询问 2026 级计算机科学与技术毕业要求，先离线调用公开培养方案查询工具并整理核心课程表。",
                    cards = listOf(toolCard),
                    usage = TokenUsage(prompt = 412L, completion = 186L, total = 598L),
                    reasoningSeconds = 2L,
                    usageModel = "deepseek-reasoner",
                ),
            ),
        )
        val ticket = conversationStore.revision()
        conversationStore.save(conversation, ticket)
        conversationStore.saveRuntimePreferences(
            AssistantRuntimePreferences(
                localOnly = true,
                activeId = convId,
                choices = mapOf(
                    convId to AssistantRuntimeChoice(
                        modelId = "deepseek-reasoner",
                        thinkingLevel = ThinkingLevel.MEDIUM.name,
                        origin = null,
                    ),
                ),
            ),
            conversationStore.revision(),
        )

        val registry = ToolRegistry(emptyList())
        val guard = object : AccessGuard {
            override suspend fun capture(definition: ToolDefinition, arguments: JsonObject) = AccessDecision.Allowed(Unit)
            override suspend fun isCurrent(proof: Any) = true
        }
        val scheduler = ToolScheduler(registry, guard)
        val identity = MutableStateFlow(AssistantIdentity(null, 0, false))
        val host = object : PluginPageHost {
            override fun open(route: PluginRouteId) = Unit
            override fun back() = finish()
        }

        setContentView(ComposeView(this).apply { setContent {
            CompositionLocalProvider(
                LocalUiStyle provides uiStyle,
                LocalPluginPageActive provides true,
            ) {
                UpcPocketTheme(
                    darkMode = if (dark) DarkMode.DARK else DarkMode.LIGHT,
                    preset = preset,
                    uiStyle = uiStyle,
                ) {
                    val lightBars = MaterialTheme.colorScheme.surface.luminance() > 0.5f
                    LaunchedEffect(lightBars) {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = lightBars
                            isAppearanceLightNavigationBars = lightBars
                        }
                    }
                    GlassEnvironment {
                        AssistantScreen(
                            store = configStore,
                            registry = registry,
                            scheduler = scheduler,
                            accountChanges = identity,
                            host = host,
                            onConfirmMeter = {},
                            onClearMeter = {},
                            onResetMeter = {},
                            meterDirectory = null,
                            cards = AssistantCards(),
                            libraryDirectory = null,
                            isIdentityCurrent = { true },
                            conversationStoreOverride = conversationStore,
                        )
                    }
                }
            }
        } })
    }
}

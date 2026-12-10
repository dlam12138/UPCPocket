package com.upcpocket.app.campusassistant

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal enum class AssistantProvider(val label: String) {
    DeepSeek("DeepSeek"),
    Qwen("通义千问"),
    Custom("自定义"),
    Unconfigured("未配置"),
}

internal fun assistantProvider(providerId: String?): AssistantProvider = when (providerId) {
    LlmPresets.DEEPSEEK.id -> AssistantProvider.DeepSeek
    LlmPresets.ALIYUN.id -> AssistantProvider.Qwen
    LlmPresets.CUSTOM.id -> AssistantProvider.Custom
    else -> AssistantProvider.Unconfigured
}

@Composable
internal fun AssistantProviderMark(
    provider: AssistantProvider,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val mark = remember(provider) { providerMark(provider) }
    Icon(
        imageVector = mark,
        contentDescription = null,
        modifier = modifier,
        tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun providerMark(provider: AssistantProvider): ImageVector =
    ImageVector.Builder(
        name = provider.name,
        defaultWidth = 22.dp,
        defaultHeight = 22.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            when (provider) {
                AssistantProvider.DeepSeek -> {
                    moveTo(3f, 13f)
                    curveTo(3f, 9f, 7f, 7.5f, 11f, 9f)
                    curveTo(13.5f, 10f, 15f, 12.5f, 16.5f, 12.5f)
                    curveTo(17.5f, 12.5f, 18.5f, 10f, 21f, 9f)
                    curveTo(21.5f, 12f, 20f, 14.5f, 17f, 15.5f)
                    curveTo(15f, 19f, 8.5f, 20f, 5f, 17f)
                    curveTo(3.5f, 16f, 3f, 14.5f, 3f, 13f)
                    moveTo(7f, 12.5f)
                    lineTo(7.1f, 12.5f)
                }
                AssistantProvider.Qwen -> {
                    moveTo(12f, 2.75f)
                    curveTo(13.2f, 8.6f, 15.4f, 10.8f, 21.25f, 12f)
                    curveTo(15.4f, 13.2f, 13.2f, 15.4f, 12f, 21.25f)
                    curveTo(10.8f, 15.4f, 8.6f, 13.2f, 2.75f, 12f)
                    curveTo(8.6f, 10.8f, 10.8f, 8.6f, 12f, 2.75f)
                    close()
                    moveTo(12f, 10f)
                    lineTo(12f, 14f)
                    moveTo(10f, 12f)
                    lineTo(14f, 12f)
                }
                AssistantProvider.Custom -> {
                    moveTo(8f, 7f)
                    lineTo(3f, 12f)
                    lineTo(8f, 17f)
                    moveTo(16f, 7f)
                    lineTo(21f, 12f)
                    lineTo(16f, 17f)
                    moveTo(13.5f, 7f)
                    lineTo(10.5f, 17f)
                }
                AssistantProvider.Unconfigured -> {
                    moveTo(12f, 3f)
                    lineTo(21f, 8f)
                    lineTo(21f, 16f)
                    lineTo(12f, 21f)
                    lineTo(3f, 16f)
                    lineTo(3f, 8f)
                    close()
                    moveTo(9f, 12f)
                    lineTo(15f, 12f)
                }
            }
        }
    }.build()

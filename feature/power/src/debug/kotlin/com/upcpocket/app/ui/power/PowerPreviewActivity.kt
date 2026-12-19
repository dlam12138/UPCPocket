package com.upcpocket.app.ui.power

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.upcpocket.app.data.power.PowerCampus
import com.upcpocket.app.data.power.PowerSnapshot
import com.upcpocket.app.data.power.TangdaowanMeterKind
import com.upcpocket.app.designsystem.DarkMode
import com.upcpocket.app.designsystem.ThemePreset
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.ui.components.CampusButton
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusIconButton
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassEnvironment
import com.upcpocket.app.ui.components.tabularNums
import com.upcpocket.app.ui.theme.LocalUiStyle
import com.upcpocket.app.ui.theme.UpcPocketTheme
import com.upcpocket.app.ui.theme.appScaffoldContainerColor

/**
 * Debug-only README screenshot preview for the Tangdaowan electricity screen.
 * Uses the real power UI components with strictly synthetic demo readings (no network).
 */
class PowerPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
        val dark = intent.getBooleanExtra("dark", false)
        val uiStyle = intent.getStringExtra("style")
            ?.let { name -> UiStyle.entries.firstOrNull { it.name == name } }
            ?: UiStyle.MATERIAL3
        val preset = intent.getStringExtra("preset")
            ?.let { name -> ThemePreset.entries.firstOrNull { it.name == name } }
            ?: ThemePreset.BLUE

        setContentView(ComposeView(this).apply { setContent {
            CompositionLocalProvider(LocalUiStyle provides uiStyle) {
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
                        PowerPreviewContent(onBack = ::finish)
                    }
                }
            }
        } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PowerPreviewContent(onBack: () -> Unit) {
    val now = System.currentTimeMillis()
    val roomSnapshot = PowerSnapshot(
        building = "14号楼(14)",
        room = "308",
        kwh = "128.4",
        fetchedAt = now,
        campus = PowerCampus.TANGDAOWAN,
    )
    val trend = listOf(148.2f, 144.6f, 141.0f, 136.8f, 132.5f, 128.4f)
    val labels = listOf("6天前", "5天前", "4天前", "3天前", "昨天", "今天")
    val primary = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Scaffold(
        containerColor = appScaffoldContainerColor(),
        topBar = {
            CampusTopAppBar(
                title = { Text("电费") },
                navigationIcon = {
                    CampusIconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CampusFilterChip(selected = true, onClick = {}, label = { Text("唐岛湾") })
                CampusFilterChip(selected = false, onClick = {}, label = { Text("古镇口西区") })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MeterSummaryTile(
                    title = TangdaowanMeterKind.ROOM.label,
                    value = "128.4 度",
                    subtitle = "14号楼 · 308",
                    modifier = Modifier.weight(1f),
                    selected = true,
                    onClick = {},
                )
                MeterSummaryTile(
                    title = TangdaowanMeterKind.AC.label,
                    value = "64.2 度",
                    subtitle = "14号楼空调 · 308",
                    modifier = Modifier.weight(1f),
                    selected = false,
                    onClick = {},
                )
            }
            CampusOutlinedButton(
                onClick = {},
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("寝室电量楼号 14号楼(14)") }
            CampusOutlinedButton(
                onClick = {},
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("房间 308") }
            CampusButton(
                onClick = {},
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("查询寝室电量") }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CampusTextButton(onClick = {}) { Text("清除本表输入与读数") }
                CampusTextButton(onClick = {}) { Text("学校电量页面") }
            }
            PowerResultCard(
                snapshot = roomSnapshot,
                loading = false,
                error = null,
                meterLabel = TangdaowanMeterKind.ROOM.label,
                deltaSummary = "较上次减少 4.1 度（日均约 4.0 度）",
            )
            GlassCard(Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "寝室电量查询趋势",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "近 6 次",
                            style = MaterialTheme.typography.labelSmall.tabularNums(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Canvas(modifier = Modifier.fillMaxWidth().height(132.dp)) {
                        val minVal = trend.minOrNull()!! - 6f
                        val maxVal = trend.maxOrNull()!! + 4f
                        val range = (maxVal - minVal).coerceAtLeast(1f)
                        val padX = 12.dp.toPx()
                        val padY = 12.dp.toPx()
                        val plotW = size.width - padX * 2f
                        val plotH = size.height - padY * 2f
                        for (i in 0..2) {
                            val y = padY + plotH * (i / 2f)
                            drawLine(gridColor, Offset(padX, y), Offset(size.width - padX, y), strokeWidth = 1.dp.toPx())
                        }
                        val pts = trend.mapIndexed { idx, v ->
                            val x = padX + plotW * (idx.toFloat() / trend.lastIndex)
                            val y = padY + plotH * (1f - (v - minVal) / range)
                            Offset(x, y)
                        }
                        val line = Path().apply {
                            moveTo(pts.first().x, pts.first().y)
                            pts.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        val fill = Path().apply {
                            addPath(line)
                            lineTo(pts.last().x, padY + plotH)
                            lineTo(pts.first().x, padY + plotH)
                            close()
                        }
                        drawPath(
                            fill,
                            brush = Brush.verticalGradient(
                                colors = listOf(primary.copy(alpha = 0.24f), Color.Transparent),
                                startY = padY,
                                endY = padY + plotH,
                            ),
                        )
                        drawPath(
                            line,
                            color = primary,
                            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                        pts.forEach { p ->
                            drawCircle(primary, radius = 3.5.dp.toPx(), center = p)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        labels.forEach { label ->
                            Text(
                                label,
                                style = MaterialTheme.typography.labelSmall.tabularNums(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

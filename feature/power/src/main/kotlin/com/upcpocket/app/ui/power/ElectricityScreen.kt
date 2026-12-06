package com.upcpocket.app.ui.power

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import com.upcpocket.app.ui.components.GlassIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.upcpocket.app.data.power.AllPowerCampusPreferenceProvider
import com.upcpocket.app.data.power.PowerCampus
import com.upcpocket.app.data.power.PowerCampusPreference
import com.upcpocket.app.data.power.PowerCampusPreferenceProvider
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.power.PowerService
import com.upcpocket.app.ui.components.campusTitleFocus
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.GlassCard
import kotlinx.coroutines.delay

/**
 * 「电费」页。
 *
 * 常用校区为“全部校区”时展示唐岛湾与古镇口西区本科生两个原生查询入口；
 * 常用校区为单一校区时直接展示该校区的原生查询表单，并可在页面内临时切换。
 * 两个校区各自独立加载楼号与查询，互不干扰。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ElectricityScreen(
    service: PowerService,
    onBack: () -> Unit,
    onOpenTangdaowan: () -> Unit,
    onOpenGuzhenkou: () -> Unit,
    preferredCampus: PowerCampusPreferenceProvider = AllPowerCampusPreferenceProvider,
) {
    val pageScope = rememberCoroutineScope()
    val campusPreferenceFlow = remember(preferredCampus) { preferredCampus.preferredCampus() }
    val campusPreference by campusPreferenceFlow
        .collectAsStateWithLifecycle(initialValue = PowerCampusPreference.Unread)
    var showPreferenceLoading by remember { mutableStateOf(false) }
    LaunchedEffect(campusPreference) {
        if (campusPreference is PowerCampusPreference.Unread) {
            delay(150)
            showPreferenceLoading = true
        } else {
            showPreferenceLoading = false
        }
    }

    var campusOverrideName by rememberSaveable { mutableStateOf<String?>(null) }
    val campusOverride = campusOverrideName?.let { name ->
        PowerCampus.entries.firstOrNull { it.name == name }
    }
    val lockedCampus = (campusPreference as? PowerCampusPreference.Selected)?.campus
    val effectiveCampus = campusOverride ?: lockedCampus

    Scaffold(
        containerColor = com.upcpocket.app.ui.theme.appScaffoldContainerColor(),
        topBar = {
            com.upcpocket.app.ui.components.CampusTopAppBar(
                title = {
                    Text(
                        "电费",
                        modifier = Modifier.campusTitleFocus(active = LocalPluginPageActive.current),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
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
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when {
                campusPreference is PowerCampusPreference.Unread -> {
                    if (showPreferenceLoading) CampusPreferenceLoading()
                }

                effectiveCampus == null -> {
                    TangdaowanEntryCard(onOpenTangdaowan)
                    GuzhenkouEntryCard(onOpenGuzhenkou)
                }

                effectiveCampus == PowerCampus.TANGDAOWAN -> {
                    CampusSwitchRow(effectiveCampus) { campusOverrideName = it.name }
                    TangdaowanElectricityContent(service, persistenceScope = pageScope)
                }

                else -> {
                    CampusSwitchRow(effectiveCampus) { campusOverrideName = it.name }
                    GuzhenkouElectricityContent(service, persistenceScope = pageScope)
                }
            }
        }
    }
}

@Composable
private fun TangdaowanEntryCard(onOpenTangdaowan: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("唐岛湾校区", style = MaterialTheme.typography.titleMedium)
            com.upcpocket.app.ui.components.CampusButton(
                onClick = onOpenTangdaowan,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) { Text("查剩余电量") }
        }
    }
}

@Composable
private fun GuzhenkouEntryCard(onOpenGuzhenkou: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("古镇口西区本科生", style = MaterialTheme.typography.titleMedium)
            com.upcpocket.app.ui.components.CampusButton(
                onClick = onOpenGuzhenkou,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) { Text("查剩余电量") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CampusSwitchRow(
    selected: PowerCampus,
    onSelect: (PowerCampus) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PowerCampus.entries.forEach { campus ->
            CampusFilterChip(
                selected = selected == campus,
                onClick = { if (selected != campus) onSelect(campus) },
                label = { Text(campus.label) },
            )
        }
    }
}

@Composable
private fun CampusPreferenceLoading() {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
                "正在读取常用校区…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

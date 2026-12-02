package com.upcpocket.app.curriculum

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.upcpocket.app.ui.components.CampusFilterChip
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusTonalButton
import com.upcpocket.app.ui.components.CampusTopAppBar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassIconButton
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import com.upcpocket.app.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException

internal sealed interface CurriculumShardState {
    data object Idle : CurriculumShardState
    data object Loading : CurriculumShardState
    data class Ready(val shard: CurriculumCollegeShard) : CurriculumShardState
    data object Failed : CurriculumShardState
}

internal sealed interface CurriculumSearchState {
    data object Idle : CurriculumSearchState
    data object Searching : CurriculumSearchState
    data class Results(val items: List<CurriculumMajorEntry>) : CurriculumSearchState
    data object Failed : CurriculumSearchState
}

@Composable
internal fun CurriculumScreen(
    index: CurriculumIndex,
    repository: CurriculumRepository,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current

    var selectedCohortId by rememberSaveable {
        mutableStateOf(index.cohorts.firstOrNull()?.cohort.orEmpty())
    }
    var selectedCollegeId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedMajorEntry by remember { mutableStateOf<CurriculumMajorEntry?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var shardAttempt by rememberSaveable { mutableIntStateOf(0) }
    var searchAttempt by rememberSaveable { mutableIntStateOf(0) }

    val selectedCohort = remember(index, selectedCohortId) {
        index.cohorts.firstOrNull { it.cohort == selectedCohortId } ?: index.cohorts.firstOrNull()
    }
    val selectedCollege = remember(selectedCohort, selectedCollegeId) {
        selectedCollegeId?.let { cid -> selectedCohort?.colleges?.firstOrNull { it.collegeId == cid } }
    }
    val sourceById = remember(index) { index.sources.associateBy { it.sourceId } }

    var shardState by remember { mutableStateOf<CurriculumShardState>(CurriculumShardState.Idle) }
    LaunchedEffect(selectedCollege?.shardFile, shardAttempt) {
        val target = selectedCollege
        if (target == null) {
            shardState = CurriculumShardState.Idle
            return@LaunchedEffect
        }
        shardState = CurriculumShardState.Loading
        shardState = try {
            CurriculumShardState.Ready(repository.loadCollegeShard(target.shardFile))
        } catch (_: IOException) {
            CurriculumShardState.Failed
        }
    }

    var searchState by remember { mutableStateOf<CurriculumSearchState>(CurriculumSearchState.Idle) }
    LaunchedEffect(query, searchAttempt) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchState = CurriculumSearchState.Idle
            return@LaunchedEffect
        }
        searchState = CurriculumSearchState.Searching
        delay(120)
        searchState = try {
            CurriculumSearchState.Results(repository.searchMajors(trimmed, cohortFilter = null))
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            CurriculumSearchState.Failed
        }
    }

    fun navigateUpInNarrow(): Boolean {
        return when {
            selectedMajorEntry != null -> {
                selectedMajorEntry = null
                true
            }
            selectedCollege != null -> {
                selectedCollegeId = null
                true
            }
            else -> false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val isWidePane = maxWidth >= 600.dp && density.fontScale <= 1.25f

        BackHandler(enabled = !isWidePane && (selectedMajorEntry != null || selectedCollege != null)) {
            navigateUpInNarrow()
        }

        val topTitle = when {
            isWidePane -> "公开培养方案"
            selectedMajorEntry != null -> selectedMajorEntry!!.major.majorName
            selectedCollege != null -> "${selectedCohort?.label.orEmpty()} · ${selectedCollege.collegeName}"
            else -> "公开培养方案"
        }

        Scaffold(
            containerColor = appScaffoldContainerColor(),
            topBar = {
                CampusTopAppBar(
                    title = {
                        Text(topTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    navigationIcon = {
                        GlassIconButton(
                            onClick = {
                                if (isWidePane || !navigateUpInNarrow()) {
                                    onBack()
                                }
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    },
                )
            },
        ) { padding ->
            val contentModifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()

            if (isWidePane) {
                Row(contentModifier) {
                    CurriculumMasterPane(
                        index = index,
                        selectedCohort = selectedCohort,
                        selectedCollege = selectedCollege,
                        shardState = shardState,
                        query = query,
                        searchState = searchState,
                        selectedMajorId = selectedMajorEntry?.major?.majorId,
                        onCohortSelect = { cohortId ->
                            selectedCohortId = cohortId
                            selectedCollegeId = null
                        },
                        onCollegeSelect = { cid -> selectedCollegeId = cid },
                        onMajorSelect = { entry ->
                            focus.clearFocus()
                            selectedMajorEntry = entry
                        },
                        onQueryChange = { query = it },
                        onRetryShard = { shardAttempt++ },
                        onRetrySearch = { searchAttempt++ },
                        modifier = Modifier.width(340.dp).fillMaxHeight(),
                    )
                    HorizontalDivider(Modifier.fillMaxHeight().width(1.dp))
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        val activeMajor = selectedMajorEntry
                        if (activeMajor == null) {
                            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    "请在左侧选择年级、学院及专业，查看学分结构与官方培养方案原文。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            MajorCreditDetailView(
                                entry = activeMajor,
                                source = sourceById[activeMajor.major.sourceId],
                                disclaimer = index.disclaimer,
                                onOpenUrl = { url -> openUpcCurriculumUrl(context, url) },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            } else {
                when {
                    selectedMajorEntry != null -> {
                        MajorCreditDetailView(
                            entry = selectedMajorEntry!!,
                            source = sourceById[selectedMajorEntry!!.major.sourceId],
                            disclaimer = index.disclaimer,
                            onOpenUrl = { url -> openUpcCurriculumUrl(context, url) },
                            modifier = contentModifier,
                        )
                    }

                    selectedCollege != null && selectedCohort != null && query.isBlank() -> {
                        CollegeMajorsStepView(
                            cohort = selectedCohort,
                            college = selectedCollege,
                            shardState = shardState,
                            selectedMajorId = null,
                            disclaimer = index.disclaimer,
                            onMajorSelect = { selectedMajorEntry = it },
                            onRetryShard = { shardAttempt++ },
                            modifier = contentModifier,
                        )
                    }

                    else -> {
                        CurriculumMasterPane(
                            index = index,
                            selectedCohort = selectedCohort,
                            selectedCollege = null,
                            shardState = shardState,
                            query = query,
                            searchState = searchState,
                            selectedMajorId = null,
                            onCohortSelect = { cohortId ->
                                selectedCohortId = cohortId
                                selectedCollegeId = null
                            },
                            onCollegeSelect = { cid -> selectedCollegeId = cid },
                            onMajorSelect = { entry ->
                                focus.clearFocus()
                                selectedMajorEntry = entry
                            },
                            onQueryChange = { query = it },
                            onRetryShard = { shardAttempt++ },
                            onRetrySearch = { searchAttempt++ },
                            modifier = contentModifier,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurriculumMasterPane(
    index: CurriculumIndex,
    selectedCohort: CurriculumCohortEntry?,
    selectedCollege: CurriculumCollegeSummary?,
    shardState: CurriculumShardState,
    query: String,
    searchState: CurriculumSearchState,
    selectedMajorId: String?,
    onCohortSelect: (String) -> Unit,
    onCollegeSelect: (String?) -> Unit,
    onMajorSelect: (CurriculumMajorEntry) -> Unit,
    onQueryChange: (String) -> Unit,
    onRetryShard: () -> Unit,
    onRetrySearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()

    Column(modifier) {
        GlassOutlinedTextField(
            value = query,
            onValueChange = {
                onQueryChange(it)
                listState.requestScrollToItem(0)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("curriculum_search_field"),
            label = { Text("跨年级搜索专业、代码或学院") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    GlassIconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "清除搜索")
                    }
                }
            } else {
                null
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        )

        if (query.isNotBlank()) {
            when (searchState) {
                CurriculumSearchState.Idle,
                CurriculumSearchState.Searching,
                -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                }

                CurriculumSearchState.Failed -> Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("搜索培养方案失败")
                        CampusOutlinedButton(onClick = onRetrySearch) { Text("重试") }
                    }
                }

                is CurriculumSearchState.Results -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        state = listState,
                        contentPadding = ListPadding,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "search_summary", contentType = "note") {
                            Text(
                                text = if (searchState.items.isEmpty()) {
                                    "未找到匹配的专业，请尝试专业简称、专业代码或学院名"
                                } else {
                                    "跨年级匹配 ${searchState.items.size} 条结果"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                        items(
                            items = searchState.items,
                            key = { it.major.majorId },
                            contentType = { "major_card" },
                        ) { item ->
                            MajorSummaryCard(
                                entry = item,
                                selected = item.major.majorId == selectedMajorId,
                                showContext = true,
                                onClick = { onMajorSelect(item) },
                            )
                        }
                    }
                }
            }
            return
        }

        // Cohort switcher chips using FlowRow (never truncated!)
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            index.cohorts.forEach { cohort ->
                CampusFilterChip(
                    selected = cohort.cohort == selectedCohort?.cohort,
                    onClick = {
                        onCohortSelect(cohort.cohort)
                        listState.requestScrollToItem(0)
                    },
                    label = { Text(cohort.label) },
                )
            }
        }

        if (selectedCohort == null) return

        // In 2-pane wide mode, show selected college's majors if picked, or allow switching back to college list
        if (selectedCollege != null) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CampusOutlinedButton(onClick = { onCollegeSelect(null) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("全部学院")
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    selectedCollege.collegeName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            CollegeMajorsStepView(
                cohort = selectedCohort,
                college = selectedCollege,
                shardState = shardState,
                selectedMajorId = selectedMajorId,
                disclaimer = index.disclaimer,
                onMajorSelect = onMajorSelect,
                onRetryShard = onRetryShard,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                contentPadding = ListPadding,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "coverage_${selectedCohort.cohort}", contentType = "note") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${selectedCohort.label}覆盖说明",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(
                                selectedCohort.coverageNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                index.disclaimer,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                items(
                    items = selectedCohort.colleges,
                    key = { "${selectedCohort.cohort}_${it.collegeId}" },
                    contentType = { "college_card" },
                ) { college ->
                    val statusHint = if (college.needsReviewCount > 0) {
                        "${college.majorCount} 个专业/方向（其中 ${college.needsReviewCount} 项含待核对备注）"
                    } else {
                        "${college.majorCount} 个专业/方向 · 全部已核对"
                    }
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onCollegeSelect(college.collegeId) },
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(college.collegeName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    statusHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollegeMajorsStepView(
    cohort: CurriculumCohortEntry,
    college: CurriculumCollegeSummary,
    shardState: CurriculumShardState,
    selectedMajorId: String?,
    disclaimer: String,
    onMajorSelect: (CurriculumMajorEntry) -> Unit,
    onRetryShard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (shardState) {
        CurriculumShardState.Idle,
        CurriculumShardState.Loading,
        -> Box(modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(28.dp))
        }

        CurriculumShardState.Failed -> Box(modifier.padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("读取 ${college.collegeName} 培养方案失败")
                CampusOutlinedButton(onClick = onRetryShard) { Text("重试") }
            }
        }

        is CurriculumShardState.Ready -> {
            val majors = shardState.shard.majors
            LazyColumn(
                modifier = modifier,
                contentPadding = ListPadding,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "disclaimer_${college.collegeId}", contentType = "note") {
                    Text(
                        "${cohort.label} · ${college.collegeName}（$disclaimer）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
                items(
                    items = majors,
                    key = { it.majorId },
                    contentType = { "major_card" },
                ) { major ->
                    val entry = CurriculumMajorEntry(
                        cohort = cohort.cohort,
                        cohortLabel = cohort.label,
                        collegeId = college.collegeId,
                        collegeName = college.collegeName,
                        major = major,
                    )
                    MajorSummaryCard(
                        entry = entry,
                        selected = major.majorId == selectedMajorId,
                        showContext = false,
                        onClick = { onMajorSelect(entry) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MajorSummaryCard(
    entry: CurriculumMajorEntry,
    selected: Boolean,
    showContext: Boolean,
    onClick: () -> Unit,
) {
    val major = entry.major
    val gradText = CurriculumCreditFormat.formatValueOrPending(major.graduationMinCredits)
    val verifiedLabel = if (CurriculumCreditFormat.isVerified(major)) "已核对" else "待核对"
    val metaParts = buildList {
        if (showContext) add("${entry.cohortLabel} · ${entry.collegeName}")
        add(major.programType)
        add("毕业要求：$gradText")
        add(verifiedLabel)
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    major.majorName,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    metaParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun MajorCreditDetailView(
    entry: CurriculumMajorEntry,
    source: CurriculumSource?,
    disclaimer: String,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val major = entry.major
    val verified = CurriculumCreditFormat.isVerified(major)
    val gradDisplay = CurriculumCreditFormat.formatValueOrPending(major.graduationMinCredits)
    val pdfUrl = source?.let { buildOfficialPdfPageUrl(it, major.pdfPage) }

    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header overview card
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    major.majorName,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    listOfNotNull(
                        entry.cohortLabel,
                        entry.collegeName,
                        major.programType,
                        major.majorCode?.let { "代码 $it" },
                        major.studyYears?.let { "学制 $it" },
                        major.degreeType,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            "毕业最低总学分",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            gradDisplay,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("curriculum_graduation_credits"),
                        )
                    }
                    Surface(
                        color = if (verified) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer
                        },
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                if (verified) Icons.Default.CheckCircle else Icons.Default.Info,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                if (verified) "Decimal 守恒已核对" else "待核对原文",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
                if (!major.verificationNote.isNullOrBlank()) {
                    Text(
                        "核对说明：${major.verificationNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Additive curriculum modules
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "课程模块学分构成（计入毕业总学分）",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                if (major.additiveModules.isEmpty()) {
                    Text(
                        "暂未提取到标准分模块学分表，请打开官方 PDF 第 ${major.pdfPage} 页查看原文。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    major.additiveModules.forEachIndexed { i, module ->
                        if (i > 0) HorizontalDivider()
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(module.name, style = MaterialTheme.typography.bodyMedium)
                                if (!module.note.isNullOrBlank()) {
                                    Text(
                                        module.note,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Text(
                                CurriculumCreditFormat.formatValueOrPending(module.minCredits),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                    }
                }
            }
        }

        // Non-additive overlapping stats (strictly separate!)
        if (major.nonAdditiveStats.isNotEmpty()) {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "实践教学等重叠统计口径（不计入毕业总学分加和）",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    major.nonAdditiveStats.forEachIndexed { i, stat ->
                        if (i > 0) HorizontalDivider()
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(stat.name, style = MaterialTheme.typography.bodyMedium)
                                if (!stat.note.isNullOrBlank()) {
                                    Text(
                                        stat.note,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Text(
                                CurriculumCreditFormat.formatValueOrPending(stat.credits),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                    }
                }
            }
        }

        // Second classroom separate card
        major.secondClassroom?.let { sc ->
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (sc.includedInTotal) "第二课堂（计入毕业总学分）" else "第二课堂（不计入毕业总学分）",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(sc.ruleText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).padding(end = 12.dp))
                        Text(
                            CurriculumCreditFormat.formatValueOrPending(sc.minCredits),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
            }
        }

        // Track rules & notes
        if (major.trackRules.isNotEmpty() || major.notes.isNotEmpty()) {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "培养方向与修读规则",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    (major.trackRules + major.notes).forEach { line ->
                        Text("• $line", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Official PDF jump & source traceability
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "官方培养方案原文定位",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                if (source != null) {
                    Text(
                        buildString {
                            append("来源文本：${source.title}\n")
                            append("PDF 物理页码：第 ${major.pdfPage} 页")
                            major.printedPage?.let { append("（方案内页码第 $it 页）") }
                            append(" · 核对日期：${source.checkedOn}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (pdfUrl != null) {
                    CampusTonalButton(
                        onClick = { onOpenUrl(pdfUrl) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("打开官方 PDF（PDF 第 ${major.pdfPage} 页）")
                    }
                }
                source?.sourcePageUrl?.takeIf { isAllowedUpcHttpsUrl(it) }?.let { pageUrl ->
                    CampusOutlinedButton(
                        onClick = { onOpenUrl(pageUrl) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("查看学校官网发布页")
                    }
                }
                Text(
                    disclaimer,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private val ListPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 20.dp)

private fun openUpcCurriculumUrl(context: Context, rawUrl: String) {
    if (!isAllowedUpcHttpsUrl(rawUrl)) {
        Toast.makeText(context, "仅支持打开校园网 HTTPS 官方文档链接", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl)).addCategory(Intent.CATEGORY_BROWSABLE),
        )
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "没有找到可打开链接或 PDF 的应用", Toast.LENGTH_SHORT).show()
    }
}

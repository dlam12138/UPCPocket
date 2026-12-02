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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import com.upcpocket.app.ui.components.CampusTextButton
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
    var selectedMajorId by rememberSaveable { mutableStateOf<String?>(null) }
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
            val shard = repository.loadCollegeShard(target.shardFile)
            if (selectedMajorEntry == null && selectedMajorId != null && selectedCohort != null) {
                val restored = shard.majors.firstOrNull { it.majorId == selectedMajorId }
                if (restored != null) {
                    selectedMajorEntry = CurriculumMajorEntry(
                        cohort = selectedCohort.cohort,
                        cohortLabel = selectedCohort.label,
                        collegeId = target.collegeId,
                        collegeName = target.collegeName,
                        major = restored,
                    )
                }
            }
            CurriculumShardState.Ready(shard)
        } catch (ce: CancellationException) {
            throw ce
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

    fun selectMajor(entry: CurriculumMajorEntry) {
        selectedMajorId = entry.major.majorId
        selectedMajorEntry = entry
    }

    fun navigateUpInNarrow(): Boolean {
        return when {
            selectedMajorEntry != null -> {
                selectedMajorEntry = null
                selectedMajorId = null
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
        // Require >= 720.dp and moderate fontScale so 260.dp left pane leaves >= 420.dp right reader pane
        val isWidePane = maxWidth >= 720.dp && density.fontScale <= 1.25f

        BackHandler(enabled = !isWidePane && (selectedMajorEntry != null || selectedCollege != null)) {
            navigateUpInNarrow()
        }

        val activeMajor = selectedMajorEntry
        val activePdfUrl = activeMajor?.let { entry ->
            sourceById[entry.major.sourceId]?.let { src ->
                buildOfficialPdfPageUrl(src, entry.major.startPdfPage)
            }
        }

        val topTitle = when {
            isWidePane -> "公开培养方案"
            activeMajor != null -> activeMajor.major.majorName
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
                    actions = {
                        if (activePdfUrl != null) {
                            CampusTextButton(
                                onClick = { openUpcCurriculumUrl(context, activePdfUrl) },
                                modifier = Modifier.testTag("curriculum_verify_original_button"),
                            ) {
                                Text("核对原文")
                            }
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
                        selectedMajorId = activeMajor?.major?.majorId,
                        onCohortSelect = { cohortId ->
                            selectedCohortId = cohortId
                            selectedCollegeId = null
                        },
                        onCollegeSelect = { cid -> selectedCollegeId = cid },
                        onMajorSelect = { entry ->
                            focus.clearFocus()
                            selectMajor(entry)
                        },
                        onQueryChange = { query = it },
                        onRetryShard = { shardAttempt++ },
                        onRetrySearch = { searchAttempt++ },
                        onOpenExternalUrl = { url -> openUpcCurriculumUrl(context, url) },
                        modifier = Modifier.width(260.dp).fillMaxHeight(),
                    )
                    HorizontalDivider(Modifier.fillMaxHeight().width(1.dp))
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        if (activeMajor == null) {
                            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    "请在左侧选择年级、学院及专业，查看全量课程明细、学期计划与毕业学分方案。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            MajorDetailWorkspace(
                                entry = activeMajor,
                                source = sourceById[activeMajor.major.sourceId],
                                disclaimer = index.disclaimer,
                                repository = repository,
                                onOpenUrl = { url -> openUpcCurriculumUrl(context, url) },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            } else {
                when {
                    activeMajor != null -> {
                        MajorDetailWorkspace(
                            entry = activeMajor,
                            source = sourceById[activeMajor.major.sourceId],
                            disclaimer = index.disclaimer,
                            repository = repository,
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
                            onMajorSelect = { selectMajor(it) },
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
                                selectMajor(entry)
                            },
                            onQueryChange = { query = it },
                            onRetryShard = { shardAttempt++ },
                            onRetrySearch = { searchAttempt++ },
                            onOpenExternalUrl = { url -> openUpcCurriculumUrl(context, url) },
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
    onOpenExternalUrl: (String) -> Unit,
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
                items(
                    items = selectedCohort.externalLinks,
                    key = { "ext_${selectedCohort.cohort}_${it.collegeId}" },
                    contentType = { "external_link_card" },
                ) { ext ->
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(ext.collegeName, style = MaterialTheme.typography.titleSmall)
                            if (!ext.note.isNullOrBlank()) {
                                Text(
                                    ext.note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isAllowedUpcHttpsUrl(ext.officialUrl)) {
                                CampusOutlinedButton(
                                    onClick = { onOpenExternalUrl(ext.officialUrl) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("打开官网原件")
                                }
                            }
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
        if (major.courseCount > 0) add("${major.courseCount} 门课程")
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

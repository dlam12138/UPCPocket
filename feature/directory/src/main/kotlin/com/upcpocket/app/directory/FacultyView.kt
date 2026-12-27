package com.upcpocket.app.directory

import com.upcpocket.app.ui.icons.CampusIcons
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import com.upcpocket.app.ui.components.rememberCampusReducedMotion
import com.upcpocket.app.ui.components.campusReducedReflowFade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import com.upcpocket.app.ui.components.CampusSearchDock
import com.upcpocket.app.ui.components.campusCollapsibleSearchSlot
import com.upcpocket.app.ui.components.rememberCampusSearchMotion
import com.upcpocket.app.ui.components.CampusSearchMotion
import com.upcpocket.app.ui.components.campusSearchSlot
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import com.upcpocket.app.ui.components.GlassDropdownMenu as DropdownMenu
import com.upcpocket.app.ui.components.GlassDropdownMenuItem as DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.CampusSkeletonCardList
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusTonalButton
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.GlassIconButton
import com.upcpocket.app.ui.components.GlassOutlinedTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException

internal sealed interface FacultyIndexLoadState {
    data object Loading : FacultyIndexLoadState
    data class Ready(val index: FacultyIndex) : FacultyIndexLoadState
    data object Failed : FacultyIndexLoadState
}

internal sealed interface FacultyShardLoadState {
    data object Idle : FacultyShardLoadState
    data object Loading : FacultyShardLoadState
    data class Ready(val shard: FacultyCollegeShard) : FacultyShardLoadState
    data object Failed : FacultyShardLoadState
}

internal sealed interface FacultySearchState {
    data object Idle : FacultySearchState
    data object Searching : FacultySearchState
    data class Results(val matches: List<FacultySearchMatch>) : FacultySearchState
    data object Failed : FacultySearchState
}

@Composable
internal fun FacultyDirectoryPane(
    repository: FacultyRepository,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    onFeedback: ((String) -> Unit)? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val motion = rememberCampusSearchMotion()
    val focus = LocalFocusManager.current
    if (!active) {
        FacultyDirectoryPane(repository, query, { query = it }, motion, modifier, active = false, showInactiveField = true, onFeedback = onFeedback)
    } else CampusSearchDock(
        motion = motion,
        modifier = modifier,
        enabled = active,
        onCancel = { query = "" },
        field = { fieldModifier ->
            GlassOutlinedTextField(
                value = query, onValueChange = { query = it },
                modifier = fieldModifier.testTag("faculty_search_field"),
                placeholder = { Text("搜索教师姓名、拼音/首字母或院系", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(CampusIcons.Filled.Search, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            )
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(56.dp).campusSearchSlot(motion, expanded = true))
            FacultyDirectoryPane(repository, query, { query = it }, motion, Modifier.weight(1f), active, onFeedback = onFeedback)
        }
    }
}

@Composable
internal fun FacultyDirectoryPane(
    repository: FacultyRepository,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    searchMotion: CampusSearchMotion,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    showInactiveField: Boolean = false,
    onFeedback: ((String) -> Unit)? = null,
    onOpenCourseEval: ((String) -> Unit)? = null,
) {
    var indexAttempt by rememberSaveable { mutableIntStateOf(0) }
    var selectedCollegeId by rememberSaveable { mutableStateOf<String?>(null) }

    var indexState by remember(repository) {
        mutableStateOf<FacultyIndexLoadState>(repository.peekIndex()?.let(FacultyIndexLoadState::Ready) ?: FacultyIndexLoadState.Loading)
    }
    var completedIndexAttempt by remember(repository) { mutableIntStateOf(if (repository.peekIndex() != null) indexAttempt else -1) }
    LaunchedEffect(repository, indexAttempt, active) {
        if (!active || completedIndexAttempt == indexAttempt) return@LaunchedEffect
        indexState = FacultyIndexLoadState.Loading
        indexState = try {
            FacultyIndexLoadState.Ready(repository.loadIndex())
        } catch (_: IOException) {
            FacultyIndexLoadState.Failed
        }
        completedIndexAttempt = indexAttempt
    }

    when (val current = indexState) {
        FacultyIndexLoadState.Loading -> {
            Box(
                modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("faculty_index_loading"),
            ) {
                CampusSkeletonCardList(
                    itemCount = 5,
                    showIconPlaceholder = true,
                    contentDescription = "正在加载教师名录索引",
                )
            }
        }

        FacultyIndexLoadState.Failed -> {
            Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "无法读取学院教师名录索引",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    CampusOutlinedButton(onClick = { if (active) indexAttempt++ }) {
                        Text("重试")
                    }
                }
            }
        }

        is FacultyIndexLoadState.Ready -> {
            val index = current.index
            val effectiveCollegeId = selectedCollegeId?.takeIf { id ->
                index.colleges.any { it.collegeId == id }
            } ?: index.colleges.firstOrNull { it.status == FacultyCoverageStatus.INDEXED }?.collegeId

            FacultyDirectoryReadyContent(
                index = index,
                repository = repository,
                active = active,
                selectedCollegeId = if (searchQuery.isBlank()) effectiveCollegeId else selectedCollegeId,
                onSelectCollege = { selectedCollegeId = it },
                searchQuery = searchQuery,
                onSearchQueryChange = onSearchQueryChange,
                searchMotion = searchMotion,
                showInactiveField = showInactiveField,
                onFeedback = onFeedback,
                onOpenCourseEval = onOpenCourseEval,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun FacultyDirectoryReadyContent(
    index: FacultyIndex,
    repository: FacultyRepository,
    active: Boolean,
    selectedCollegeId: String?,
    onSelectCollege: (String?) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    searchMotion: CampusSearchMotion,
    showInactiveField: Boolean,
    modifier: Modifier = Modifier,
    onFeedback: ((String) -> Unit)? = null,
    onOpenCourseEval: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var lastQuery by remember { mutableStateOf(searchQuery) }
    LaunchedEffect(searchQuery) {
        if (lastQuery != searchQuery) {
            lastQuery = searchQuery
            if (active) listState.requestScrollToItem(0)
        }
    }
    var shardAttempt by rememberSaveable { mutableIntStateOf(0) }
    var searchAttempt by rememberSaveable { mutableIntStateOf(0) }

    val selectedCollege = remember(index, selectedCollegeId) {
        selectedCollegeId?.let { id -> index.colleges.firstOrNull { it.collegeId == id } }
    }

    val shardKey = Triple(selectedCollege?.collegeId, searchQuery.isBlank(), shardAttempt)
    val cachedShard = remember(repository, selectedCollege?.collegeId, searchQuery.isBlank()) {
        if (searchQuery.isBlank()) selectedCollege?.collegeId?.let(repository::peekCollege) else null
    }
    var shardState by remember(repository) {
        mutableStateOf<FacultyShardLoadState>(cachedShard?.let(FacultyShardLoadState::Ready) ?: FacultyShardLoadState.Idle)
    }
    var completedShard by remember(repository) { mutableStateOf(if (cachedShard != null) shardKey else null) }
    LaunchedEffect(repository, shardKey, active) {
        if (!active || completedShard == shardKey) return@LaunchedEffect
        if (searchQuery.isNotBlank()) {
            shardState = FacultyShardLoadState.Idle
            completedShard = shardKey
            return@LaunchedEffect
        }
        val target = selectedCollege
        if (target == null || target.status != FacultyCoverageStatus.INDEXED) {
            shardState = FacultyShardLoadState.Idle
            completedShard = shardKey
            return@LaunchedEffect
        }
        shardState = FacultyShardLoadState.Loading
        shardState = try {
            FacultyShardLoadState.Ready(repository.loadCollege(target))
        } catch (_: IOException) {
            FacultyShardLoadState.Failed
        }
        completedShard = shardKey
    }

    val searchKey = Triple(searchQuery, selectedCollegeId, searchAttempt)
    val cachedSearch = remember(repository, searchQuery, selectedCollegeId) {
        if (searchQuery.isBlank()) null else repository.peekSearch(searchQuery, selectedCollegeId)
    }
    var searchState by remember(repository) {
        mutableStateOf<FacultySearchState>(cachedSearch?.let(FacultySearchState::Results) ?: FacultySearchState.Idle)
    }
    var completedSearch by remember(repository) { mutableStateOf(if (cachedSearch != null) searchKey else null) }
    LaunchedEffect(repository, searchKey, active) {
        if (!active || completedSearch == searchKey) return@LaunchedEffect
        val trimmed = searchQuery.trim()
        if (trimmed.isEmpty()) {
            searchState = FacultySearchState.Idle
            completedSearch = searchKey
            return@LaunchedEffect
        }
        if (searchState !is FacultySearchState.Results) searchState = FacultySearchState.Searching
        delay(120)
        searchState = try {
            val matches = repository.search(trimmed, collegeFilterId = selectedCollegeId)
            FacultySearchState.Results(matches)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            FacultySearchState.Failed
        }
        completedSearch = searchKey
    }

    BoxWithConstraints(modifier.fillMaxSize().imePadding()) {
        val density = LocalDensity.current
        val isWidePane = maxWidth >= 600.dp && density.fontScale <= 1.25f

        if (isWidePane) {
            Row(Modifier.fillMaxSize()) {
                FacultyCollegeRail(
                    colleges = index.colleges,
                    selectedCollegeId = selectedCollegeId,
                    allowAllFilter = searchQuery.isNotBlank(),
                    onSelectCollege = { cid ->
                        if (active) {
                            onSelectCollege(cid)
                            listState.requestScrollToItem(0)
                        }
                    },
                    modifier = Modifier.width(248.dp).fillMaxHeight(),
                )
                HorizontalDivider(Modifier.fillMaxHeight().width(1.dp))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (showInactiveField && !active) {
                        GlassOutlinedTextField(
                            value = searchQuery, onValueChange = {}, enabled = false,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("faculty_search_field"),
                            placeholder = { Text("搜索教师姓名、拼音/首字母或院系", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(CampusIcons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                        )
                    } else {
                        Box(Modifier.fillMaxWidth().campusCollapsibleSearchSlot(searchMotion)) {
                            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(56.dp).then(if (active) Modifier.campusSearchSlot(searchMotion) else Modifier))
                        }
                    }
                    FacultyRightPaneContent(
                        index = index,
                        searchQuery = searchQuery,
                        searchState = searchState,
                        onRetrySearch = { if (active) searchAttempt++ },
                        selectedCollege = selectedCollege,
                        shardState = shardState,
                        onRetryShard = { if (active) shardAttempt++ },
                        listState = listState,
                        onOpenOfficialUrl = { url -> if (active) openFacultyOfficialUrl(context, url, onFeedback) },
                        onOpenCourseEval = onOpenCourseEval?.takeIf { active },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                if (showInactiveField && !active) {
                        GlassOutlinedTextField(
                            value = searchQuery, onValueChange = {}, enabled = false,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("faculty_search_field"),
                            placeholder = { Text("搜索教师姓名、拼音/首字母或院系", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(CampusIcons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                        )
                    } else {
                        Box(Modifier.fillMaxWidth().campusCollapsibleSearchSlot(searchMotion)) {
                            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(56.dp).then(if (active) Modifier.campusSearchSlot(searchMotion) else Modifier))
                        }
                    }
                FacultyCompactCollegePicker(
                    index = index,
                    selectedCollege = selectedCollege,
                    searching = searchQuery.isNotBlank(),
                    onSelectCollege = { cid ->
                        if (active) {
                            onSelectCollege(cid)
                            listState.requestScrollToItem(0)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                FacultyRightPaneContent(
                    index = index,
                    searchQuery = searchQuery,
                    searchState = searchState,
                    onRetrySearch = { if (active) searchAttempt++ },
                    selectedCollege = selectedCollege,
                    shardState = shardState,
                    onRetryShard = { if (active) shardAttempt++ },
                    listState = listState,
                    onOpenOfficialUrl = { url -> if (active) openFacultyOfficialUrl(context, url, onFeedback) },
                    onOpenCourseEval = onOpenCourseEval?.takeIf { active },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun FacultyCompactCollegePicker(
    index: FacultyIndex,
    selectedCollege: FacultyCollegeEntry?,
    searching: Boolean,
    onSelectCollege: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val labelText = when {
        selectedCollege == null && searching -> "范围：全部已收录学院 (${index.totalCount} 位)"
        selectedCollege != null && selectedCollege.status == FacultyCoverageStatus.LINK_ONLY ->
            "${selectedCollege.collegeName}（学院官网外链）"
        selectedCollege != null -> "${selectedCollege.collegeName}（${selectedCollege.count} 位）"
        else -> "选择学院"
    }

    Box(modifier) {
        GlassCard(
            modifier = Modifier.fillMaxWidth().testTag("faculty_college_picker"),
            onClick = { expanded = true },
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(CampusIcons.Filled.ArrowDropDown, contentDescription = "切换学院")
            }
        }
        DropdownMenu(
            useGlass = false,
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.fillMaxWidth(0.88f),
        ) {
            if (searching) {
                DropdownMenuItem(
                    text = { Text("全部已收录学院 (${index.totalCount} 位)") },
                    onClick = {
                        expanded = false
                        onSelectCollege(null)
                    },
                )
                HorizontalDivider()
            }
            index.colleges.forEach { col ->
                val itemText = if (col.status == FacultyCoverageStatus.INDEXED) {
                    "${col.collegeName} (${col.count} 位)"
                } else {
                    "${col.collegeName}（仅官网外链）"
                }
                DropdownMenuItem(
                    text = { Text(itemText) },
                    onClick = {
                        expanded = false
                        onSelectCollege(col.collegeId)
                    },
                )
            }
        }
    }
}

@Composable
private fun FacultyCollegeRail(
    colleges: List<FacultyCollegeEntry>,
    selectedCollegeId: String?,
    allowAllFilter: Boolean,
    onSelectCollege: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (allowAllFilter) {
            item(key = "all_colleges", contentType = "rail_all") {
                RailCollegeItem(
                    title = "全部已收录学院",
                    badge = "跨院搜索",
                    selected = selectedCollegeId == null,
                    onClick = { onSelectCollege(null) },
                )
            }
        }
        items(colleges, key = { it.collegeId }, contentType = { "rail_college" }) { col ->
            val badge = if (col.status == FacultyCoverageStatus.INDEXED) {
                "${col.count} 位"
            } else {
                "官网外链"
            }
            RailCollegeItem(
                title = col.collegeName,
                badge = badge,
                selected = selectedCollegeId == col.collegeId,
                onClick = { onSelectCollege(col.collegeId) },
            )
        }
    }
}

@Composable
private fun RailCollegeItem(
    title: String,
    badge: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val container = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0f)
    }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = container,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            Text(
                badge,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FacultyRightPaneContent(
    index: FacultyIndex,
    searchQuery: String,
    searchState: FacultySearchState,
    onRetrySearch: () -> Unit,
    selectedCollege: FacultyCollegeEntry?,
    shardState: FacultyShardLoadState,
    onRetryShard: () -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onOpenOfficialUrl: (String) -> Unit,
    onOpenCourseEval: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val searching = searchQuery.isNotBlank()
    val matches = remember(searching, searchState, shardState, selectedCollege) {
        if (searching) {
            (searchState as? FacultySearchState.Results)?.matches.orEmpty()
        } else {
            val ready = shardState as? FacultyShardLoadState.Ready
            if (selectedCollege != null && ready != null) {
                ready.shard.faculty.map { FacultySearchMatch(it, selectedCollege, 0) }
            } else {
                emptyList()
            }
        }
    }
    val reduced = rememberCampusReducedMotion()
    val reducedKeys = if (reduced) {
        remember(matches) { matches.map { it.member.facultyId } }
    } else {
        emptyList()
    }
    val reflow = if (reduced) {
        Modifier.campusReducedReflowFade(reducedKeys, selectedCollege?.collegeId)
    } else {
        Modifier
    }
    LazyColumn(
        modifier = modifier.then(reflow),
        state = listState,
        contentPadding = FacultyListPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (searching) {
            when (searchState) {
                FacultySearchState.Idle, FacultySearchState.Searching -> item("search_loading", contentType = "status") {
                    CampusSkeletonCardList(
                        itemCount = 3,
                        showIconPlaceholder = true,
                        modifier = Modifier.padding(vertical = 4.dp),
                        contentDescription = "正在搜索教师",
                    )
                }
                FacultySearchState.Failed -> item("search_error", contentType = "status") {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("搜索时读取名录数据失败", style = MaterialTheme.typography.titleMedium)
                        CampusOutlinedButton(onClick = onRetrySearch) { Text("重试") }
                    }
                }
                is FacultySearchState.Results -> item("search_header", contentType = "header") {
                    Text(
                        if (matches.isEmpty()) "没有找到匹配教师，可尝试完整姓名、全拼、首字母或院系名"
                        else "共匹配 ${matches.size} 位教师 · ${index.sourceNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
        } else if (selectedCollege != null) {
            if (selectedCollege.status == FacultyCoverageStatus.LINK_ONLY) {
                item("college_link", contentType = "college_link") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(selectedCollege.collegeName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                            Text("该学院官网暂未提供可结构化核验的统一离线教师名单，请直接访问学院官方师资页面查询。", style = MaterialTheme.typography.bodyMedium)
                            CampusTonalButton(onClick = { onOpenOfficialUrl(selectedCollege.officialRosterUrl) }) {
                                Icon(CampusIcons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                                Spacer(Modifier.width(6.dp)); Text("打开学院师资官网")
                            }
                            Text(index.sourceNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else when (shardState) {
                FacultyShardLoadState.Idle, FacultyShardLoadState.Loading -> item("college_loading", contentType = "status") {
                    CampusSkeletonCardList(
                        itemCount = 4,
                        showIconPlaceholder = true,
                        modifier = Modifier.padding(vertical = 4.dp),
                        contentDescription = "正在加载学院教师名单",
                    )
                }
                FacultyShardLoadState.Failed -> item("college_error", contentType = "status") {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("加载 ${selectedCollege.collegeName} 教师名单失败", style = MaterialTheme.typography.titleMedium)
                        CampusOutlinedButton(onClick = onRetryShard) { Text("重试") }
                    }
                }
                is FacultyShardLoadState.Ready -> item("college_banner_${selectedCollege.collegeId}", contentType = "college_banner") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${selectedCollege.collegeName} · ${matches.size} 位教师", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).semantics { heading() })
                                CampusOutlinedButton(onClick = { onOpenOfficialUrl(selectedCollege.officialRosterUrl) }) { Text("学院官网名录") }
                            }
                            Text("${index.sourceNote}（数据核对：${shardState.shard.checkedOn}）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        items(matches, key = { it.member.facultyId }, contentType = { "faculty_card" }) { match ->
            FacultyMemberCard(
                member = match.member,
                collegeName = if (searching) match.college.collegeName else null,
                rosterFallbackUrl = match.college.officialRosterUrl,
                onOpenUrl = onOpenOfficialUrl,
                onOpenCourseEval = onOpenCourseEval,
                modifier = if (reduced) Modifier else Modifier.animateItem(
                    fadeInSpec = tween(150, delayMillis = 150),
                    placementSpec = tween(300, easing = FastOutSlowInEasing),
                    fadeOutSpec = tween(90),
                ),
            )
        }
    }
}

@Composable
private fun FacultyMemberCard(
    member: FacultyMember,
    collegeName: String?,
    rosterFallbackUrl: String,
    onOpenUrl: (String) -> Unit,
    onOpenCourseEval: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val targetUrl = member.officialProfileUrl ?: rosterFallbackUrl
    val hasDirectProfile = !member.officialProfileUrl.isNullOrBlank()
    val metaLine = listOfNotNull(
        collegeName,
        member.department?.takeIf { it.isNotBlank() },
        member.title?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        onClick = { onOpenUrl(targetUrl) },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(member.name, style = MaterialTheme.typography.titleMedium)
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Icon(
                        CampusIcons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = if (hasDirectProfile) "打开官方教师主页" else "打开学院师资名录",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (hasDirectProfile) "官方主页" else "学院名录",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (onOpenCourseEval != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    CampusTextButton(onClick = { onOpenCourseEval(member.name) }) {
                        Text("查课程评价")
                    }
                }
            }
        }
    }
}

private val FacultyListPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 20.dp)

private fun openFacultyOfficialUrl(
    context: Context,
    rawUrl: String,
    onFeedback: ((String) -> Unit)? = null,
) {
    if (!isAllowedUpcHttpsUrl(rawUrl)) {
        val msg = "仅支持打开校园网 HTTPS 官方链接"
        if (onFeedback != null) onFeedback(msg)
        else Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return
    }
    val uri = Uri.parse(rawUrl)
    try {
        context.startActivity(
            android.content.Intent(android.content.Intent.ACTION_VIEW, uri)
                .addCategory(android.content.Intent.CATEGORY_BROWSABLE),
        )
    } catch (_: android.content.ActivityNotFoundException) {
        val msg = "没有找到可用的浏览器"
        if (onFeedback != null) onFeedback(msg)
        else Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }
}

package com.upcpocket.app.curriculum

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusTextButton
import com.upcpocket.app.ui.components.CampusOutlinedButton
import com.upcpocket.app.ui.components.GlassCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode

internal class CurriculumProgressPresenter(
    private val repository: CurriculumRepository,
    private val links: CurriculumProgressLinks?,
) : CurriculumProgress {
    @Composable override fun Summary(onSelectTarget: () -> Unit, onViewTarget: () -> Unit) {
        val active = LocalPluginPageActive.current
        if (!active) return
        val target by (links?.target ?: kotlinx.coroutines.flow.flowOf(null)).collectAsState(initial = null)
        val grades = if (target != null) links?.grades?.invoke() ?: CurriculumGradeCache.Unavailable else null
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                SummaryContent(target, grades, onSelectTarget, true, onViewTarget)
            }
        }
    }

    @Composable fun SummaryContent(
        target: CurriculumTarget?,
        grades: CurriculumGradeCache?,
        onSelectTarget: () -> Unit,
        showSelect: Boolean,
        onViewTarget: () -> Unit = onSelectTarget,
    ) {
        if (!LocalPluginPageActive.current) return
        key(target) {
            val data by produceState<ProgressData>(if (target == null) ProgressData.NoTarget else ProgressData.Loading, target) {
                val selected = target ?: return@produceState
                value = try {
                    val entry = repository.resolveMajor(selected.cohort, selected.collegeId, selected.majorId)
                    val major = entry?.major
                    if (entry == null || major == null) {
                        ProgressData.Failed
                    } else if (major.detailRef == null || major.detailStatus == "summary_only") {
                        ProgressData.SummaryOnly(major, entry.collegeName)
                    } else {
                        val detail = repository.loadMajorDetail(major)
                        if (detail == null) ProgressData.Failed else ProgressData.Ready(
                            major, detail, entry.collegeName, repository.loadCourseCatalog(), repository.loadGeneralElectives(selected.cohort),
                        )
                    }
                } catch (ce: CancellationException) { throw ce } catch (_: IOException) { ProgressData.Failed }
            }
            val scope = rememberCoroutineScope()
            var clearFailed by remember(target) { mutableStateOf(false) }
            var reviewExpanded by remember(target) { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("我的培养方案进度", style = MaterialTheme.typography.titleMedium)
                Text("仅基于本机已同步成绩缓存与公开培养方案估算，非教务系统官方毕业审核结论，请以教务系统执行计划为准", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp))
                when (val d = data) {
                    ProgressData.NoTarget -> Text("尚未设置培养方案目标")
                    ProgressData.Loading -> Text("正在读取培养方案")
                    ProgressData.Failed -> Text("培养方案读取失败，请重新选择目标", color = MaterialTheme.colorScheme.error)
                    is ProgressData.SummaryOnly -> {
                        Text("目标：${target?.cohort}级 · ${d.collegeName} · ${d.major.majorName}", style = MaterialTheme.typography.titleSmall)
                        CurriculumVerificationNotice(d.major)
                        Text("该方案只有摘要，暂无课程明细，无法计算课程进度。请核对官方原文。")
                        if (d.major.additiveModules.isEmpty()) {
                            Text("原表未提供可分类的学分要求，请核对官方原文。")
                        } else {
                            d.major.additiveModules.forEach { module ->
                                Text("${module.name}：要求 ${CurriculumCreditFormat.formatValueOrPending(module.minCredits)}")
                            }
                        }
                    }
                    is ProgressData.Ready -> {
                        val direction = target?.directionCode?.let { code -> d.detail.directions.firstOrNull { it.code == code }?.name ?: code }
                        Text("目标：${target?.cohort}级 · ${d.collegeName} · ${d.major.majorName}${direction?.let { " · $it" }.orEmpty()}", style = MaterialTheme.typography.titleSmall)
                        CurriculumVerificationNotice(d.major)
                        d.detail.detailNotes.filterNot { it in d.major.notes }.distinct().forEach { note ->
                            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (d.major.additiveModules.isEmpty()) {
                            Text("原表未提供可分类的学分要求，请核对官方原文。")
                        }
                        when (grades) {
                            null, CurriculumGradeCache.Unavailable -> Text("成绩缓存不可用")
                            CurriculumGradeCache.Loading -> Text("正在读取成绩缓存")
                            CurriculumGradeCache.Missing -> Text("暂无成绩缓存，请打开成绩页同步")
                            CurriculumGradeCache.ReadFailed -> Text("成绩缓存读取失败，请打开成绩页查看", color = MaterialTheme.colorScheme.error)
                            is CurriculumGradeCache.Ready -> {
                                if (grades.readFailed) Text("本机成绩缓存读取失败，以下进度使用上次读取的成绩", color = MaterialTheme.colorScheme.error)
                                if (grades.incomplete) Text("成绩缓存不完整，以下结果可能缺少课程", color = MaterialTheme.colorScheme.error)
                                val progress = remember(d, target, grades) { calculateCurriculumProgress(d.major, d.detail, d.catalog, d.electives, target?.directionCode, grades.courses) }
                                if (progress.categories.isEmpty() && d.major.additiveModules.isNotEmpty()) {
                                    Text("无法可靠分类方案学分要求，请核对官方原文。")
                                }
                                val planWideElectives = d.major.usesOfficial2023PlanWideElectives(d.detail)
                                progress.categories.forEach { line ->
                                    val label = if (planWideElectives && line.name == "选修课程") "选修总学分" else line.name
                                    val required = line.required?.stripTrailingZeros()?.toPlainString() ?: "待核对"
                                    val remaining = line.remaining?.stripTrailingZeros()?.toPlainString() ?: "待核对"
                                    Text("$label  已修 ${line.earned.stripTrailingZeros().toPlainString()} / 要求 $required / 还需 $remaining 学分", style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp))
                                    line.required?.takeIf { it > BigDecimal.ZERO }?.let { requiredCredits ->
                                        val fraction = line.earned.divide(requiredCredits, 6, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
                                        Box(Modifier.fillMaxWidth().height(3.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(1.5.dp))) {
                                            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(MaterialTheme.colorScheme.primary, RoundedCornerShape(1.5.dp)))
                                        }
                                    }
                                }
                                if (planWideElectives && d.detail.directions.isNotEmpty()) {
                                    Text("方向修读要求见培养方案原文。", style = MaterialTheme.typography.bodySmall)
                                }
                                if (progress.review.isNotEmpty()) {
                                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { reviewExpanded = !reviewExpanded }, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Text("未归类 / 待核对（${progress.review.size} 门）${if (reviewExpanded) "⌄" else "›"}", color = MaterialTheme.colorScheme.error)
                                    }
                                    if (reviewExpanded) progress.review.forEach { grade ->
                                        Text(grade.name + (grade.credits?.let { " · ${it.stripTrailingZeros().toPlainString()} 学分" } ?: ""))
                                    }
                                }
                            }
                        }
                    }
                }
                if (target == null && showSelect) {
                    CampusOutlinedButton(onClick = onSelectTarget) { Text("选择培养方案目标") }
                } else if (target != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (showSelect) CampusOutlinedButton(onClick = if (data == ProgressData.Failed) onSelectTarget else onViewTarget) {
                            Text(if (data == ProgressData.Failed) "重新选择目标" else "查看目标方案")
                        }
                        if (links != null) CampusTextButton(onClick = { scope.launch {
                            clearFailed = try { links.clearTarget(); false }
                            catch (ce: CancellationException) { throw ce } catch (_: Exception) { true }
                        } }) { Text("清除目标", color = MaterialTheme.colorScheme.error) }
                    }
                    if (clearFailed) Text("目标清除失败，请重试", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

private sealed interface ProgressData {
    data object NoTarget : ProgressData
    data object Loading : ProgressData
    data object Failed : ProgressData
    data class SummaryOnly(val major: CurriculumMajor, val collegeName: String) : ProgressData
    data class Ready(val major: CurriculumMajor, val detail: CurriculumMajorDetail, val collegeName: String, val catalog: CourseCatalog?, val electives: GeneralElectiveCatalog?) : ProgressData
}

@Composable
private fun CurriculumVerificationNotice(major: CurriculumMajor) {
    val note = major.verificationNote?.takeIf { it.isNotBlank() }
        ?: if (major.verificationStatus != "verified") "方案要求待核对，请查看官方原文。" else null
    if (note != null) Text(note, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

internal fun CurriculumTarget.matches(entry: CurriculumMajorEntry): Boolean =
    cohort == entry.cohort && majorId == entry.major.majorId

@Composable
internal fun CurriculumTargetCard(entry: CurriculumMajorEntry, detail: CurriculumMajorDetail?, links: CurriculumProgressLinks, presenter: CurriculumProgressPresenter, onOpenGrades: () -> Unit) {
    if (!LocalPluginPageActive.current) return
    val target by links.target.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var saveFailed by remember(entry.cohort, entry.collegeId, entry.major.majorId) { mutableStateOf(false) }
    var saved by remember(entry.cohort, entry.collegeId, entry.major.majorId) { mutableStateOf(false) }
    var direction by remember(entry.cohort, entry.collegeId, entry.major.majorId, target) {
        mutableStateOf(target?.takeIf { it.matches(entry) }?.directionCode)
    }
    val current = target?.let { it.matches(entry) } == true
    val selected = current && target?.directionCode == direction
    val grades = if (current) links.grades() else null
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("培养方案目标", style = MaterialTheme.typography.titleMedium)
            detail?.directions?.forEach { dir ->
                CampusTextButton(onClick = { direction = if (direction == dir.code) null else dir.code; saved = false }) { Text("${if (direction == dir.code) "✓ " else ""}${dir.name}") }
            }
            CampusTextButton(onClick = { scope.launch {
                saveFailed = try { links.saveTarget(CurriculumTarget(entry.cohort, entry.collegeId, entry.major.majorId, direction)); saved = true; false }
                catch (ce: CancellationException) { throw ce } catch (_: Exception) { saved = false; true }
            } }) { Text(if (selected) "已设为目标" else "设为目标") }
            if (saveFailed) Text("目标保存失败，请重试", color = MaterialTheme.colorScheme.error)
            else if (saved) Text("目标已保存", color = MaterialTheme.colorScheme.primary)
            if (current) presenter.SummaryContent(target, grades, onSelectTarget = {}, showSelect = false)
            if ((grades == CurriculumGradeCache.Missing || grades == CurriculumGradeCache.ReadFailed) && links.gradesRoute() != null) {
                CampusTextButton(onClick = onOpenGrades) { Text("打开成绩页") }
            }
        }
    }
}

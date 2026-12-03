package com.upcpocket.app.curriculum

import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.upcpocket.app.plugin.ui.LocalPluginPageActive
import com.upcpocket.app.ui.components.CampusTextButton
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
    @Composable override fun Summary(onSelectTarget: () -> Unit) {
        val active = LocalPluginPageActive.current
        if (!active) return
        val target by (links?.target ?: kotlinx.coroutines.flow.flowOf(null)).collectAsState(initial = null)
        val grades = if (target != null) links?.grades?.invoke() ?: CurriculumGradeCache.Unavailable else null
        SummaryContent(target, grades, onSelectTarget, true)
    }

    @Composable fun SummaryContent(
        target: CurriculumTarget?,
        grades: CurriculumGradeCache?,
        onSelectTarget: () -> Unit,
        showSelect: Boolean,
    ) {
        if (!LocalPluginPageActive.current) return
        key(target) {
            val data by produceState<ProgressData>(if (target == null) ProgressData.NoTarget else ProgressData.Loading, target) {
                val selected = target ?: return@produceState
                value = try {
                    val index = repository.loadIndex()
                    val cohort = index.cohorts.firstOrNull { it.cohort == selected.cohort }
                    val college = cohort?.colleges?.firstOrNull { it.collegeId == selected.collegeId }
                    if (college == null) {
                        ProgressData.Failed
                    } else {
                        val major = repository.loadCollegeShard(college.shardFile).majors.firstOrNull { it.majorId == selected.majorId }
                        if (major == null) {
                            ProgressData.Failed
                        } else if (major.detailRef == null || major.detailStatus == "summary_only") {
                            ProgressData.SummaryOnly(major, college.collegeName)
                        } else {
                            val detail = repository.loadMajorDetail(major)
                            if (detail == null) ProgressData.Failed else ProgressData.Ready(
                                major, detail, college.collegeName, repository.loadCourseCatalog(), repository.loadGeneralElectives(selected.cohort),
                            )
                        }
                    }
                } catch (ce: CancellationException) { throw ce } catch (_: IOException) { ProgressData.Failed }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("仅基于本机已同步成绩缓存与公开培养方案估算，非教务系统官方毕业审核结论，请以教务系统执行计划为准", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleSmall)
                when (val d = data) {
                    ProgressData.NoTarget -> Text("尚未设置培养方案目标")
                    ProgressData.Loading -> Text("正在读取培养方案")
                    ProgressData.Failed -> Text("培养方案读取失败，请重新选择目标")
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
                        if (d.major.additiveModules.isEmpty()) {
                            Text("原表未提供可分类的学分要求，请核对官方原文。")
                        }
                        when (grades) {
                            null, CurriculumGradeCache.Unavailable -> Text("成绩缓存不可用")
                            CurriculumGradeCache.Loading -> Text("正在读取成绩缓存")
                            CurriculumGradeCache.Missing -> Text("暂无成绩缓存，请打开成绩页同步")
                            CurriculumGradeCache.ReadFailed -> Text("成绩缓存读取失败，请打开成绩页查看")
                            is CurriculumGradeCache.Ready -> {
                                if (grades.readFailed) Text("本机成绩缓存读取失败，以下进度使用上次读取的成绩", color = MaterialTheme.colorScheme.error)
                                if (grades.incomplete) Text("成绩缓存不完整，以下结果可能缺少课程", color = MaterialTheme.colorScheme.error)
                                val progress = remember(d, target, grades) { calculateCurriculumProgress(d.major, d.detail, d.catalog, d.electives, target?.directionCode, grades.courses) }
                                if (progress.categories.isEmpty() && d.major.additiveModules.isNotEmpty()) {
                                    Text("无法可靠分类方案学分要求，请核对官方原文。")
                                }
                                progress.categories.forEach { line ->
                                    val required = line.required?.stripTrailingZeros()?.toPlainString() ?: "待核对"
                                    val remaining = line.remaining?.stripTrailingZeros()?.toPlainString() ?: "待核对"
                                    Text("${line.name}：已修 ${line.earned.stripTrailingZeros().toPlainString()} / 要求 $required / 还需修读 $remaining 学分")
                                    line.required?.takeIf { it > BigDecimal.ZERO }?.let { requiredCredits ->
                                        val fraction = line.earned.divide(requiredCredits, 6, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
                                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                                    }
                                }
                                if (progress.review.isNotEmpty()) {
                                    Text("未归类 / 待核对", color = MaterialTheme.colorScheme.error)
                                    progress.review.forEach { grade ->
                                        Text(grade.name + (grade.credits?.let { " · ${it.stripTrailingZeros().toPlainString()} 学分" } ?: ""))
                                    }
                                }
                            }
                        }
                    }
                }
                if (showSelect) CampusTextButton(onClick = onSelectTarget) { Text(if (target == null) "选择培养方案目标" else "更换培养方案目标") }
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

@Composable
internal fun CurriculumTargetCard(entry: CurriculumMajorEntry, detail: CurriculumMajorDetail?, links: CurriculumProgressLinks, presenter: CurriculumProgressPresenter, onOpenGrades: () -> Unit) {
    if (!LocalPluginPageActive.current) return
    val target by links.target.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var saveFailed by remember(entry.cohort, entry.collegeId, entry.major.majorId) { mutableStateOf(false) }
    var saved by remember(entry.cohort, entry.collegeId, entry.major.majorId) { mutableStateOf(false) }
    var direction by remember(entry.cohort, entry.collegeId, entry.major.majorId, target) {
        mutableStateOf(target?.takeIf { it.cohort == entry.cohort && it.collegeId == entry.collegeId && it.majorId == entry.major.majorId }?.directionCode)
    }
    val current = target?.let { it.cohort == entry.cohort && it.collegeId == entry.collegeId && it.majorId == entry.major.majorId } == true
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

package com.upcpocket.app.curriculum

import androidx.compose.runtime.Composable
import com.upcpocket.app.plugin.api.capabilityKey
import com.upcpocket.app.plugin.ui.PluginRouteId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.math.BigDecimal

public data class CurriculumTarget(val cohort: String, val collegeId: String, val majorId: String, val directionCode: String? = null)
public enum class CurriculumGradeOutcome { PASSED, NOT_PASSED, REVIEW }
public data class CurriculumGrade(val code: String?, val name: String, val credits: BigDecimal?, val nature: String?, val outcome: CurriculumGradeOutcome)
public sealed interface CurriculumGradeCache {
    public data object Unavailable : CurriculumGradeCache
    public data object Loading : CurriculumGradeCache
    public data object Missing : CurriculumGradeCache
    public data object ReadFailed : CurriculumGradeCache
    public data class Ready(val courses: List<CurriculumGrade>, val incomplete: Boolean, val readFailed: Boolean = false) : CurriculumGradeCache
}
public data class CurriculumProgressLinks(
    val target: Flow<CurriculumTarget?>,
    val saveTarget: suspend (CurriculumTarget) -> Unit,
    val grades: @Composable () -> CurriculumGradeCache,
    val gradesRoute: () -> PluginRouteId?,
    val clearTarget: suspend () -> Unit = {},
    val manualAssignments: Flow<Map<String, Map<String, String>>> = flowOf(emptyMap()),
    val saveManualAssignment: suspend (target: CurriculumTarget, courseKey: String, moduleKey: String?) -> Unit = { _, _, _ -> },
)
public interface CurriculumProgress {
    @Composable public fun Summary(onSelectTarget: () -> Unit, onViewTarget: () -> Unit = onSelectTarget)
}
public object CurriculumCapabilities {
    public val progress = capabilityKey<CurriculumProgress>("curriculum.progress")
    public val query = capabilityKey<CurriculumPublicReader>("curriculum.query")
}

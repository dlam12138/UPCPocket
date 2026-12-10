package com.upcpocket.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.upcpocket.app.data.prefs.HomeModuleId
import com.upcpocket.app.ui.calendar.CalendarData
import com.upcpocket.app.ui.calendar.loadCalendar
import com.upcpocket.app.ui.components.GlassCard
import com.upcpocket.app.ui.components.IconBadge
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun HomeTeachingWeekCard(
    today: LocalDate,
    onOpenCalendar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    val loadedCalendar by produceState<Result<CalendarData>?>(initialValue = null, key1 = context) {
        value = withContext(Dispatchers.IO) { runCatching { loadCalendar(context) } }
    }
    val calendar = loadedCalendar?.getOrNull()
    val term = calendar?.term(today)
    val week = term?.let { currentTerm ->
        currentTerm.week(today)?.takeIf {
            (currentTerm.kind == "semester" || currentTerm.kind == "short_term") && it in 1..currentTerm.weeks
        }
    }
    val status = when {
        week != null -> "第 $week 周 / 共 ${term.weeks} 周"
        term?.kind == "vacation" -> term.title
        loadedCalendar == null -> "正在读取校历…"
        calendar == null -> "暂时无法读取校历"
        term == null -> "当前日期暂无校历周次"
        else -> "当前周次未收录"
    }

    GlassCard(modifier.fillMaxWidth(), onClick = onOpenCalendar) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconBadge(icon = Icons.Outlined.CalendarMonth, contentDescription = null, size = 32.dp)
                Text(
                    text = HomeModuleId.TEACHING_WEEK.label,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(status, style = MaterialTheme.typography.titleMedium)
            if (week != null) {
                LinearProgressIndicator(
                    progress = { week.toFloat() / term.weeks },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (calendar != null) {
                val academicYear = "${calendar.academicYear} 学年"
                Text(
                    text = if (term != null && term.kind != "vacation") {
                        "$academicYear · ${term.title}"
                    } else {
                        academicYear
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

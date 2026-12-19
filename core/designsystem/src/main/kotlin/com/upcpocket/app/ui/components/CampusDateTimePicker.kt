package com.upcpocket.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.upcpocket.app.designsystem.UiStyle
import com.upcpocket.app.designsystem.usesGlassMaterials
import com.upcpocket.app.ui.theme.LocalUiStyle
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** 统一日期时间滚轮选择器的当前页签。 */
enum class CampusDateTimePickerTab {
    DATE,
    TIME,
}

private val WHEEL_ITEM_HEIGHT = 52.dp
private const val WHEEL_VISIBLE_ROWS = 3
private const val WHEEL_CIRCULAR_CYCLES = 400
private val PICKER_CARD_SHAPE = RoundedCornerShape(28.dp)

/**
 * 合并后的日期与时间胶囊触发栏。
 *
 * 已设置值时并排展示日期与时间胶囊，点击分别打开统一选择器的日期/时间页签；
 * 未设置值时合并展示单个提示胶囊。
 */
@Composable
fun CampusDateTimePillRow(
    dateLabel: String?,
    timeLabel: String?,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholderLabel: String = "选择日期和时间",
    dateTestTag: String? = null,
    timeTestTag: String? = null,
) {
    val containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
        alpha = if (enabled) 0.9f else 0.45f,
    )
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dateLabel == null || timeLabel == null) {
            DateTimeCapsulePill(
                text = placeholderLabel,
                containerColor = containerColor,
                contentColor = contentColor,
                enabled = enabled,
                onClick = onDateClick,
                modifier = if (dateTestTag != null) Modifier.testTag(dateTestTag) else Modifier,
            )
        } else {
            DateTimeCapsulePill(
                text = dateLabel,
                containerColor = containerColor,
                contentColor = contentColor,
                enabled = enabled,
                onClick = onDateClick,
                modifier = if (dateTestTag != null) Modifier.testTag(dateTestTag) else Modifier,
            )
            DateTimeCapsulePill(
                text = timeLabel,
                containerColor = containerColor,
                contentColor = contentColor,
                enabled = enabled,
                onClick = onTimeClick,
                modifier = if (timeTestTag != null) Modifier.testTag(timeTestTag) else Modifier,
            )
        }
    }
}

/**
 * 统一的底部圆角滚轮日期时间选择弹窗。
 *
 * 顶部标题居中，下方左侧显示字段标签、右侧并排显示日期与时间胶囊切换按钮，
 * 中部以三行滚轮选择年月日或时分，底部为等宽「取消 / 确定」操作栏。
 */
@Composable
fun CampusWheelDateTimePickerDialog(
    title: String,
    fieldLabel: String,
    initialDate: LocalDate,
    initialTime: LocalTime,
    onDismissRequest: () -> Unit,
    onConfirm: (LocalDate, LocalTime) -> Unit,
    modifier: Modifier = Modifier,
    initialTab: CampusDateTimePickerTab = CampusDateTimePickerTab.TIME,
    subtitle: String? = null,
    yearRange: IntRange = 1970..2100,
    visible: Boolean = true,
    confirmTestTag: String? = null,
    dismissTestTag: String? = null,
) {
    // Callers mount the picker for one edit session. Keep that session's seed and draft on recreation.
    val seedYear = rememberSaveable { initialDate.year }
    val safeYearRange = remember(yearRange, seedYear) {
        val start = minOf(yearRange.first, seedYear)
        val end = maxOf(yearRange.last, seedYear)
        start..end
    }
    var activeTab by rememberSaveable { mutableStateOf(initialTab) }
    var selectedYear by rememberSaveable { mutableIntStateOf(initialDate.year) }
    var selectedMonth by rememberSaveable { mutableIntStateOf(initialDate.monthValue) }
    var selectedDay by rememberSaveable { mutableIntStateOf(initialDate.dayOfMonth) }
    var selectedHour by rememberSaveable { mutableIntStateOf(initialTime.hour) }
    var selectedMinute by rememberSaveable { mutableIntStateOf(initialTime.minute) }

    val daysInMonth = remember(selectedYear, selectedMonth) {
        YearMonth.of(selectedYear, selectedMonth).lengthOfMonth()
    }
    val clampedDay = selectedDay.coerceIn(1, daysInMonth)
    if (clampedDay != selectedDay) {
        selectedDay = clampedDay
    }

    val years = remember(safeYearRange) { safeYearRange.toList() }
    val months = remember { (1..12).toList() }
    val days = remember(daysInMonth) { (1..daysInMonth).toList() }
    val hours = remember { (0..23).toList() }
    val minutes = remember { (0..59).toList() }

    val glass = LocalUiStyle.current.usesGlassMaterials
    val dismissRequest = rememberSingleDialogDismissRequest(visible, onDismissRequest)
    val containerColor = MaterialTheme.colorScheme.surfaceContainerLow

    CampusDialogContainer(
        visible = visible,
        modifier = modifier,
    ) { dialogModifier ->
        Dialog(
            onDismissRequest = dismissRequest,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .pointerInput(dismissRequest) {
                            detectTapGestures { dismissRequest() }
                        },
                )
                GlassNestedSurface {
                    Surface(
                        modifier = dialogModifier
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                            .fillMaxWidth()
                            .widthIn(max = 420.dp)
                            .glassWindowMaterial(PICKER_CARD_SHAPE, containerColor),
                        shape = PICKER_CARD_SHAPE,
                        color = if (glass) Color.Transparent else containerColor,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = if (glass) 0.dp else 2.dp,
                        shadowElevation = if (glass) 0.dp else 8.dp,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 22.dp, bottom = 14.dp, start = 20.dp, end = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (subtitle != null) {
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = fieldLabel,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.weight(1f))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    DateTimeTabPill(
                                        text = "${selectedYear}年${selectedMonth}月${clampedDay}日",
                                        selected = activeTab == CampusDateTimePickerTab.DATE,
                                        onClick = { activeTab = CampusDateTimePickerTab.DATE },
                                        modifier = Modifier.testTag("datetime_picker_date_tab"),
                                    )
                                    DateTimeTabPill(
                                        text = formatClock(selectedHour, selectedMinute),
                                        selected = activeTab == CampusDateTimePickerTab.TIME,
                                        onClick = { activeTab = CampusDateTimePickerTab.TIME },
                                        modifier = Modifier.testTag("datetime_picker_time_tab"),
                                    )
                                }
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(top = 8.dp, start = 20.dp, end = 20.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp)
                                    .height(WHEEL_ITEM_HEIGHT * WHEEL_VISIBLE_ROWS),
                            ) {
                                val guideColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                HorizontalDivider(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = WHEEL_ITEM_HEIGHT, start = 24.dp, end = 24.dp),
                                    color = guideColor,
                                )
                                HorizontalDivider(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = WHEEL_ITEM_HEIGHT, start = 24.dp, end = 24.dp),
                                    color = guideColor,
                                )

                                when (activeTab) {
                                    CampusDateTimePickerTab.DATE -> {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 20.dp),
                                            horizontalArrangement = Arrangement.SpaceEvenly,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            WheelColumn(
                                                items = years,
                                                selectedIndex = (selectedYear - safeYearRange.first)
                                                    .coerceIn(0, years.lastIndex),
                                                onSelectIndex = { index ->
                                                    selectedYear = years[index]
                                                },
                                                circular = false,
                                                itemLabel = { "${it}年" },
                                                modifier = Modifier
                                                    .weight(1.25f)
                                                    .testTag("datetime_picker_year_wheel"),
                                            )
                                            WheelColumn(
                                                items = months,
                                                selectedIndex = (selectedMonth - 1).coerceIn(0, months.lastIndex),
                                                onSelectIndex = { index ->
                                                    selectedMonth = months[index]
                                                },
                                                circular = true,
                                                itemLabel = { "${it}月" },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("datetime_picker_month_wheel"),
                                            )
                                            key(daysInMonth) {
                                                WheelColumn(
                                                    items = days,
                                                    selectedIndex = (clampedDay - 1).coerceIn(0, days.lastIndex),
                                                    onSelectIndex = { index ->
                                                        selectedDay = days[index]
                                                    },
                                                    circular = true,
                                                    itemLabel = { "${it}日" },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("datetime_picker_day_wheel"),
                                                )
                                            }
                                        }
                                    }

                                    CampusDateTimePickerTab.TIME -> {
                                        Row(
                                            modifier = Modifier.fillMaxSize(),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            WheelColumn(
                                                items = hours,
                                                selectedIndex = selectedHour.coerceIn(0, hours.lastIndex),
                                                onSelectIndex = { index ->
                                                    selectedHour = hours[index]
                                                },
                                                circular = true,
                                                itemLabel = { it.toString().padStart(2, '0') },
                                                modifier = Modifier
                                                    .width(84.dp)
                                                    .testTag("datetime_picker_hour_wheel"),
                                            )
                                            Spacer(Modifier.width(36.dp))
                                            WheelColumn(
                                                items = minutes,
                                                selectedIndex = selectedMinute.coerceIn(0, minutes.lastIndex),
                                                onSelectIndex = { index ->
                                                    selectedMinute = minutes[index]
                                                },
                                                circular = true,
                                                itemLabel = { it.toString().padStart(2, '0') },
                                                modifier = Modifier
                                                    .width(84.dp)
                                                    .testTag("datetime_picker_minute_wheel"),
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 12.dp, start = 16.dp, end = 16.dp)
                                    .height(48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .dateTimeGlassControl(concentricRoundedCornerShape(28.dp, 16.dp))
                                        .clip(concentricRoundedCornerShape(28.dp, 16.dp))
                                        .clickable(
                                            role = Role.Button,
                                            onClick = dismissRequest,
                                        )
                                        .then(
                                            if (dismissTestTag != null) Modifier.testTag(dismissTestTag) else Modifier,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "取消",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(20.dp)
                                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .dateTimeGlassControl(concentricRoundedCornerShape(28.dp, 16.dp))
                                        .clip(concentricRoundedCornerShape(28.dp, 16.dp))
                                        .clickable(
                                            role = Role.Button,
                                            onClick = {
                                                val date = LocalDate.of(selectedYear, selectedMonth, clampedDay)
                                                val time = LocalTime.of(selectedHour, selectedMinute)
                                                onConfirm(date, time)
                                            },
                                        )
                                        .then(
                                            if (confirmTestTag != null) Modifier.testTag(confirmTestTag) else Modifier,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "确定",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A static control surface; interaction and semantics remain on the existing component. */
@Composable
private fun Modifier.dateTimeGlassControl(shape: Shape, selected: Boolean = false): Modifier {
    if (LocalUiStyle.current != UiStyle.COMMA_GLASS) return this
    val neutral = commaControlBacking()
    val backing = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.30f).compositeOver(neutral)
        else neutral
    return background(backing, shape).commaControlGlassPane(shape, MaterialTheme.colorScheme.surfaceContainerHigh)
}

@Composable
private fun DateTimeCapsulePill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val comma = LocalUiStyle.current == UiStyle.COMMA_GLASS && enabled
    Surface(
        modifier = modifier
            .then(if (comma) Modifier.dateTimeGlassControl(CircleShape) else Modifier)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        shape = CircleShape,
        color = if (comma) Color.Transparent else containerColor,
        contentColor = if (comma) MaterialTheme.colorScheme.onSurface else contentColor,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DateTimeTabPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f)
    }
    val comma = LocalUiStyle.current == UiStyle.COMMA_GLASS
    val contentColor = if (comma) {
        MaterialTheme.colorScheme.onSurface
    } else if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Surface(
        modifier = modifier
            .then(if (comma) Modifier.dateTimeGlassControl(CircleShape, selected) else Modifier)
            .clip(CircleShape)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected },
        shape = CircleShape,
        color = if (comma) Color.Transparent else containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun <T> WheelColumn(
    items: List<T>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    circular: Boolean,
    itemLabel: (T) -> String,
    modifier: Modifier = Modifier,
    itemHeight: Dp = WHEEL_ITEM_HEIGHT,
) {
    if (items.isEmpty()) return
    val size = items.size
    val virtualCount = if (circular) size * WHEEL_CIRCULAR_CYCLES else size
    // Recreate the viewport from the saved draft, including when the day range changes.
    val listState = remember(size, circular) {
        val clamped = selectedIndex.coerceIn(0, size - 1)
        val initialVirtualIndex = if (circular) {
            val mid = (virtualCount / 2) - ((virtualCount / 2) % size)
            mid + clamped
        } else {
            clamped
        }
        LazyListState(firstVisibleItemIndex = initialVirtualIndex)
    }
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val itemHeightPx = with(LocalDensity.current) { itemHeight.toPx() }
    val latestOnSelect by rememberUpdatedState(onSelectIndex)

    val centeredVirtualIndex by remember(listState, itemHeightPx, virtualCount) {
        derivedStateOf {
            val offsetAdvance = if (listState.firstVisibleItemScrollOffset > itemHeightPx / 2f) 1 else 0
            (listState.firstVisibleItemIndex + offsetAdvance).coerceIn(0, virtualCount - 1)
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { centeredVirtualIndex }
            .distinctUntilChanged()
            .drop(1)
            .collect { virtualIndex ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                latestOnSelect(virtualIndex % size)
            }
    }

    val selectedColor = MaterialTheme.colorScheme.onSurface
    val unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)

    LazyColumn(
        state = listState,
        flingBehavior = flingBehavior,
        contentPadding = PaddingValues(vertical = itemHeight),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxHeight(),
    ) {
        items(
            count = virtualCount,
            contentType = { "wheel_item" },
        ) { virtualIndex ->
            val actualIndex = virtualIndex % size
            val isSelected = virtualIndex == centeredVirtualIndex
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .semantics { selected = isSelected }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (!isSelected) {
                            scope.launch {
                                listState.animateScrollToItem(virtualIndex)
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = itemLabel(items[actualIndex]),
                    fontSize = if (isSelected) 21.sp else 17.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) selectedColor else unselectedColor,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun formatClock(hour: Int, minute: Int): String =
    hour.toString().padStart(2, '0') + ":" + minute.toString().padStart(2, '0')

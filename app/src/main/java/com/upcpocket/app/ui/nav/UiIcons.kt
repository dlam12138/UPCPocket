package com.upcpocket.app.ui.nav

import com.upcpocket.app.ui.icons.CampusIcons
import androidx.compose.ui.graphics.vector.ImageVector
import com.upcpocket.app.plugin.ui.UiIcon

/** 业务插件只提供稳定图标枚举；Compose 图标由宿主统一映射，避免泄漏 UI 类型。 */
fun UiIcon.filledIcon(): ImageVector = when (this) {
    UiIcon.ELECTRICITY -> CampusIcons.Filled.Bolt
    UiIcon.CLASSROOM -> CampusIcons.Filled.MeetingRoom
    UiIcon.LIBRARY -> CampusIcons.Filled.LocalLibrary
    UiIcon.CURRICULUM -> CampusIcons.Filled.NotebookText
    UiIcon.INSIGHTS -> CampusIcons.Filled.Insights
    UiIcon.ACADEMIC -> CampusIcons.Filled.Landmark
    UiIcon.FLOOR_PLAN -> CampusIcons.Filled.Layers
    UiIcon.COURSE_PROGRESS -> CampusIcons.Filled.ListTodo
    UiIcon.ASSIGNMENTS -> CampusIcons.Filled.ClipboardList
    UiIcon.TIMER -> CampusIcons.Filled.Timer
    UiIcon.TIMETABLE -> CampusIcons.Filled.CalendarMonth
    UiIcon.TODO -> CampusIcons.Filled.Checklist
    UiIcon.WALLET -> CampusIcons.Filled.AccountBalanceWallet
    UiIcon.RECHARGE -> CampusIcons.Filled.Payments
    UiIcon.DIRECTORY -> CampusIcons.Filled.ContactBook
    UiIcon.ACTIVITIES -> CampusIcons.Filled.Award
    UiIcon.PORTAL -> CampusIcons.Filled.BriefcaseBusiness
    UiIcon.ASSISTANT -> CampusIcons.Filled.Sparkles
    UiIcon.LOST_FOUND -> CampusIcons.Filled.Inventory2
    UiIcon.DINING -> CampusIcons.Filled.Utensils
    UiIcon.COURSE_EVAL -> CampusIcons.Filled.Assessment
    UiIcon.APPS -> CampusIcons.Filled.Apps
    UiIcon.MAP -> CampusIcons.Filled.Map
}

fun UiIcon.outlinedIcon(): ImageVector = when (this) {
    UiIcon.ELECTRICITY -> CampusIcons.Outlined.Bolt
    UiIcon.CLASSROOM -> CampusIcons.Outlined.MeetingRoom
    UiIcon.LIBRARY -> CampusIcons.Outlined.LocalLibrary
    UiIcon.CURRICULUM -> CampusIcons.Outlined.NotebookText
    UiIcon.INSIGHTS -> CampusIcons.Outlined.Insights
    UiIcon.ACADEMIC -> CampusIcons.Outlined.Landmark
    UiIcon.FLOOR_PLAN -> CampusIcons.Outlined.Layers
    UiIcon.COURSE_PROGRESS -> CampusIcons.Outlined.ListTodo
    UiIcon.ASSIGNMENTS -> CampusIcons.Outlined.ClipboardList
    UiIcon.TIMER -> CampusIcons.Outlined.Timer
    UiIcon.TIMETABLE -> CampusIcons.Outlined.CalendarMonth
    UiIcon.TODO -> CampusIcons.Outlined.Checklist
    UiIcon.WALLET -> CampusIcons.Outlined.AccountBalanceWallet
    UiIcon.RECHARGE -> CampusIcons.Outlined.Payments
    UiIcon.DIRECTORY -> CampusIcons.Outlined.ContactBook
    UiIcon.ACTIVITIES -> CampusIcons.Outlined.Award
    UiIcon.PORTAL -> CampusIcons.Outlined.BriefcaseBusiness
    UiIcon.ASSISTANT -> CampusIcons.Outlined.Sparkles
    UiIcon.LOST_FOUND -> CampusIcons.Outlined.Inventory2
    UiIcon.DINING -> CampusIcons.Outlined.Utensils
    UiIcon.COURSE_EVAL -> CampusIcons.Outlined.Assessment
    UiIcon.APPS -> CampusIcons.Outlined.Apps
    UiIcon.MAP -> CampusIcons.Outlined.Map
}

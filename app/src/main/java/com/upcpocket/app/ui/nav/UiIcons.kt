package com.upcpocket.app.ui.nav

import com.upcpocket.app.ui.icons.CampusIcons
import androidx.compose.ui.graphics.vector.ImageVector
import com.upcpocket.app.plugin.ui.UiIcon

/** 业务插件只提供稳定图标枚举；Compose 图标由宿主统一映射，避免泄漏 UI 类型。 */
fun UiIcon.filledIcon(): ImageVector = when (this) {
    UiIcon.ELECTRICITY -> CampusIcons.Filled.Bolt
    UiIcon.CLASSROOM -> CampusIcons.Filled.MeetingRoom
    UiIcon.LIBRARY -> CampusIcons.AutoMirrored.Filled.MenuBook
    UiIcon.INSIGHTS -> CampusIcons.Filled.Insights
    UiIcon.TIMER -> CampusIcons.Filled.Timer
    UiIcon.TIMETABLE -> CampusIcons.Filled.CalendarMonth
    UiIcon.TODO -> CampusIcons.Filled.Checklist
    UiIcon.WALLET -> CampusIcons.Filled.AccountBalanceWallet
    UiIcon.RECHARGE -> CampusIcons.Filled.Payments
    UiIcon.APPS -> CampusIcons.Filled.Apps
    UiIcon.MAP -> CampusIcons.Filled.Map
}

fun UiIcon.outlinedIcon(): ImageVector = when (this) {
    UiIcon.ELECTRICITY -> CampusIcons.Outlined.Bolt
    UiIcon.CLASSROOM -> CampusIcons.Outlined.MeetingRoom
    UiIcon.LIBRARY -> CampusIcons.AutoMirrored.Outlined.MenuBook
    UiIcon.INSIGHTS -> CampusIcons.Outlined.Insights
    UiIcon.TIMER -> CampusIcons.Outlined.Timer
    UiIcon.TIMETABLE -> CampusIcons.Outlined.CalendarMonth
    UiIcon.TODO -> CampusIcons.Outlined.Checklist
    UiIcon.WALLET -> CampusIcons.Outlined.AccountBalanceWallet
    UiIcon.RECHARGE -> CampusIcons.Outlined.Payments
    UiIcon.APPS -> CampusIcons.Outlined.Apps
    UiIcon.MAP -> CampusIcons.Outlined.Map
}

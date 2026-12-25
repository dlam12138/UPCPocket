package com.upcpocket.app.ui.guide

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.upcpocket.app.data.prefs.UiPrefs

enum class AutoGuidePrompt {
    NONE,
    ONBOARDING,
    WHATS_NEW,
}

data class InstallTimeInfo(
    val firstInstallTimeMs: Long,
    val lastUpdateTimeMs: Long,
) {
    /** 覆盖安装后更新时间显著晚于首次安装时间，用于识别老用户升级。 */
    val isUpgradedInstall: Boolean
        get() = firstInstallTimeMs > 0L && lastUpdateTimeMs > firstInstallTimeMs + 60_000L
}

@Suppress("DEPRECATION")
internal fun readInstallTimeInfo(context: Context): InstallTimeInfo = runCatching {
    val pm = context.packageManager
    val pkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        pm.getPackageInfo(context.packageName, 0)
    }
    InstallTimeInfo(
        firstInstallTimeMs = pkg.firstInstallTime,
        lastUpdateTimeMs = pkg.lastUpdateTime,
    )
}.getOrDefault(InstallTimeInfo(0L, 0L))

private fun isExistingInstallation(
    storedPrefs: UiPrefs,
    accountHasSavedCredentials: Boolean,
    installTime: InstallTimeInfo,
): Boolean = storedPrefs.onboardingCompleted ||
    storedPrefs.lastSeenGuideRelease.isNotBlank() ||
    storedPrefs.hasLegacyStoredPrefs ||
    accountHasSavedCredentials ||
    installTime.isUpgradedInstall

/**
 * 决定启动进入首页稳定态后是否自动展示首次引导或版本更新引导。
 *
 * 与自动更新弹窗共用门禁条件，避免桌面组件直达、待办通知跳转或已有弹层时抢占界面。
 */
internal fun resolveAutoGuidePrompt(
    storedPrefs: UiPrefs?,
    accountHasSavedCredentials: Boolean,
    installTime: InstallTimeInfo,
    currentReleaseId: String,
    hasWhatsNewItems: Boolean,
    homePageSettled: Boolean,
    currentEntryResumed: Boolean,
    pendingComponentNavigation: Boolean,
    pendingTodoNavigation: Boolean,
    agendaEditorVisible: Boolean,
    homeInteractionActive: Boolean,
    imeVisible: Boolean,
    blockingOverlayVisible: Boolean,
    alreadyEvaluatedThisSession: Boolean,
): AutoGuidePrompt {
    if (storedPrefs == null || alreadyEvaluatedThisSession) return AutoGuidePrompt.NONE
    val gatesOpen = homePageSettled &&
        currentEntryResumed &&
        !pendingComponentNavigation &&
        !pendingTodoNavigation &&
        !agendaEditorVisible &&
        !homeInteractionActive &&
        !imeVisible &&
        !blockingOverlayVisible
    if (!gatesOpen) return AutoGuidePrompt.NONE

    val existing = isExistingInstallation(storedPrefs, accountHasSavedCredentials, installTime)
    if (!existing) return AutoGuidePrompt.ONBOARDING

    return if (currentReleaseId.isNotBlank() &&
        storedPrefs.lastSeenGuideRelease != currentReleaseId &&
        hasWhatsNewItems
    ) {
        AutoGuidePrompt.WHATS_NEW
    } else {
        AutoGuidePrompt.NONE
    }
}

/**
 * 若老用户升级到无更新亮点的版本且尚未写入引导标记，静默补记完成状态，
 * 避免后续误判为全新安装。
 */
internal fun shouldSilentlySyncGuideState(
    storedPrefs: UiPrefs?,
    accountHasSavedCredentials: Boolean,
    installTime: InstallTimeInfo,
    currentReleaseId: String,
    hasWhatsNewItems: Boolean,
): Boolean {
    if (storedPrefs == null) return false
    if (!isExistingInstallation(storedPrefs, accountHasSavedCredentials, installTime)) return false
    if (hasWhatsNewItems && currentReleaseId.isNotBlank() && storedPrefs.lastSeenGuideRelease != currentReleaseId) {
        return false
    }
    return !storedPrefs.onboardingCompleted ||
        (currentReleaseId.isNotBlank() && storedPrefs.lastSeenGuideRelease != currentReleaseId)
}

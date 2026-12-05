package com.upcpocket.app.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.IntentSanitizer

/** Receives only the explicit, private PackageInstaller callback for our current session. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != UpdateInstaller.ACTION_INSTALL_STATUS) return
        val data = intent.data ?: return
        if (data.scheme != "upcpocket-update" || data.host != "install" || data.pathSegments.size != 2) return
        val sessionId = data.pathSegments[0].toIntOrNull() ?: return
        val token = data.pathSegments[1]
        if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != sessionId) return
        val store = UpdateInstallationStore.get(context)
        if (!store.matches(sessionId, token)) return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, Int.MIN_VALUE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                if (!store.transition(sessionId, token, UpdateInstallStatus.AWAITING_CONFIRMATION)) return
                val confirmation = runCatching {
                    if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    }
                }.getOrNull()
                val safe = confirmation?.let { safeSystemConfirmation(context, it, sessionId) }
                val launched = safe != null && runCatching { context.startActivity(safe); true }.getOrDefault(false)
                if (!launched) store.confirmationUnavailable(sessionId, token)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                if (store.transition(sessionId, token, UpdateInstallStatus.VERIFYING)) store.refresh()
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> store.transition(sessionId, token, UpdateInstallStatus.CANCELLED)
            PackageInstaller.STATUS_FAILURE_BLOCKED -> store.transition(sessionId, token, UpdateInstallStatus.BLOCKED)
            PackageInstaller.STATUS_FAILURE, PackageInstaller.STATUS_FAILURE_CONFLICT,
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, PackageInstaller.STATUS_FAILURE_INVALID,
            PackageInstaller.STATUS_FAILURE_STORAGE, PackageInstaller.STATUS_FAILURE_TIMEOUT ->
                store.transition(sessionId, token, UpdateInstallStatus.FAILED)
            else -> store.transition(sessionId, token, UpdateInstallStatus.RESULT_UNKNOWN)
        }
    }
}

private fun safeSystemConfirmation(context: Context, supplied: Intent, sessionId: Int): Intent? = runCatching {
    if (supplied.hasExtra(PackageInstaller.EXTRA_SESSION_ID) &&
        supplied.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != sessionId) return null
    val grants = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
    if (supplied.flags and grants != 0 || supplied.selector != null || supplied.clipData != null) return null
    val resolved = context.packageManager.resolveActivity(supplied, 0)?.activityInfo ?: return null
    val flags = resolved.applicationInfo.flags
    if (!resolved.exported || flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0 ||
        resolved.packageName == context.packageName) return null
    if (supplied.action != "android.content.pm.action.CONFIRM_INSTALL") return null
    val pinned = Intent(supplied).setClassName(resolved.packageName, resolved.name)
    val builder = IntentSanitizer.Builder().allowComponent(pinned.component!!).allowFlags(pinned.flags)
    pinned.action?.let(builder::allowAction)
    pinned.`package`?.let(builder::allowPackage)
    pinned.data?.let { uri -> builder.allowData { it == uri } }
    pinned.type?.let(builder::allowType)
    pinned.categories?.forEach { builder.allowCategory(it) }
    builder.allowExtra(PackageInstaller.EXTRA_SESSION_ID, Int::class.javaObjectType)
    builder.allowExtra(Intent.EXTRA_RETURN_RESULT, Boolean::class.javaObjectType)
    builder.allowExtra(Intent.EXTRA_PACKAGE_NAME, String::class.java)
    // A cancelled session can leave an older installer task behind; each confirmation needs its own task.
    builder.build().sanitizeByThrowing(pinned)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
}.getOrNull()

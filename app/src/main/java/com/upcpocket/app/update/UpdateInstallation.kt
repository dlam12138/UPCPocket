package com.upcpocket.app.update

import android.content.Context
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class UpdateInstallStatus {
    SUBMITTED, AWAITING_CONFIRMATION, CONFIRMATION_UNAVAILABLE, CANCELLED, BLOCKED,
    FAILED, VERIFYING, INSTALLED, RESULT_UNKNOWN;

    val isInProgress: Boolean get() = this in setOf(SUBMITTED, AWAITING_CONFIRMATION, VERIFYING)
}

class UpdateInstallSession internal constructor(internal val session: Int, internal val token: String) {
    override fun toString(): String = "UpdateInstallSession(redacted)"
}

data class UpdateInstallation(
    val versionCode: Int,
    val status: UpdateInstallStatus,
    val session: UpdateInstallSession? = null,
    val requiresCleanup: Boolean = false,
) {
    val isInProgress: Boolean get() = status.isInProgress || requiresCleanup
    val canCancel: Boolean get() = requiresCleanup || status == UpdateInstallStatus.SUBMITTED || status == UpdateInstallStatus.AWAITING_CONFIRMATION
}

internal fun shouldRecoverUncommitted(committed: Boolean, writingHere: Boolean, ownedByApp: Boolean): Boolean =
    !committed && !writingHere && ownedByApp

/** A single private, bounded record; all callbacks must match both session and random capability. */
internal class UpdateInstallationStore internal constructor(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("update-installation", Context.MODE_PRIVATE)
    private var activeWriteSession: Int? = null
    private val mutable = MutableStateFlow(read())
    val state: StateFlow<UpdateInstallation?> = mutable

    private fun read(): UpdateInstallation? {
        val version = prefs.getInt("version", 0)
        val status = runCatching { UpdateInstallStatus.valueOf(prefs.getString("status", "") ?: "") }.getOrNull()
        val session = prefs.getInt("session", -1)
        val token = prefs.getString("token", null)
        val key = if (session >= 0 && token != null) UpdateInstallSession(session, token) else null
        return if (version > 0 && status != null) UpdateInstallation(version, status, key, prefs.getBoolean("cleanup", false)) else null
    }

    @Synchronized fun begin(session: Int, version: Int): String? {
        if (session < 0 || version <= 0 || mutable.value?.isInProgress == true) return null
        val token = UUID.randomUUID().toString()
        if (!prefs.edit().putInt("session", session).putInt("version", version)
                .putString("token", token).putBoolean("cleanup", false).putString("status", UpdateInstallStatus.SUBMITTED.name).commit()) return null
        activeWriteSession = session
        mutable.value = UpdateInstallation(version, UpdateInstallStatus.SUBMITTED, UpdateInstallSession(session, token))
        return token
    }

    @Synchronized fun matches(session: Int, token: String?): Boolean =
        session >= 0 && token != null && token == prefs.getString("token", null) &&
            session == prefs.getInt("session", -1) && mutable.value?.status != UpdateInstallStatus.INSTALLED

    @Synchronized fun transition(session: Int, token: String?, status: UpdateInstallStatus): Boolean {
        if (!matches(session, token)) return false
        val current = mutable.value ?: return false
        if (current.status == status) return false
        if (current.status !in setOf(UpdateInstallStatus.SUBMITTED, UpdateInstallStatus.AWAITING_CONFIRMATION,
                UpdateInstallStatus.RESULT_UNKNOWN)) return false
        if (status == UpdateInstallStatus.SUBMITTED || status == UpdateInstallStatus.INSTALLED) return false
        if (!prefs.edit().putString("status", status.name).commit()) return false
        mutable.value = current.copy(status = status)
        return true
    }

    @Synchronized fun confirmationUnavailable(session: Int, token: String?) {
        cleanupFailedSession(session, token, UpdateInstallStatus.AWAITING_CONFIRMATION, UpdateInstallStatus.CONFIRMATION_UNAVAILABLE)
    }

    @Synchronized fun writeFailed(session: Int, token: String) {
        cleanupFailedSession(session, token, UpdateInstallStatus.SUBMITTED, UpdateInstallStatus.FAILED)
    }

    /** Retain the record until the failed session is gone or safely abandoned. */
    private fun cleanupFailedSession(session: Int, token: String?, expected: UpdateInstallStatus, failure: UpdateInstallStatus) {
        if (!matches(session, token)) return
        val current = mutable.value ?: return
        if (current.status != expected) return
        if (!prefs.edit().putString("status", failure.name).putBoolean("cleanup", true).commit()) return
        mutable.value = current.copy(status = failure, requiresCleanup = true)
        val version = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode }.getOrNull()
        if (version == null) return
        if (version >= current.versionCode) { reconcile(version); return }
        val installer = app.packageManager.packageInstaller
        val result = runCatching { installer.getSessionInfo(session) }
        if (result.isFailure) return
        val info = result.getOrNull()
        if (info != null && (info.installerPackageName != app.packageName || info.appPackageName != app.packageName ||
                runCatching { installer.abandonSession(session) }.isFailure)) return
        if (prefs.edit().putBoolean("cleanup", false).commit()) {
            mutable.value = mutable.value?.copy(requiresCleanup = false)
        }
    }

    @Synchronized fun commitIfCurrent(session: Int, token: String, commit: () -> Unit): Boolean {
        if (!matches(session, token) || mutable.value?.status != UpdateInstallStatus.SUBMITTED) return false
        commit()
        activeWriteSession = null
        return true
    }

    @Synchronized fun finishWrite(session: Int) {
        if (activeWriteSession == session) activeWriteSession = null
    }

    /** Only the recorded session for this package may be abandoned. */
    @Synchronized fun cancelCurrent(expected: UpdateInstallSession?): Boolean {
        if (expected == null || !matches(expected.session, expected.token)) return false
        val installed = refresh() ?: return false
        if (!matches(expected.session, expected.token)) return false
        val current = mutable.value ?: return false
        if (installed >= current.versionCode || !current.canCancel) return false
        val session = prefs.getInt("session", -1)
        val token = prefs.getString("token", null) ?: return false
        val installer = app.packageManager.packageInstaller
        val info = runCatching { installer.getSessionInfo(session) }.getOrNull()
        if (info == null || info.installerPackageName != app.packageName || info.appPackageName != app.packageName ||
            !matches(session, token)) {
            refresh()
            return false
        }
        if (runCatching { installer.abandonSession(session) }.isFailure) {
            refresh()
            return false
        }
        activeWriteSession = null
        val actualVersion = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode }.getOrNull()
        if (actualVersion == null || actualVersion >= current.versionCode) {
            reconcile(actualVersion, sessionExists = false)
            return false
        }
        if (!matches(session, token)) return false
        if (!prefs.edit().putBoolean("cleanup", false).putString("status", UpdateInstallStatus.CANCELLED.name).commit()) return false
        mutable.value = current.copy(status = UpdateInstallStatus.CANCELLED, requiresCleanup = false)
        return true
    }

    @Synchronized fun reconcile(installedVersion: Long?, sessionExists: Boolean? = null) {
        val current = mutable.value ?: return
        val status = when {
            installedVersion != null && installedVersion >= current.versionCode -> UpdateInstallStatus.INSTALLED
            current.status == UpdateInstallStatus.VERIFYING -> UpdateInstallStatus.RESULT_UNKNOWN
            sessionExists == false && current.status in setOf(UpdateInstallStatus.SUBMITTED, UpdateInstallStatus.AWAITING_CONFIRMATION) -> UpdateInstallStatus.RESULT_UNKNOWN
            else -> return
        }
        if (status == current.status) return
        if (prefs.edit().putString("status", status.name).putBoolean("cleanup", false).commit()) mutable.value = current.copy(status = status, requiresCleanup = false)
    }

    @Synchronized fun refresh(): Long? {
        val version = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode }.getOrNull()
        val session = prefs.getInt("session", -1)
        val installer = app.packageManager.packageInstaller
        val infoResult = if (session < 0) Result.success(null) else runCatching { installer.getSessionInfo(session) }
        val info = infoResult.getOrNull()
        val exists = if (infoResult.isSuccess) info != null else null
        if (version != null && mutable.value?.let { version < it.versionCode && it.status == UpdateInstallStatus.SUBMITTED } == true &&
            info != null && shouldRecoverUncommitted(
                committed = info.isCommitted,
                writingHere = activeWriteSession == session,
                ownedByApp = info.installerPackageName == app.packageName && info.appPackageName == app.packageName,
            )
        ) {
            val token = prefs.getString("token", null)
            if (matches(session, token)) {
                if (runCatching { installer.abandonSession(session) }.isSuccess) {
                    transition(session, token, UpdateInstallStatus.FAILED)
                } else {
                    // Keep the session cancellable and prevent replacement while it may still exist.
                }
            }
        }
        if (exists == false && mutable.value?.requiresCleanup == true) {
            if (prefs.edit().putBoolean("cleanup", false).commit()) {
                mutable.value = mutable.value?.copy(requiresCleanup = false)
            }
        }
        reconcile(version, exists)
        return version
    }

    companion object {
        @Volatile private var instance: UpdateInstallationStore? = null
        fun get(context: Context): UpdateInstallationStore = instance ?: synchronized(this) {
            instance ?: UpdateInstallationStore(context).also { instance = it }
        }
    }
}

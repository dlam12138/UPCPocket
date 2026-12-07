package com.upcpocket.app.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateControllerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun installationCallbacksAreBoundToCurrentSessionAndVersion() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("update-installation", Context.MODE_PRIVATE).edit().clear().commit()
        val store = UpdateInstallationStore(context)
        val first = store.begin(101, 57)!!
        assertTrue(store.state.value!!.isInProgress)
        assertFalse(store.transition(102, first, UpdateInstallStatus.FAILED))
        assertFalse(store.transition(101, "invalid", UpdateInstallStatus.FAILED))
        assertTrue(store.transition(101, first, UpdateInstallStatus.AWAITING_CONFIRMATION))
        assertTrue(store.transition(101, first, UpdateInstallStatus.CANCELLED))
        val second = store.begin(102, 58)!!
        assertFalse(store.transition(101, first, UpdateInstallStatus.FAILED))
        assertTrue(store.transition(102, second, UpdateInstallStatus.VERIFYING))
        store.reconcile(58)
        assertEquals(UpdateInstallStatus.INSTALLED, store.state.value!!.status)
        assertFalse(store.transition(102, second, UpdateInstallStatus.FAILED))
    }

    @Test
    fun duplicatePendingConfirmationIsRejectedButResultStillAccepted() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("update-installation", Context.MODE_PRIVATE).edit().clear().commit()
        val store = UpdateInstallationStore(context)
        val token = store.begin(108, 61)!!
        assertTrue(store.transition(108, token, UpdateInstallStatus.AWAITING_CONFIRMATION))
        assertFalse(store.transition(108, token, UpdateInstallStatus.AWAITING_CONFIRMATION))
        assertEquals(UpdateInstallStatus.AWAITING_CONFIRMATION, store.state.value!!.status)
        assertTrue(store.transition(108, token, UpdateInstallStatus.VERIFYING))
        assertEquals(UpdateInstallStatus.VERIFYING, store.state.value!!.status)
    }

    @Test
    fun restartedUncommittedSessionIsDistinctFromLiveWriteAndOtherSessions() {
        assertTrue(shouldRecoverUncommitted(committed = false, writingHere = false, ownedByApp = true))
        assertFalse(shouldRecoverUncommitted(committed = false, writingHere = true, ownedByApp = true))
        assertFalse(shouldRecoverUncommitted(committed = true, writingHere = false, ownedByApp = true))
        assertFalse(shouldRecoverUncommitted(committed = false, writingHere = false, ownedByApp = false))
    }

    @Test
    fun cancellationBlocksLateCommitAndAllowsRetry() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("update-installation", Context.MODE_PRIVATE).edit().clear().commit()
        val store = UpdateInstallationStore(context)
        val token = store.begin(106, 60)!!
        assertTrue(store.transition(106, token, UpdateInstallStatus.CANCELLED))
        var committed = false
        assertFalse(store.commitIfCurrent(106, token) { committed = true })
        assertFalse(committed)
        assertNotNull(store.begin(107, 60))
        assertFalse(store.transition(106, token, UpdateInstallStatus.FAILED))
    }

    @Test
    fun unresolvedConfirmationSessionBlocksReplacementUntilGone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("update-installation", Context.MODE_PRIVATE)
        prefs.edit().clear().putInt("session", 999999).putInt("version", Int.MAX_VALUE)
            .putString("token", "synthetic-token").putString("status", UpdateInstallStatus.CONFIRMATION_UNAVAILABLE.name)
            .putBoolean("cleanup", true).commit()
        val store = UpdateInstallationStore(context)
        assertTrue(store.state.value!!.isInProgress)
        assertEquals(null, store.begin(203, 58))
        store.refresh()
        assertFalse(store.state.value!!.requiresCleanup)
        assertEquals(UpdateInstallStatus.CONFIRMATION_UNAVAILABLE, store.state.value!!.status)
        assertNotNull(store.begin(203, 58))
    }

    @Test
    fun writeFailureRetainsFailureAndIgnoresStaleSession() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("update-installation", Context.MODE_PRIVATE).edit().clear().commit()
        val store = UpdateInstallationStore(context)
        val token = store.begin(999998, Int.MAX_VALUE)!!
        store.writeFailed(999998, "wrong-token")
        assertEquals(UpdateInstallStatus.SUBMITTED, store.state.value!!.status)
        store.writeFailed(999998, token)
        assertEquals(UpdateInstallStatus.FAILED, store.state.value!!.status)
        assertFalse(store.state.value!!.requiresCleanup)
        assertNotNull(store.begin(999997, 58))
        store.writeFailed(999998, token)
        assertEquals(UpdateInstallStatus.SUBMITTED, store.state.value!!.status)
    }

    @Test
    fun staleCancellationCannotCancelReplacementSession() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("update-installation", Context.MODE_PRIVATE).edit().clear().commit()
        val store = UpdateInstallationStore(context)
        val first = store.begin(201, 57)!!
        val observed = store.state.value!!.session
        assertTrue(store.transition(201, first, UpdateInstallStatus.AWAITING_CONFIRMATION))
        assertTrue(store.state.value!!.canCancel)
        assertTrue(store.transition(201, first, UpdateInstallStatus.CANCELLED))
        val second = store.begin(202, 58)!!
        assertFalse(store.cancelCurrent(observed))
        assertTrue(store.matches(202, second))
        assertEquals(UpdateInstallStatus.SUBMITTED, store.state.value!!.status)
    }

    @Test
    fun unavailableConfirmationCannotBeOverwrittenByAbortedCallback() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("update-installation", Context.MODE_PRIVATE).edit().clear().commit()
        val store = UpdateInstallationStore(context)
        val token = store.begin(104, 60)!!
        assertTrue(store.transition(104, token, UpdateInstallStatus.AWAITING_CONFIRMATION))
        assertTrue(store.transition(104, token, UpdateInstallStatus.CONFIRMATION_UNAVAILABLE))
        assertFalse(store.transition(104, token, UpdateInstallStatus.CANCELLED))
        assertEquals(UpdateInstallStatus.CONFIRMATION_UNAVAILABLE, store.state.value!!.status)
        assertNotNull(store.begin(105, 60))
    }

    @Test
    fun installationStateSurvivesRestartAndChecksInstalledVersion() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("update-installation", Context.MODE_PRIVATE).edit().clear().commit()
        val first = UpdateInstallationStore(context)
        first.begin(103, 59)!!
        val restored = UpdateInstallationStore(context)
        restored.reconcile(58, sessionExists = false)
        assertEquals(UpdateInstallStatus.RESULT_UNKNOWN, restored.state.value!!.status)
        restored.reconcile(59)
        assertEquals(UpdateInstallStatus.INSTALLED, restored.state.value!!.status)
    }

    private class MutableClock(var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = current
    }

    private fun manifest(code: Int = 23) = UpdateManifest(
        versionName = "2.0.${code - 20}",
        versionCode = code,
        minSdk = 31,
        tag = "v2.0.${code - 20}",
        assetName = "UPC-Pocket-2.0.${code - 20}.apk",
        sizeBytes = 300_000,
        sha256 = "ab".repeat(32),
        publishedAt = "2026-11-06T03:30:00Z",
        notes = listOf("one", "two", "three"),
    )

    private fun update(code: Int = 23) = VerifiedUpdate(manifest(code), "one")

    private fun source() = UpdateSource(
        id = "one",
        label = "one",
        baseUrl = "https://example.com/one",
        publicKeyBase64 = "unused",
        cleartextAllowed = false,
        allowedRedirectHosts = setOf("example.com"),
    )

    private fun controller(
        scope: kotlinx.coroutines.CoroutineScope,
        clock: MutableClock,
        checker: suspend (List<UpdateSource>) -> UpdateCheckOutcome,
        downloader: suspend (
            UpdateManifest,
            List<UpdateSource>,
            (String, Int, Int) -> Unit,
            (Long) -> Unit,
        ) -> UpdateDownloadOutcome = { _, _, _, _ -> UpdateDownloadOutcome.Failure(UpdateDownloadFailure.INTERNAL) },
        stateStore: UpdateStateStore? = null,
    ): UpdateController {
        val root = temporaryFolder.newFolder()
        return UpdateController(
            scope = scope,
            installedVersionName = "2.0.1",
            installedVersionCode = 22,
            sources = listOf(source()),
            stateStore = stateStore ?: UpdateStateStore(File(root, "state.json")),
            storage = UpdateStorage(File(root, "cache")),
            checker = checker,
            downloader = downloader,
            apkVerifier = null,
            installer = null,
            clock = clock,
            ioDispatcher = (scope.coroutineContext[ContinuationInterceptor] as? CoroutineDispatcher) ?: Dispatchers.IO,
        )
    }

    @Test
    fun automaticCheckRunsForEachForegroundWithShortDuplicateDedupe() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-06T00:00:00Z"))
        val calls = AtomicInteger()
        val controller = controller(scope = this, clock = clock, checker = {
            calls.incrementAndGet()
            UpdateCheckOutcome.UpToDate
        })
        controller.onForeground()
        advanceUntilIdle()
        assertEquals(1, calls.get())
        controller.onForeground()
        advanceUntilIdle()
        assertEquals(1, calls.get())

        clock.current = clock.current.plusMillis(999)
        controller.onForeground()
        advanceUntilIdle()
        assertEquals(1, calls.get())

        // Still the same day: a new foreground transition is checked.
        clock.current = clock.current.plusMillis(1)
        controller.onForeground()
        advanceUntilIdle()
        assertEquals(2, calls.get())
    }

    @Test
    fun disabledAutomaticCheckNeverRunsButManualDoes() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-06T00:00:00Z"))
        val calls = AtomicInteger()
        val controller = controller(scope = this, clock = clock, checker = {
            calls.incrementAndGet()
            UpdateCheckOutcome.UpToDate
        })
        controller.setAutoCheckEnabled(false)
        controller.onForeground()
        advanceUntilIdle()
        assertEquals(0, calls.get())
        controller.checkNow()
        advanceUntilIdle()
        assertEquals(1, calls.get())
        assertFalse(controller.state.value.autoCheckEnabled)
    }

    @Test
    fun duplicateManualChecksShareOneRequestAndOpenDialogAtEnd() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-06T00:00:00Z"))
        val gate = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val update = VerifiedUpdate(manifest(), "one")
        val controller = controller(scope = this, clock = clock, checker = {
            calls.incrementAndGet()
            gate.await()
            UpdateCheckOutcome.Available(update)
        })
        controller.checkNow()
        runCurrent()
        assertEquals(1, calls.get())
        controller.checkNow()
        runCurrent()
        assertEquals(1, calls.get())
        assertTrue(controller.state.value.checking)
        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(controller.state.value.checking)
        assertTrue(controller.state.value.dialogOpen)
        assertNotNull(controller.state.value.available)
    }

    @Test
    fun automaticAvailableOpensAnAutomaticPrompt() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-06T00:00:00Z"))
        val controller = controller(scope = this, clock = clock, checker = {
            UpdateCheckOutcome.Available(update())
        })
        controller.onForeground()
        advanceUntilIdle()
        assertNotNull(controller.state.value.available)
        assertTrue(controller.state.value.dialogOpen)
        assertEquals(UpdatePromptSource.AUTOMATIC, controller.state.value.promptSource)
        assertFalse(controller.state.value.checking)
    }

    @Test
    fun dismissClosesPromptWithoutRemovingAvailableUpdate() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-06T00:00:00Z"))
        val update = VerifiedUpdate(manifest(), "one")
        val controller = controller(scope = this, clock = clock, checker = { UpdateCheckOutcome.Available(update) })
        controller.checkNow()
        advanceUntilIdle()
        controller.dismissDialog()
        assertFalse(controller.state.value.dialogOpen)
        assertEquals(23, controller.state.value.available?.manifest?.versionCode)
    }

    @Test
    fun explicitSkipSuppressesSameAndOlderAutomaticVersionsButManualCheckStillOpens() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-06T00:00:00Z"))
        var offeredCode = 24
        val store = UpdateStateStore(File(temporaryFolder.newFolder(), "state.json"))
        val controller = controller(
            scope = this,
            clock = clock,
            checker = { UpdateCheckOutcome.Available(update(offeredCode)) },
            stateStore = store,
        )

        controller.checkNow()
        advanceUntilIdle()
        assertEquals(UpdatePromptSource.MANUAL, controller.state.value.promptSource)
        controller.skipVersionReminder(24)
        assertEquals(24, store.read().dismissedVersionCode)
        assertFalse(controller.state.value.dialogOpen)

        offeredCode = 23
        clock.current = clock.current.plusMillis(1_000)
        controller.onForeground()
        advanceUntilIdle()
        assertFalse(controller.state.value.dialogOpen)

        offeredCode = 24
        clock.current = clock.current.plusMillis(1_000)
        controller.onForeground()
        advanceUntilIdle()
        assertFalse(controller.state.value.dialogOpen)

        controller.checkNow()
        advanceUntilIdle()
        assertTrue(controller.state.value.dialogOpen)
        assertEquals(UpdatePromptSource.MANUAL, controller.state.value.promptSource)
    }

    @Test
    fun closingPromptDoesNotPersistSkipAndHigherVersionPromptsAgain() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-06T00:00:00Z"))
        var offeredCode = 23
        val store = UpdateStateStore(File(temporaryFolder.newFolder(), "state.json"))
        val controller = controller(
            scope = this,
            clock = clock,
            checker = { UpdateCheckOutcome.Available(update(offeredCode)) },
            stateStore = store,
        )

        controller.checkNow()
        advanceUntilIdle()
        controller.dismissDialog()
        assertEquals(0, store.read().dismissedVersionCode)

        controller.onForeground()
        advanceUntilIdle()
        assertTrue(controller.state.value.dialogOpen)
        assertEquals(UpdatePromptSource.AUTOMATIC, controller.state.value.promptSource)

        controller.skipVersionReminder(23)
        offeredCode = 24
        clock.current = clock.current.plusMillis(1_000)
        controller.onForeground()
        advanceUntilIdle()
        assertTrue(controller.state.value.dialogOpen)
        assertEquals(UpdatePromptSource.AUTOMATIC, controller.state.value.promptSource)
        assertEquals(24, controller.state.value.available?.manifest?.versionCode)
    }

    @Test
    fun manualRequestDuringAutomaticCheckMergesIntoOneManualPrompt() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-06T00:00:00Z"))
        val gate = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val controller = controller(scope = this, clock = clock, checker = {
            calls.incrementAndGet()
            gate.await()
            UpdateCheckOutcome.Available(update())
        })

        controller.onForeground()
        runCurrent()
        controller.checkNow()
        runCurrent()
        assertEquals(1, calls.get())
        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(controller.state.value.dialogOpen)
        assertEquals(UpdatePromptSource.MANUAL, controller.state.value.promptSource)
    }

    @Test
    fun duplicateDownloadStartsOnlyOnce() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-06T00:00:00Z"))
        val update = VerifiedUpdate(manifest(), "one")
        val gate = CompletableDeferred<Unit>()
        val downloads = AtomicInteger()
        val controller = controller(
            scope = this,
            clock = clock,
            checker = { UpdateCheckOutcome.Available(update) },
            downloader = { _, _, _, _ ->
                downloads.incrementAndGet()
                gate.await()
                UpdateDownloadOutcome.Success(File(temporaryFolder.root, "x.apk"), "one")
            },
        )
        controller.checkNow()
        advanceUntilIdle()
        controller.startDownload()
        runCurrent()
        controller.startDownload()
        runCurrent()
        assertEquals(1, downloads.get())
        gate.complete(Unit)
        advanceUntilIdle()
        assertTrue(controller.state.value.download is DownloadUiState.Ready)
        assertNull((controller.state.value.download as? DownloadUiState.Failed))
    }

    @Test
    fun concurrentCheckDoesNotReplaceTheUpdateBeingDownloaded() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-06T00:00:00Z"))
        val downloadGate = CompletableDeferred<Unit>()
        val downloadStarted = CompletableDeferred<Unit>()
        val checks = AtomicInteger()
        val original = update(23)
        val newer = update(24)
        val controller = controller(
            scope = this,
            clock = clock,
            checker = {
                when (checks.incrementAndGet()) {
                    1 -> UpdateCheckOutcome.Available(original)
                    else -> UpdateCheckOutcome.Available(newer)
                }
            },
            downloader = { _, _, _, _ ->
                downloadStarted.complete(Unit)
                downloadGate.await()
                UpdateDownloadOutcome.Success(File(temporaryFolder.root, "update.apk"), "one")
            },
        )

        controller.checkNow()
        advanceUntilIdle()
        controller.startDownload()
        runCurrent()
        downloadStarted.await()

        controller.checkNow()
        advanceUntilIdle()
        assertEquals(24, controller.state.value.available?.manifest?.versionCode)
        assertEquals(23, controller.state.value.download?.update?.manifest?.versionCode)
        assertTrue(controller.state.value.download is DownloadUiState.Running)

        downloadGate.complete(Unit)
        advanceUntilIdle()
        val ready = controller.state.value.download as DownloadUiState.Ready
        assertEquals(23, ready.update.manifest.versionCode)
        assertEquals(24, controller.state.value.available?.manifest?.versionCode)
        assertTrue(controller.state.value.dialogOpen)
    }

    @Test
    fun installRechecksTargetAfterVerification() = runTest {
        val root = temporaryFolder.newFolder()
        val storage = UpdateStorage(File(root, "cache"))
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val controller = UpdateController(
            scope = this,
            installedVersionName = "2.0.1",
            installedVersionCode = 22,
            sources = listOf(source()),
            stateStore = UpdateStateStore(File(root, "state.json")),
            storage = storage,
            checker = { UpdateCheckOutcome.Available(update(23)) },
            downloader = { manifest, _, _, _ ->
                UpdateDownloadOutcome.Success(storage.finalFile(manifest.versionCode), "one")
            },
            apkVerifier = object : ApkVerifier {
                override fun verify(file: File, manifest: UpdateManifest): ApkVerification {
                    started.countDown()
                    check(release.await(5, TimeUnit.SECONDS))
                    return ApkVerification.Valid
                }
            },
            installer = null,
            ioDispatcher = (coroutineContext[ContinuationInterceptor] as? CoroutineDispatcher) ?: Dispatchers.IO,
        )
        controller.checkNow()
        advanceUntilIdle()
        controller.startDownload()
        advanceUntilIdle()
        val result = async { controller.prepareInstall() }
        runCurrent()
        try {
            assertTrue(withContext(Dispatchers.IO) { started.await(5, TimeUnit.SECONDS) })
            controller.dismissDialog()
        } finally {
            release.countDown()
        }
        assertEquals(InstallAction.Unavailable(InstallUnavailable.NOT_READY), result.await())
    }

    @Test
    fun readyDownloadKeepsItsManifestAndNewCandidateIsAvailableAfterClosing() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-06T00:00:00Z"))
        val root = temporaryFolder.newFolder()
        val storage = UpdateStorage(File(root, "cache"))
        val checks = AtomicInteger()
        val verifiedInputs = mutableListOf<Pair<File, UpdateManifest>>()
        val controller = UpdateController(
            scope = this,
            installedVersionName = "2.0.1",
            installedVersionCode = 22,
            sources = listOf(source()),
            stateStore = UpdateStateStore(File(root, "state.json")),
            storage = storage,
            checker = {
                when (checks.incrementAndGet()) {
                    1 -> UpdateCheckOutcome.Available(update(23))
                    else -> UpdateCheckOutcome.Available(update(24))
                }
            },
            downloader = { manifest, _, _, _ ->
                val file = storage.finalFile(manifest.versionCode)
                file.writeBytes(byteArrayOf(1, 2, 3))
                UpdateDownloadOutcome.Success(file, "one")
            },
            apkVerifier = object : ApkVerifier {
                override fun verify(file: File, manifest: UpdateManifest): ApkVerification {
                    verifiedInputs += file to manifest
                    return ApkVerification.Valid
                }
            },
            installer = UpdateInstaller(ApplicationProvider.getApplicationContext<Context>(), storage),
            clock = clock,
            installationObserverScope = backgroundScope,
            ioDispatcher = (coroutineContext[ContinuationInterceptor] as? CoroutineDispatcher) ?: Dispatchers.IO,
        )

        controller.checkNow()
        advanceUntilIdle()
        controller.startDownload(update(23))
        advanceUntilIdle()
        assertTrue(controller.state.value.download is DownloadUiState.Ready)

        controller.checkNow()
        advanceUntilIdle()
        assertEquals(24, controller.state.value.available?.manifest?.versionCode)
        assertEquals(23, controller.state.value.download?.update?.manifest?.versionCode)

        val installAction = controller.prepareInstall()
        assertEquals(1, verifiedInputs.size)
        assertEquals(23, verifiedInputs.single().second.versionCode)
        assertEquals(storage.finalFile(23), verifiedInputs.single().first)
        assertTrue(
            installAction is InstallAction.NeedPermission ||
                installAction is InstallAction.Started ||
                installAction == InstallAction.Unavailable(InstallUnavailable.NO_INSTALLER),
        )
        if (installAction is InstallAction.NeedPermission) {
            assertEquals("package", installAction.settingsIntent.data?.scheme)
        }

        controller.dismissDialog()
        assertNull(controller.state.value.download)
        assertEquals(24, controller.state.value.available?.manifest?.versionCode)
        controller.openDialog()
        assertEquals(UpdatePromptSource.MANUAL, controller.state.value.promptSource)
        assertEquals(24, controller.state.value.available?.manifest?.versionCode)
    }

    @Test
    fun dialogActionsRemainBoundToDisplayedCandidateWhenLatestCandidateChanges() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-06T00:00:00Z"))
        val root = temporaryFolder.newFolder()
        val store = UpdateStateStore(File(root, "state.json"))
        var offeredCode = 23
        val controller = UpdateController(
            scope = this,
            installedVersionName = "2.0.1",
            installedVersionCode = 22,
            sources = listOf(source()),
            stateStore = store,
            storage = UpdateStorage(File(root, "cache")),
            checker = { UpdateCheckOutcome.Available(update(offeredCode)) },
            downloader = { manifest, _, _, _ ->
                UpdateDownloadOutcome.Success(File(root, "download-${manifest.versionCode}.apk"), "one")
            },
            apkVerifier = null,
            installer = null,
            clock = clock,
            ioDispatcher = (coroutineContext[ContinuationInterceptor] as? CoroutineDispatcher) ?: Dispatchers.IO,
        )

        controller.checkNow()
        advanceUntilIdle()
        val displayedForDownload = controller.state.value.available!!
        offeredCode = 24
        controller.checkNow()
        advanceUntilIdle()
        assertEquals(24, controller.state.value.available?.manifest?.versionCode)

        // Simulates a click callback from the frame that still displayed version 23.
        controller.startDownload(displayedForDownload)
        advanceUntilIdle()
        assertEquals(23, controller.state.value.download?.update?.manifest?.versionCode)

        controller.dismissDialog()
        controller.openDialog()
        val displayedForSkip = controller.state.value.available!!
        assertEquals(24, displayedForSkip.manifest.versionCode)

        offeredCode = 25
        controller.checkNow()
        advanceUntilIdle()
        assertEquals(25, controller.state.value.available?.manifest?.versionCode)

        // A stale button callback skips only the version that was shown in its frame.
        controller.skipVersionReminder(displayedForSkip.manifest.versionCode)
        assertEquals(24, store.read().dismissedVersionCode)
        assertEquals(25, controller.state.value.available?.manifest?.versionCode)

        controller.onForeground()
        advanceUntilIdle()
        assertEquals(UpdatePromptSource.AUTOMATIC, controller.state.value.promptSource)
        assertEquals(25, controller.state.value.available?.manifest?.versionCode)
    }

    @Test
    fun sameVersionCodeWithDifferentManifestDoesNotRebindPendingDownload() = runTest {
        val clock = MutableClock(Instant.parse("2026-11-06T00:00:00Z"))
        val original = update(23)
        val replacement = original.copy(
            manifest = original.manifest.copy(sha256 = "cd".repeat(32)),
        )
        val checks = AtomicInteger()
        val controller = controller(
            scope = this,
            clock = clock,
            checker = {
                if (checks.incrementAndGet() == 1) {
                    UpdateCheckOutcome.Available(original)
                } else {
                    UpdateCheckOutcome.Available(replacement)
                }
            },
            downloader = { _, _, _, _ ->
                UpdateDownloadOutcome.Success(File(temporaryFolder.root, "original.apk"), "one")
            },
        )

        controller.checkNow()
        advanceUntilIdle()
        controller.startDownload(original)
        advanceUntilIdle()
        controller.checkNow()
        advanceUntilIdle()

        assertEquals(replacement.manifest.sha256, controller.state.value.available?.manifest?.sha256)
        assertEquals(original.manifest.sha256, controller.state.value.download?.update?.manifest?.sha256)
    }
}

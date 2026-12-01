package com.upcpocket.app.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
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

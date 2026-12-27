package com.upcpocket.app.update

import java.io.File
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateRepositoryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private class FakeTransport(
        private val handler: (url: String, source: UpdateSource) -> ByteArray,
    ) : UpdateTransport {
        var fetchCount = 0
        override suspend fun fetch(url: String, source: UpdateSource, maxBytes: Long): ByteArray {
            fetchCount += 1
            return handler(url, source)
        }

        override suspend fun download(
            url: String,
            source: UpdateSource,
            expectedBytes: Long,
            destination: File,
            onProgress: (Long) -> Unit,
        ) = error("not used")
    }

    private fun repository(
        transport: UpdateTransport,
        installedCode: Int = 21,
        installedName: String = "2.0.0",
    ): UpdateRepository = UpdateRepository(
        transport = transport,
        stateStore = stateStore(),
        installedVersionCode = installedCode,
        installedVersionName = installedName,
        sdkInt = 36,
        totalTimeoutMs = 10_000,
        sourceTimeoutMs = 2_000,
    )

    private fun stateStore(): UpdateStateStore =
        UpdateStateStore(File(temporaryFolder.newFolder(), "state.json"))

    private fun signed(
        pair: java.security.KeyPair,
        payload: ByteArray = UpdateTestFixtures.manifest(),
    ): Pair<ByteArray, ByteArray> =
        payload to UpdateTestFixtures.signature(payload, pair.private)

    @Test
    fun switchesSourceWhenSignatureDoesNotMatchManifest() = runTest {
        val pair = UpdateTestFixtures.testKeyPair()
        val other = UpdateTestFixtures.testKeyPair()
        val one = UpdateTestFixtures.source("one", pair)
        val two = UpdateTestFixtures.source("two", pair)
        val good = signed(pair)
        val transport = FakeTransport { url, source ->
            if (source.id == "one") {
                if (url.endsWith("update-next.json")) good.first
                else UpdateTestFixtures.signature(good.first, other.private)
            } else {
                if (url.endsWith("update-next.json")) good.first else good.second
            }
        }
        val outcome = repository(transport).check(listOf(one, two))
        assertTrue(outcome is UpdateCheckOutcome.Available)
        assertEquals("two", (outcome as UpdateCheckOutcome.Available).update.sourceId)
    }

    @Test
    fun rejectsHtmlAndFallsBackToNextSource() = runTest {
        val pair = UpdateTestFixtures.testKeyPair()
        val one = UpdateTestFixtures.source("one", pair)
        val two = UpdateTestFixtures.source("two", pair)
        val good = signed(pair)
        val transport = FakeTransport { url, source ->
            if (source.id == "one") "<html>mirror error</html>".toByteArray()
            else if (url.endsWith("update-next.json")) good.first else good.second
        }
        val outcome = repository(transport).check(listOf(one, two))
        assertTrue(outcome is UpdateCheckOutcome.Available)
    }

    @Test
    fun allSourcesUnavailableIsFailureNotUpToDate() = runTest {
        val pair = UpdateTestFixtures.testKeyPair()
        val sources = listOf(
            UpdateTestFixtures.source("one", pair),
            UpdateTestFixtures.source("two", pair),
        )
        val transport = FakeTransport { _, _ ->
            throw UpdateTransportException(TransportFailure.HTTP_STATUS, 404)
        }
        assertEquals(
            UpdateCheckOutcome.Failure(CheckFailure.SOURCE_UNAVAILABLE),
            repository(transport).check(sources),
        )
    }

    @Test
    fun sameCodeIsUpToDateAndDoesNotOpenAvailable() = runTest {
        val pair = UpdateTestFixtures.testKeyPair()
        val source = UpdateTestFixtures.source("one", pair)
        val payload = UpdateTestFixtures.manifest(versionName = "2.0.1", versionCode = 22)
        val pairBytes = signed(pair, payload)
        val transport = FakeTransport { url, _ ->
            if (url.endsWith("update-next.json")) pairBytes.first else pairBytes.second
        }
        assertEquals(
            UpdateCheckOutcome.UpToDate,
            repository(transport, installedCode = 22, installedName = "2.0.1").check(listOf(source)),
        )
    }

    @Test
    fun verifiedOlderMetadataIsRejectedAfterHigherSeenVersion() = runTest {
        val pair = UpdateTestFixtures.testKeyPair()
        val source = UpdateTestFixtures.source("one", pair)
        val payload = UpdateTestFixtures.manifest(versionName = "2.0.1", versionCode = 22)
        val bytes = signed(pair, payload)
        val store = stateStore()
        store.write(UpdateState(highestVerifiedVersionCode = 23))
        val repository = UpdateRepository(
            transport = FakeTransport { url, _ ->
                if (url.endsWith("update-next.json")) bytes.first else bytes.second
            },
            stateStore = store,
            installedVersionCode = 21,
            installedVersionName = "2.0.0",
            sdkInt = 36,
        )
        assertEquals(
            UpdateCheckOutcome.Failure(CheckFailure.STALE_METADATA),
            repository.check(listOf(source)),
        )
    }

    @Test
    fun unsupportedMinSdkIsReportedAsUnsupportedNotUpdate() = runTest {
        val pair = UpdateTestFixtures.testKeyPair()
        val source = UpdateTestFixtures.source("one", pair)
        val payload = UpdateTestFixtures.manifest(minSdk = 99)
        val bytes = signed(pair, payload)
        val transport = FakeTransport { url, _ ->
            if (url.endsWith("update-next.json")) bytes.first else bytes.second
        }
        val outcome = repository(transport).check(listOf(source))
        assertTrue(outcome is UpdateCheckOutcome.UnsupportedDevice)
        assertEquals(23, (outcome as UpdateCheckOutcome.UnsupportedDevice).update.manifest.versionCode)
    }

    @Test
    fun signedWrongPackageStopsAsInvalidMetadata() = runTest {
        val pair = UpdateTestFixtures.testKeyPair()
        val source = UpdateTestFixtures.source("one", pair)
        val payload = UpdateTestFixtures.manifest(packageName = "com.example.app")
        val bytes = signed(pair, payload)
        val transport = FakeTransport { url, _ ->
            if (url.endsWith("update-next.json")) bytes.first else bytes.second
        }
        assertEquals(
            UpdateCheckOutcome.Failure(CheckFailure.INVALID_METADATA),
            repository(transport).check(listOf(source)),
        )
    }

    @Test
    fun badSignatureOnOnlySourceIsFailure() = runTest {
        val pair = UpdateTestFixtures.testKeyPair()
        val source = UpdateTestFixtures.source("one", pair)
        val payload = UpdateTestFixtures.manifest()
        val signature = UpdateTestFixtures.signature(payload, UpdateTestFixtures.testKeyPair().private)
        val transport = FakeTransport { url, _ ->
            if (url.endsWith("update-next.json")) payload else signature
        }
        assertEquals(
            UpdateCheckOutcome.Failure(CheckFailure.SIGNATURE_INVALID),
            repository(transport).check(listOf(source)),
        )
    }
    @Test
    fun choosesNewestCompatibleSignedSourceAndKeepsHistoricalFloor() = runTest {
        val key = UpdateTestFixtures.testKeyPair()
        val mirror = UpdateTestFixtures.source("mirror", key)
        val official = UpdateTestFixtures.source("official", key)
        val newerUnsupported = UpdateTestFixtures.source("unsupported", key)
        val bytes = mapOf(
            "mirror" to signed(key, UpdateTestFixtures.manifest(versionCode = 24)),
            "official" to signed(key, UpdateTestFixtures.manifest(versionCode = 25)),
            "unsupported" to signed(key, UpdateTestFixtures.manifest(versionCode = 30, minSdk = 99)),
        )
        val store = stateStore()
        store.write(UpdateState(highestVerifiedVersionCode = 23))
        val repo = UpdateRepository(FakeTransport { url, source ->
            val pair = bytes.getValue(source.id)
            if (url.endsWith(".json")) pair.first else pair.second
        }, store, 21, "2.0.0", 36)
        val result = repo.check(listOf(mirror, official, newerUnsupported)) as UpdateCheckOutcome.Available
        assertEquals("official", result.update.sourceId)
        assertEquals(25, result.update.manifest.versionCode)
        assertEquals(25, store.read().highestVerifiedVersionCode)
        assertEquals("official", store.read().lastSuccessfulSourceId)
    }

    @Test
    fun unavailableOrTimedOutLaterSourceKeepsEarlierCandidate() = runTest {
        val key = UpdateTestFixtures.testKeyPair()
        val mirror = UpdateTestFixtures.source("mirror", key)
        val official = UpdateTestFixtures.source("official", key)
        val bytes = signed(key)
        val transport = object : UpdateTransport {
            override suspend fun fetch(url: String, source: UpdateSource, maxBytes: Long): ByteArray {
                if (source.id == "official") delay(10_000)
                return if (url.endsWith(".json")) bytes.first else bytes.second
            }
            override suspend fun download(url: String, source: UpdateSource, expectedBytes: Long, destination: File, onProgress: (Long) -> Unit) = error("not used")
        }
        val repo = UpdateRepository(transport, stateStore(), 21, "2.0.0", 36, totalTimeoutMs = 100, sourceTimeoutMs = 1000)
        assertEquals("mirror", (repo.check(listOf(mirror, official)) as UpdateCheckOutcome.Available).update.sourceId)
        val unavailable = FakeTransport { url, source ->
            if (source.id == "official") throw UpdateTransportException(TransportFailure.NETWORK)
            if (url.endsWith(".json")) bytes.first else bytes.second
        }
        assertEquals("mirror", (repository(unavailable).check(listOf(mirror, official)) as UpdateCheckOutcome.Available).update.sourceId)
    }

    @Test
    fun signedInvalidCandidateDoesNotHideGoodCandidate() = runTest {
        val key = UpdateTestFixtures.testKeyPair()
        val bad = UpdateTestFixtures.source("bad", key)
        val good = UpdateTestFixtures.source("good", key)
        val bytes = mapOf("bad" to signed(key, "{}".toByteArray()), "good" to signed(key))
        val result = repository(FakeTransport { url, source ->
            val pair = bytes.getValue(source.id)
            if (url.endsWith(".json")) pair.first else pair.second
        }).check(listOf(bad, good))
        assertEquals("good", (result as UpdateCheckOutcome.Available).update.sourceId)
    }

    @Test
    fun externalCancellationIsPropagated() = runTest {
        val key = UpdateTestFixtures.testKeyPair()
        val source = UpdateTestFixtures.source("one", key)
        val transport = object : UpdateTransport {
            override suspend fun fetch(url: String, source: UpdateSource, maxBytes: Long): ByteArray {
                delay(10_000)
                error("unexpected")
            }
            override suspend fun download(url: String, source: UpdateSource, expectedBytes: Long, destination: File, onProgress: (Long) -> Unit) = error("not used")
        }
        val job = async { repository(transport).check(listOf(source)) }
        kotlinx.coroutines.yield()
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
    }

    @Test
    fun unsupportedNewerVersionWinsOverCurrentAndStaleSources() = runTest {
        val key = UpdateTestFixtures.testKeyPair()
        val current = UpdateTestFixtures.source("current", key)
        val stale = UpdateTestFixtures.source("stale", key)
        val unsupported = UpdateTestFixtures.source("unsupported", key)
        val bytes = mapOf(
            "current" to signed(key, UpdateTestFixtures.manifest(versionCode = 56)),
            "stale" to signed(key, UpdateTestFixtures.manifest(versionCode = 55)),
            "unsupported" to signed(key, UpdateTestFixtures.manifest(versionCode = 60, minSdk = 99)),
        )
        val store = stateStore()
        store.write(UpdateState(highestVerifiedVersionCode = 56))
        val repo = UpdateRepository(FakeTransport { url, source ->
            val pair = bytes.getValue(source.id)
            if (url.endsWith(".json")) pair.first else pair.second
        }, store, 56, "2.2.0", 36)
        val outcome = repo.check(listOf(current, stale, unsupported)) as UpdateCheckOutcome.UnsupportedDevice
        assertEquals(60, outcome.update.manifest.versionCode)
        assertEquals(56, store.read().highestVerifiedVersionCode)
    }

    @Test
    fun unsupportedBelowHistoricalFloorIsStale() = runTest {
        val key = UpdateTestFixtures.testKeyPair()
        val source = UpdateTestFixtures.source("unsupported", key)
        val bytes = signed(key, UpdateTestFixtures.manifest(versionCode = 60, minSdk = 99))
        val store = stateStore()
        store.write(UpdateState(highestVerifiedVersionCode = 61))
        val repo = UpdateRepository(FakeTransport { url, _ ->
            if (url.endsWith(".json")) bytes.first else bytes.second
        }, store, 56, "2.2.0", 36)
        assertEquals(UpdateCheckOutcome.Failure(CheckFailure.STALE_METADATA), repo.check(listOf(source)))
        assertEquals(61, store.read().highestVerifiedVersionCode)
    }

    @Test
    fun hybridPqDualSignatureEnforcedAndBlocksDowngradeOn101Plus() = runTest {
        val vec = org.json.JSONObject(UpdateTestFixtures.readResource("mldsa65-vector.json").toString(Charsets.UTF_8))
        val pqPub = vec.getString("publicKeyBase64")
        val pqPayload = java.util.Base64.getDecoder().decode(vec.getString("payloadBase64"))
        val pqSig = java.util.Base64.getDecoder().decode(vec.getString("signatureBase64"))
        val ecdsa = UpdateTestFixtures.testKeyPair()
        val source = UpdateTestFixtures.source("pq-one", ecdsa, pqPublicKeyBase64 = pqPub)

        // Missing PQ sig (404) for legacy v89 <= installed 101 returns transitional UpToDate.
        val legacyPayload = UpdateTestFixtures.manifest(versionName = "2.2.3", versionCode = 89)
        val legacySig = UpdateTestFixtures.signature(legacyPayload, ecdsa.private)
        val legacyTransport = FakeTransport { url, _ ->
            when {
                url.endsWith("update-next.json") -> legacyPayload
                url.endsWith("update-next.sig") -> legacySig
                else -> throw UpdateTransportException(TransportFailure.HTTP_STATUS, 404)
            }
        }
        assertEquals(
            UpdateCheckOutcome.UpToDate,
            repository(legacyTransport, installedCode = 101, installedName = "2.2.4-preview.12").check(listOf(source)),
        )

        // Missing PQ sig (404) for v101+ is rejected as SIGNATURE_INVALID (prevents downgrade).
        val v101Payload = UpdateTestFixtures.manifest(versionName = "2.2.4", versionCode = 101)
        val v101Sig = UpdateTestFixtures.signature(v101Payload, ecdsa.private)
        val missingPqTransport = FakeTransport { url, _ ->
            when {
                url.endsWith("update-next.json") -> v101Payload
                url.endsWith("update-next.sig") -> v101Sig
                else -> throw UpdateTransportException(TransportFailure.HTTP_STATUS, 404)
            }
        }
        assertEquals(
            UpdateCheckOutcome.Failure(CheckFailure.SIGNATURE_INVALID),
            repository(missingPqTransport, installedCode = 100, installedName = "2.2.4-preview.11").check(listOf(source)),
        )

        // Bad PQ sig with valid ECDSA sig is rejected as SIGNATURE_INVALID.
        val validManifestForBadPq = UpdateTestFixtures.manifest(versionName = "2.2.4", versionCode = 102)
        val badPqTransport = FakeTransport { url, _ ->
            when {
                url.endsWith("update-next.json") -> validManifestForBadPq
                url.endsWith("update-next.sig") -> UpdateTestFixtures.signature(validManifestForBadPq, ecdsa.private)
                else -> pqSig.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
            }
        }
        assertEquals(
            UpdateCheckOutcome.Failure(CheckFailure.SIGNATURE_INVALID),
            repository(badPqTransport, installedCode = 101, installedName = "2.2.4-preview.12").check(listOf(source)),
        )

        // Direct MlDsa65Verifier check on the real vector payload ensures Go/Kotlin interop stays intact.
        assertTrue(MlDsa65Verifier(pqPub).verify(pqPayload, pqSig))
    }

}

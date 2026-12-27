package com.upcpocket.app.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

data class VerifiedUpdate(
    val manifest: UpdateManifest,
    val sourceId: String,
)

sealed interface UpdateCheckOutcome {
    data class Available(val update: VerifiedUpdate) : UpdateCheckOutcome
    data object UpToDate : UpdateCheckOutcome
    data class UnsupportedDevice(val update: VerifiedUpdate) : UpdateCheckOutcome
    data class Failure(val reason: CheckFailure) : UpdateCheckOutcome
}

enum class CheckFailure {
    SOURCE_UNAVAILABLE,
    SIGNATURE_INVALID,
    INVALID_METADATA,
    STALE_METADATA,
    TIMEOUT,
    INTERNAL,
}

enum class CheckStage {
    MANIFEST,
    SIGNATURE,
    VERIFY,
    PARSE,
    POLICY,
}

/**
 * 检查更新：同一候选源取 update-next.json + update-next.sig，先验签原始字节再解析。
 *
 * 最近成功源仅改变尝试顺序。某个源返回坏签名/不同步内容时切下一个源；已经验签但
 * 版本过旧的清单不能覆盖本机最高已见版本。公开镜像的 SHA 文本从不作为真实性依据。
 */
class UpdateRepository(
    private val transport: UpdateTransport,
    private val stateStore: UpdateStateStore,
    private val installedVersionCode: Int,
    private val installedVersionName: String,
    private val sdkInt: Int,
    private val totalTimeoutMs: Long = 25_000L,
    private val sourceTimeoutMs: Long = 8_000L,
    private val expectedPackageName: String = UpdateManifestParser.PACKAGE_NAME,
    private val onStage: (sourceId: String, stage: CheckStage, result: String, httpStatus: Int?, elapsedMs: Long) -> Unit = { _, _, _, _, _ -> },
) {
    private val verifierCache = mutableMapOf<String, UpdateSignatureVerifier>()
    private val pqVerifierCache = mutableMapOf<String, MlDsa65Verifier>()

    suspend fun check(sources: List<UpdateSource>): UpdateCheckOutcome {
        if (sources.isEmpty()) return UpdateCheckOutcome.Failure(CheckFailure.INTERNAL)
        return checkSources(sources)
    }

    private suspend fun checkSources(sources: List<UpdateSource>): UpdateCheckOutcome {
        var candidate: VerifiedUpdate? = null
        var unsupportedUpdate: VerifiedUpdate? = null
        var sawStale = false
        var sawBadSignature = false
        var sawInvalidMetadata = false
        var sawTransitionalLegacyCurrent = false
        val highest = stateStore.read().highestVerifiedVersionCode

        val completed = withTimeoutOrNull(totalTimeoutMs) {
            for (source in sources) {
                val started = System.nanoTime()
                val fetched = try {
                    withTimeoutOrNull(sourceTimeoutMs) {
                        val manifestBytes = transport.fetch(
                            source.metadataUrl(),
                            source,
                            UpdateManifestParser.MAX_MANIFEST_BYTES.toLong(),
                        )
                        onStage(
                            source.id,
                            CheckStage.MANIFEST,
                            "OK",
                            null,
                            (System.nanoTime() - started) / 1_000_000,
                        )
                        val signature = transport.fetch(
                            source.signatureUrl(),
                            source,
                            MAX_SIGNATURE_BYTES,
                        )
                        onStage(
                            source.id,
                            CheckStage.SIGNATURE,
                            "OK",
                            null,
                            (System.nanoTime() - started) / 1_000_000,
                        )
                        var pqSignature: ByteArray? = null
                        var pqMissing404 = false
                        if (source.pqPublicKeyBase64.isNotBlank()) {
                            try {
                                pqSignature = transport.fetch(
                                    source.pqSignatureUrl(),
                                    source,
                                    MAX_PQ_SIGNATURE_BYTES,
                                )
                            } catch (e: UpdateTransportException) {
                                if (e.failure == TransportFailure.HTTP_STATUS && e.httpStatus == 404) {
                                    pqMissing404 = true
                                } else {
                                    throw e
                                }
                            }
                        }
                        FetchedMeta(manifestBytes, signature, pqSignature, pqMissing404)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: UpdateTransportException) {
                    onStage(
                        source.id,
                        CheckStage.MANIFEST,
                        e.failure.name,
                        e.httpStatus,
                        (System.nanoTime() - started) / 1_000_000,
                    )
                    continue
                } catch (_: Exception) {
                    onStage(
                        source.id,
                        CheckStage.MANIFEST,
                        "IO",
                        null,
                        (System.nanoTime() - started) / 1_000_000,
                    )
                    continue
                }

                if (fetched == null) {
                    onStage(
                        source.id,
                        CheckStage.MANIFEST,
                        "TIMEOUT",
                        null,
                        (System.nanoTime() - started) / 1_000_000,
                    )
                    continue
                }

                val verifier = verifierCache.getOrPut(source.publicKeyBase64) {
                    UpdateSignatureVerifier(source.publicKeyBase64)
                }
                val verified = verifier.verify(fetched.manifestBytes, fetched.signatureBytes)
                onStage(
                    source.id,
                    CheckStage.VERIFY,
                    if (verified) "OK" else "SIGNATURE_INVALID",
                    null,
                    (System.nanoTime() - started) / 1_000_000,
                )
                if (!verified) {
                    sawBadSignature = true
                    continue
                }

                val requirePq = source.pqPublicKeyBase64.isNotBlank()
                if (requirePq && fetched.pqSignatureBytes != null) {
                    val pqVerifier = pqVerifierCache.getOrPut(source.pqPublicKeyBase64) {
                        MlDsa65Verifier(source.pqPublicKeyBase64)
                    }
                    val pqVerified = pqVerifier.verify(fetched.manifestBytes, fetched.pqSignatureBytes)
                    onStage(
                        source.id,
                        CheckStage.VERIFY,
                        if (pqVerified) "PQ_OK" else "PQ_SIGNATURE_INVALID",
                        null,
                        (System.nanoTime() - started) / 1_000_000,
                    )
                    if (!pqVerified) {
                        sawBadSignature = true
                        continue
                    }
                }

                val parse = UpdateManifestParser.parse(fetched.manifestBytes, expectedPackageName)
                if (parse is ManifestParseResult.Invalid) {
                    sawInvalidMetadata = true
                    onStage(
                        source.id,
                        CheckStage.PARSE,
                        parse.reason.name,
                        null,
                        (System.nanoTime() - started) / 1_000_000,
                    )
                    continue
                }
                val manifest = (parse as ManifestParseResult.Valid).manifest
                if (requirePq && fetched.pqMissing404) {
                    if (manifest.versionCode < PQ_REQUIRED_MIN_VERSION_CODE && manifest.versionCode <= installedVersionCode) {
                        sawTransitionalLegacyCurrent = true
                        onStage(
                            source.id,
                            CheckStage.POLICY,
                            "LEGACY_UP_TO_DATE",
                            null,
                            (System.nanoTime() - started) / 1_000_000,
                        )
                    } else {
                        sawBadSignature = true
                        onStage(
                            source.id,
                            CheckStage.VERIFY,
                            "PQ_SIGNATURE_MISSING",
                            null,
                            (System.nanoTime() - started) / 1_000_000,
                        )
                    }
                    continue
                }
                when (UpdateVersionPolicy.decide(
                    installedVersionCode = installedVersionCode,
                    sdkInt = sdkInt,
                    highestVerifiedCode = highest,
                    manifest = manifest,
                )) {
                    is UpdateVersionDecision.Offer -> {
                        onStage(
                            source.id,
                            CheckStage.POLICY,
                            "UPDATE_AVAILABLE",
                            null,
                            (System.nanoTime() - started) / 1_000_000,
                        )
                        if (manifest.versionCode > (candidate?.manifest?.versionCode ?: -1)) {
                            candidate = VerifiedUpdate(manifest, source.id)
                        }
                    }
                    UpdateVersionDecision.Stale -> {
                        sawStale = true
                        onStage(
                            source.id,
                            CheckStage.POLICY,
                            "STALE",
                            null,
                            (System.nanoTime() - started) / 1_000_000,
                        )
                    }
                    UpdateVersionDecision.UnsupportedDevice -> {
                        if (manifest.versionCode > (unsupportedUpdate?.manifest?.versionCode ?: -1)) {
                            unsupportedUpdate = VerifiedUpdate(manifest, source.id)
                        }
                        onStage(
                            source.id,
                            CheckStage.POLICY,
                            "UNSUPPORTED_SDK",
                            null,
                            (System.nanoTime() - started) / 1_000_000,
                        )
                    }
                    UpdateVersionDecision.NotNewer -> {
                        if (manifest.minSdk <= sdkInt && manifest.versionCode >= highest &&
                            (manifest.versionCode > (candidate?.manifest?.versionCode ?: -1))) {
                            candidate = VerifiedUpdate(manifest, source.id)
                        } else if (manifest.versionCode < highest) {
                            sawStale = true
                        }
                        onStage(
                            source.id,
                            CheckStage.POLICY,
                            "UP_TO_DATE",
                            null,
                            (System.nanoTime() - started) / 1_000_000,
                        )
                    }
                }
            }

            true
        } ?: false

        val selected = candidate
        val state = if (selected != null) {
            stateStore.update { current ->
                if (selected.manifest.versionCode < current.highestVerifiedVersionCode) current
                else current.copy(
                    highestVerifiedVersionCode = maxOf(current.highestVerifiedVersionCode, selected.manifest.versionCode),
                    lastSuccessfulSourceId = selected.sourceId,
                )
            }
        } else stateStore.read()
        if (selected != null && selected.manifest.versionCode >= state.highestVerifiedVersionCode &&
            selected.manifest.versionCode > installedVersionCode) {
            return UpdateCheckOutcome.Available(selected)
        }
        val unsupported = unsupportedUpdate
        if (unsupported != null && unsupported.manifest.versionCode >= state.highestVerifiedVersionCode) {
            return UpdateCheckOutcome.UnsupportedDevice(unsupported)
        }
        if (selected != null && selected.manifest.versionCode >= state.highestVerifiedVersionCode) {
            return UpdateCheckOutcome.UpToDate
        }
        if (selected != null || unsupported != null) sawStale = true
        return when {
            sawStale -> UpdateCheckOutcome.Failure(CheckFailure.STALE_METADATA)
            !completed -> UpdateCheckOutcome.Failure(CheckFailure.TIMEOUT)
            sawInvalidMetadata -> UpdateCheckOutcome.Failure(CheckFailure.INVALID_METADATA)
            sawBadSignature -> UpdateCheckOutcome.Failure(CheckFailure.SIGNATURE_INVALID)
            sawTransitionalLegacyCurrent -> UpdateCheckOutcome.UpToDate
            else -> UpdateCheckOutcome.Failure(CheckFailure.SOURCE_UNAVAILABLE)
        }
    }

    private data class FetchedMeta(
        val manifestBytes: ByteArray,
        val signatureBytes: ByteArray,
        val pqSignatureBytes: ByteArray?,
        val pqMissing404: Boolean,
    )

    private companion object {
        const val MAX_SIGNATURE_BYTES = 1024L
        const val MAX_PQ_SIGNATURE_BYTES = 4096L
        const val PQ_REQUIRED_MIN_VERSION_CODE = 101
    }
}

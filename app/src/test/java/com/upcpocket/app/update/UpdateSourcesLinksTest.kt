package com.upcpocket.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class UpdateSourcesLinksTest {
    private val manifest = UpdateManifest(
        versionName = "2.2.1", versionCode = 57, minSdk = 31,
        tag = "v2.2.1", assetName = "UPC-Pocket-2.2.1.apk",
        sizeBytes = 300_000, sha256 = "ab".repeat(32),
        publishedAt = Instant.parse("2026-12-05T00:00:00Z").toString(), notes = emptyList(),
    )

    @Test fun productionLinksUseExactReleaseAssets() {
        val base = "https://github.com/dlam12138/UPCPocket/releases/download/v2.2.1"
        assertEquals(OfficialReleaseLinks("$base/UPC-Pocket-2.2.1.apk", "$base/SHA256SUMS.txt"),
            UpdateSources.officialReleaseLinks(VerifiedUpdate(manifest, UpdateSources.PRIMARY_ID)))
    }

    @Test fun testSourceAndInvalidPathsHaveNoOfficialLinks() {
        assertNull(UpdateSources.officialReleaseLinks(VerifiedUpdate(manifest, UpdateSources.TEST_ID)))
        assertNull(UpdateSources.officialReleaseLinks(VerifiedUpdate(manifest.copy(tag = "../other"), UpdateSources.OFFICIAL_ID)))
        assertNull(UpdateSources.officialReleaseLinks(VerifiedUpdate(manifest.copy(assetName = "other.apk"), UpdateSources.OFFICIAL_ID)))
    }
}

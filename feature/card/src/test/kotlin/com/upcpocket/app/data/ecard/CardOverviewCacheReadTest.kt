package com.upcpocket.app.data.ecard

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class CardOverviewCacheReadTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun missingAndCorruptFilesAreDistinguished() {
        val path = directory.newFolder()
        val store = DirectCardBalanceStore(path)
        assertFalse(store.currentReadFailed())
        File(path, "card-balance-v2.json").writeText("{invalid")
        assertTrue(store.currentReadFailed())
    }
}

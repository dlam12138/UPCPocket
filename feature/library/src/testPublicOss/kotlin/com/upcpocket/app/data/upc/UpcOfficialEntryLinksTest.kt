package com.upcpocket.app.data.upc

import org.junit.Assert.*
import org.junit.Test

class UpcOfficialEntryLinksTest {
    @Test fun closedEntriesCannotBeOpened() {
        assertTrue(UpcOfficialEntryLinks.chaoxingEntries.isEmpty())
        assertFalse(UpcOfficialEntryLinks.isAllowedChaoxingHost("https://example.invalid"))
    }
}

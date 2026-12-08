package com.upcpocket.app.data.library

import org.junit.Assert.*
import org.junit.Test

class LibraryTimeSearchProtocolTest {
    @Test fun closedSearchDoesNotReturnEmptySuccess() {
        assertThrows(LibrarySeatException::class.java) { LibrarySeatProtocol.parseTimeSearchPage("{}", 1) }
    }
}

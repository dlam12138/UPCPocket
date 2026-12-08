package com.upcpocket.app.data.library

import org.junit.Assert.*
import org.junit.Test

class LibraryReadSessionExpiryTest {
    @Test fun localSessionPublicationRejectsStaleGeneration() = kotlinx.coroutines.runBlocking {
        val repository = LibrarySeatRepository()
        val generation = repository.currentSessionGeneration()
        repository.clearSession()
        val session = LibrarySeatSession("synthetic", LibraryUser("local", "synthetic", "本机样本"))
        assertFalse(repository.publishSessionIfCurrent(session, generation) { true })
        assertNull(repository.session.value)
    }
}

package com.upcpocket.app.data.cardrecharge

import android.util.AtomicFile
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.data.commitAtomicFileWriteForTest
import com.upcpocket.app.platform.crypto.ByteCrypto
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class RechargePendingStoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private val owner = CardRechargeServiceTest.Account().studentIdentity.value!!
    private val record = RechargePending(owner, "12345678-1234-1234-1234-123456789abc", "20")

    /** Synthetic envelope only, independent of Android Keystore and real credentials. */
    private val crypto = object : ByteCrypto {
        override fun encrypt(plain: ByteArray) = byteArrayOf(0x51, 0x41) + plain.map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
        override fun decrypt(stored: ByteArray): ByteArray {
            require(stored.size > 2 && stored[0] == 0x51.toByte() && stored[1] == 0x41.toByte())
            return stored.copyOfRange(2, stored.size).map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
        }
    }

    private fun file(directory: File) = File(directory, CardRechargeProtocol.hash(owner.accountId.value + ":" + owner.studentId) + ".enc")
    private fun failure(block: () -> Unit) {
        assertEquals("P-PENDING-STORE", assertThrows(RechargeFailure::class.java, block).stage)
    }

    @Test
    fun committed_marker_is_recovered_by_a_new_store_with_all_fields_and_without_plaintext() {
        val directory = temporary.newFolder()
        val expected = record.copy(orderId = "1234567890123", payId = "81")
        EncryptedRechargePendingStore(directory, crypto).save(expected)
        assertFalse(file(directory).readText().contains(owner.studentId))
        val restored = EncryptedRechargePendingStore(directory, crypto)
        assertEquals(expected, restored.read(owner))
        // Credential rotation permits read-only recovery of this account's old order.
        assertEquals(expected, restored.read(owner.copy(credentialGeneration = AccountGeneration(2))))
    }

    @Test
    fun sync_failure_is_observable_and_keeps_the_previous_committed_marker() {
        val directory = temporary.newFolder()
        EncryptedRechargePendingStore(directory, crypto).save(record)
        val store = EncryptedRechargePendingStore(directory, crypto, atomicFiles = { path ->
            object : AtomicFile(path) {
                override fun startWrite(): FileOutputStream = object : FileOutputStream(File(path.path + ".new")) {
                    // Simulate a stream whose write returns but whose descriptor cannot sync.
                    override fun write(bytes: ByteArray) = Unit
                }.apply { close() }
            }
        })
        failure { store.save(record.copy(orderId = "1234567890123")) }
        assertEquals(record, EncryptedRechargePendingStore(directory, crypto).read(owner))
    }

    @Test
    fun a_silent_uncommitted_write_cannot_be_acknowledged_as_a_saved_marker() {
        val directory = temporary.newFolder()
        val store = EncryptedRechargePendingStore(directory, crypto, atomicFiles = { path ->
            object : AtomicFile(path) {
                override fun finishWrite(stream: FileOutputStream?) { stream?.close() }
            }
        })
        failure { store.save(record) }
        assertNull(EncryptedRechargePendingStore(directory, crypto).read(owner))
    }

    @Test
    fun readback_compares_every_record_field_and_retains_the_old_base_after_a_silent_commit_failure() {
        val directory = temporary.newFolder()
        EncryptedRechargePendingStore(directory, crypto).save(record)
        val store = EncryptedRechargePendingStore(directory, crypto, atomicFiles = { path ->
            object : AtomicFile(path) {
                override fun finishWrite(stream: FileOutputStream?) { stream?.close() }
            }
        })
        for (updated in listOf(
            record.copy(orderId = "1234567890123"),
            record.copy(payId = "81"),
            record.copy(yuan = "50"),
            record.copy(owner = owner.copy(credentialGeneration = AccountGeneration(2))),
            record.copy(attemptId = "12345678-1234-1234-1234-123456789abd"),
        )) {
            failure { store.save(updated) }
            assertEquals(record, EncryptedRechargePendingStore(directory, crypto).read(owner))
        }
    }

    @Test
    fun closed_build_retains_unknown_pending_after_service_and_store_restart(): Unit { kotlinx.coroutines.runBlocking {
        val directory = temporary.newFolder()
        val first = EncryptedRechargePendingStore(directory, crypto)
        first.save(record)
        val fixture = CardRechargeServiceTest.Fixture(first)
        fixture.service.open()
        val restored = EncryptedRechargePendingStore(directory, crypto)
        val service = CardRechargeService(fixture.history, restored, fixture.transport)
        service.open()
        assertEquals(record, restored.read(owner))
        assertTrue(service.state.value.recoveryRequired)
        assertNull(service.submit("20"))
        assertEquals(0, fixture.requests)
    } }

    @Test
    fun corrupt_committed_marker_blocks_all_writes_and_is_preserved_for_recovery() = runTest {
        val directory = temporary.newFolder()
        val store = EncryptedRechargePendingStore(directory, crypto)
        store.save(record)
        file(directory).writeText("synthetic-corruption")
        val fixture = CardRechargeServiceTest.Fixture(store)
        fixture.service.open()
        assertNull(fixture.service.submit("20"))
        assertEquals(0, fixture.createPosts)
        assertEquals(0, fixture.payPosts)
        assertTrue(fixture.service.state.value.recoveryRequired)
        assertEquals("synthetic-corruption", file(directory).readText())
    }

    @Test
    fun closed_build_never_writes_order_markers(): Unit { kotlinx.coroutines.runBlocking {
        val directoryIsAFile = temporary.newFile()
        val fixture = CardRechargeServiceTest.Fixture(EncryptedRechargePendingStore(directoryIsAFile, crypto))
        fixture.service.open()
        assertNull(fixture.service.submit("20"))
        assertEquals(0, fixture.requests)
        assertTrue(directoryIsAFile.isFile)
    } }

    @Test
    fun closed_build_keeps_pending_marker_without_replacing_progress(): Unit { kotlinx.coroutines.runBlocking {
        val directory = temporary.newFolder()
        val diskStore = EncryptedRechargePendingStore(directory, crypto)
        diskStore.save(record)
        var saves = 0
        val store = object : RechargePendingStore by diskStore {
            override fun save(record: RechargePending) { saves++; error("must not create or replace marker") }
        }
        val fixture = CardRechargeServiceTest.Fixture(store)
        fixture.service.open()
        assertNull(fixture.service.submit("20"))
        assertEquals(0, saves)
        assertEquals(record, diskStore.read(owner))
        assertEquals(0, fixture.requests)
    } }
}

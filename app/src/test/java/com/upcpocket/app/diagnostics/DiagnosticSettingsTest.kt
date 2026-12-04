package com.upcpocket.app.diagnostics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticSettingsTest {
    @Test
    fun loadingBlocksSettingsAndRestartCompletesInterruptedCleanup() = runBlocking {
        val delayed = CompletableDeferred<Boolean>()
        val cleanup = CompletableDeferred<Boolean>()
        var saves = 0
        var attempts = 0
        var collecting = false
        val settings = DiagnosticSettings(
            { collecting = it }, { delayed.await() }, { saves++ },
            { attempts++; cleanup.await() }, this,
        )
        settings.restore()
        yield()
        settings.setEnabled(true)
        assertTrue(settings.state.value.busy)
        assertEquals(0, saves)
        delayed.complete(false)
        yield()
        assertEquals(1, attempts)
        assertFalse(collecting)
        assertTrue(settings.state.value.busy)
        settings.setEnabled(true)
        assertEquals(0, saves)
        cleanup.complete(false)
        yield()
        assertFalse(settings.state.value.busy)
        assertTrue(settings.state.value.message!!.contains("清除未完成"))
        settings.clear()
        yield()
        assertEquals(2, attempts)
    }

    @Test
    fun successfulRestartCleanupLeavesCollectionDisabled() = runBlocking {
        var attempts = 0
        var collecting = true
        val settings = DiagnosticSettings({ collecting = it }, { false }, {}, { attempts++; true }, this)
        settings.restore()
        yield()
        assertFalse(collecting)
        assertFalse(settings.state.value.busy)
        assertEquals(1, attempts)
    }

    @Test
    fun readFailureAndSaveFailureStayPausedAndShowFailure() = runBlocking {
        var collecting = false
        val settings = DiagnosticSettings({ collecting = it }, { error("read") }, { error("save") }, { true }, this)
        settings.restore()
        yield()
        assertFalse(collecting)
        assertTrue(settings.state.value.message!!.contains("读取失败"))
        settings.setEnabled(true)
        yield()
        assertFalse(collecting)
        assertTrue(settings.state.value.message!!.contains("保存失败"))
    }

    @Test
    fun failedDisableSaveRetriesBeforeCleanupAndRemainsDisabledAfterRestart() = runBlocking {
        var persisted = true
        var saves = 0
        var clears = 0
        var collecting = false
        val save: suspend (Boolean) -> Unit = {
            saves++
            if (saves <= 2) error("temporary")
            persisted = it
        }
        val settings = DiagnosticSettings({ collecting = it }, { persisted }, save, { clears++; true }, this)
        settings.restore()
        yield()
        settings.setEnabled(false)
        yield()
        assertFalse(collecting)
        assertTrue(persisted)
        assertTrue(settings.state.value.pendingDisableSave)
        assertTrue(settings.state.value.message!!.contains("停用偏好待保存"))
        settings.clear()
        yield()
        assertTrue(settings.state.value.pendingDisableSave)
        assertTrue(settings.state.value.message!!.contains("停用偏好待保存"))
        settings.clear()
        yield()
        assertFalse(persisted)
        assertFalse(settings.state.value.pendingDisableSave)
        assertEquals(3, saves)
        assertEquals(3, clears)
        val restarted = DiagnosticSettings({ collecting = it }, { persisted }, save, { true }, this)
        restarted.restore()
        yield()
        assertFalse(collecting)
        assertFalse(restarted.state.value.enabled)
    }

    @Test
    fun failedDisableCleanupBlocksEnableUntilRetrySucceeds() = runBlocking {
        var persisted = true
        var collecting = false
        var clears = 0
        var saves = 0
        val settings = DiagnosticSettings(
            { collecting = it }, { persisted }, { saves++; persisted = it },
            { ++clears > 1 }, this,
        )
        settings.restore()
        yield()
        settings.setEnabled(false)
        yield()
        assertFalse(persisted)
        assertTrue(settings.state.value.pendingDisableClear)
        settings.setEnabled(true)
        yield()
        assertFalse(collecting)
        assertFalse(persisted)
        assertEquals(1, saves)
        assertTrue(settings.state.value.message!!.contains("清除未完成"))
        settings.clear()
        yield()
        assertFalse(settings.state.value.pendingDisableClear)
        settings.setEnabled(true)
        yield()
        assertTrue(persisted)
        assertTrue(collecting)
    }

    @Test
    fun cancelledSaveDoesNotContinueToCleanupOrReportOrdinaryFailure() = runBlocking {
        var attempts = 0
        val settings = DiagnosticSettings({}, { true }, { throw CancellationException("cancel") }, { attempts++; true }, this)
        settings.restore()
        yield()
        settings.setEnabled(false)
        yield()
        assertEquals(0, attempts)
        assertEquals(null, settings.state.value.message)
    }

    @Test
    fun failedCleanupIsReportedAndClearCanRetry() = runBlocking {
        var attempts = 0
        val settings = DiagnosticSettings({}, { true }, {}, { ++attempts > 1 }, this)
        settings.restore()
        yield()
        settings.setEnabled(false)
        yield()
        assertTrue(settings.state.value.message!!.contains("清除未完成"))
        settings.clear()
        yield()
        assertEquals(2, attempts)
        assertEquals("诊断记录已清除。", settings.state.value.message)
    }
}

package com.upcpocket.app.data

import android.util.AtomicFile
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicReference
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject

/** Robolectric runs Android AtomicFile against the host filesystem, whose rename may not replace. */
internal fun commitAtomicFileWriteForTest(stream: FileOutputStream?, file: AtomicFile) {
    if (stream == null) return
    runCatching { stream.fd.sync() }
    runCatching { stream.close() }
    val base = file.baseFile
    Files.move(
        File(base.path + ".new").toPath(),
        base.toPath(),
        StandardCopyOption.REPLACE_EXISTING,
    )
}

/** Simulates Android AtomicFile returning normally after a failed rename for one named file. */
internal object AtomicFileCommitFailure {
    private val nextBaseName = AtomicReference<String?>(null)

    fun failNextFor(baseName: String) {
        nextBaseName.set(baseName)
    }

    fun clear() {
        nextBaseName.set(null)
    }

    fun consume(baseName: String): Boolean {
        val expected = nextBaseName.get()
        return expected == baseName && nextBaseName.compareAndSet(expected, null)
    }
}

/** Keep tests deterministic on Windows while preserving AtomicFile's normal write contract. */
@Implements(AtomicFile::class)
internal class AtomicFileHostReplacementShadow {
    @RealObject
    lateinit var atomicFile: AtomicFile

    @Implementation
    fun finishWrite(stream: FileOutputStream?) {
        if (stream != null && AtomicFileCommitFailure.consume(atomicFile.baseFile.name)) {
            runCatching { stream.fd.sync() }
            runCatching { stream.close() }
            return
        }
        commitAtomicFileWriteForTest(stream, atomicFile)
    }
}

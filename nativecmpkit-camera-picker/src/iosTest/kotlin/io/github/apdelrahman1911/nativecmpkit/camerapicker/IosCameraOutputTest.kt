@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.camerapicker

import io.github.apdelrahman1911.nativecmpkit.io.getPath
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSFileManager
import platform.Foundation.NSThread
import kotlin.test.*

class IosCameraOutputTest {
    private val files get() = NSFileManager.defaultManager

    @Test
    fun writeFailureCleansItsOutputBeforeDeliveringAndLeavesPriorSuccess() = runTest {
        lateinit var prior: String
        writeCameraOutput(CameraImageFormat.Png, ::writeEmptyFile) {
            prior = assertNotNull(assertIs<CameraPickerResult.Captured>(it).file.getPath())
        }
        try {
            for (writeThrows in listOf(false, true)) {
                lateinit var failed: String
                val expected = IllegalStateException("application callback failed")
                val error = assertFailsWith<IllegalStateException> {
                    writeCameraOutput(CameraImageFormat.Jpeg, { path ->
                        failed = path
                        assertTrue(writeEmptyFile(path))
                        if (writeThrows) throw IllegalArgumentException("simulated write failure")
                        false
                    }) {
                        assertEquals(CameraFailureReason.Io, assertIs<CameraPickerResult.Failed>(it).reason)
                        assertNotEquals(prior, failed)
                        assertFalse(files.fileExistsAtPath(failed))
                        assertTrue(files.fileExistsAtPath(prior))
                        throw expected
                    }
                }
                assertSame(expected, error)
            }
        } finally {
            files.removeItemAtPath(prior, null)
        }
    }

    @Test
    fun cancellationDuringWriteWaitsForWorkerAndCleansItsOutputWithoutDelivery() = runTest {
        val writing = CompletableDeferred<String>()
        val releaseWrite = CompletableDeferred<Unit>()
        val job = launch {
            writeCameraOutput(CameraImageFormat.Png, { path ->
                // Stand in for a native write that cannot be interrupted by coroutine cancellation.
                assertTrue(writeEmptyFile(path))
                writing.complete(path)
                runBlocking { releaseWrite.await() }
                true
            }) { fail("A cancelled capture must not deliver a result") }
        }
        try {
            val path = writing.await()
            job.cancel()
            assertFalse(job.isCompleted, "Cancellation must wait for the held writer")
            assertTrue(files.fileExistsAtPath(path), "The write still owns its file")
            releaseWrite.complete(Unit)
            job.join()
            assertFalse(files.fileExistsAtPath(path))
        } finally {
            releaseWrite.complete(Unit)
            job.cancelAndJoin()
        }
    }

    @Test
    fun throwingSuccessCallbackKeepsItsTransferredFile() = runTest {
        val expected = IllegalStateException("application callback failed")
        var delivered: String? = null
        try {
            val error = assertFailsWith<IllegalStateException> {
                writeCameraOutput(CameraImageFormat.Jpeg, ::writeEmptyFile) {
                    delivered = assertNotNull(assertIs<CameraPickerResult.Captured>(it).file.getPath())
                    throw expected
                }
            }
            assertSame(expected, error)
            assertTrue(files.fileExistsAtPath(assertNotNull(delivered)))
        } finally {
            delivered?.let { files.removeItemAtPath(it, null) }
        }
    }

    private fun writeEmptyFile(path: String): Boolean {
        assertFalse(NSThread.isMainThread)
        return files.createFileAtPath(path, contents = null, attributes = null)
    }
}

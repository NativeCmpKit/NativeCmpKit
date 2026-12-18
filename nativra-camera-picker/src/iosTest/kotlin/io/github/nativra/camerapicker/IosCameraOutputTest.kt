@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.nativra.camerapicker

import io.github.nativra.io.getPath
import io.github.nativra.io.readByteArray
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSThread
import platform.Foundation.NSUUID
import platform.Foundation.writeToFile
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.posix.chmod
import platform.posix.geteuid
import kotlin.test.*
import kotlin.time.TimeSource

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

    @Test
    fun highResolution12MpEncodingRunsOffMainWithBoundedLatency() = runTest {
        val width = 4000UL
        val height = 3000UL
        val colorSpace = checkNotNull(CGColorSpaceCreateDeviceRGB())
        val image = try {
            val context = checkNotNull(
                CGBitmapContextCreate(
                    data = null,
                    width = width,
                    height = height,
                    bitsPerComponent = 8UL,
                    bytesPerRow = width * 4UL,
                    space = colorSpace,
                    bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value,
                )
            )
            try {
                CGContextSetRGBFillColor(context, 0.2, 0.55, 0.85, 1.0)
                CGContextFillRect(context, CGRectMake(0.0, 0.0, 4000.0, 3000.0))
                val cgImage = checkNotNull(CGBitmapContextCreateImage(context))
                try {
                    UIImage.imageWithCGImage(cgImage)
                } finally {
                    CGImageRelease(cgImage)
                }
            } finally {
                CGContextRelease(context)
            }
        } finally {
            CGColorSpaceRelease(colorSpace)
        }
        var ranOffMain = false
        var outputPath: String? = null
        var capturedFile: io.github.nativra.io.KmpFile? = null
        val started = TimeSource.Monotonic.markNow()
        try {
            writeCameraOutput(
                format = CameraImageFormat.Jpeg,
                write = { path ->
                    ranOffMain = !NSThread.isMainThread
                    val data = UIImageJPEGRepresentation(image, 0.85)
                    data?.writeToFile(path, true) == true
                },
                deliver = { result ->
                    val captured = assertIs<CameraPickerResult.Captured>(result)
                    outputPath = assertNotNull(captured.file.getPath())
                    capturedFile = captured.file
                },
            )
            val elapsedMs = started.elapsedNow().inWholeMilliseconds
            val bytes = assertNotNull(capturedFile).readByteArray()
            assertTrue(bytes.size > 16_384, "Expected non-trivial 12-MP JPEG output, got ${bytes.size} bytes")
            assertEquals(0xFF.toByte(), bytes[0])
            assertEquals(0xD8.toByte(), bytes[1])
            assertTrue(ranOffMain, "12-MP JPEG encoding must execute off the main thread")
            assertTrue(elapsedMs < 30_000L, "12-MP JPEG encoding exceeded bounded latency: ${elapsedMs}ms")
            println("NATIVRA_IOS_CAMERA_12MP_BENCHMARK width=4000 height=3000 elapsed_ms=$elapsedMs off_main=$ranOffMain")
        } finally {
            outputPath?.let { files.removeItemAtPath(it, null) }
        }
    }

    @Test
    fun unwritableOutputDirectoryFailureCleansUpWithoutOrphanFile() = runTest {
        if (geteuid() == 0u) {
            // Inside userns-root simulator containers (e.g. x86sim), CAP_DAC_OVERRIDE
            // bypasses POSIX 0555 directory permissions. A regular file used as the
            // output directory still fails at the kernel open(2) boundary (ENOTDIR)
            // even for UID 0, exercising the exact failure and cleanup path honestly.
            val parentDir = NSTemporaryDirectory() + "nativra-camera-enotdir-" + NSUUID().UUIDString
            assertTrue(files.createDirectoryAtPath(parentDir, true, null, null))
            val blockingFile = "$parentDir/not-a-directory"
            assertTrue(files.createFileAtPath(blockingFile, contents = null, attributes = null))
            try {
                var delivered: CameraPickerResult? = null
                writeCameraOutput(
                    format = CameraImageFormat.Jpeg,
                    write = { path ->
                        assertFalse(NSThread.isMainThread)
                        files.createFileAtPath(path, contents = null, attributes = null)
                    },
                    deliver = { delivered = it },
                    outputDirectory = blockingFile,
                )
                val failed = assertIs<CameraPickerResult.Failed>(delivered)
                assertEquals(CameraFailureReason.Io, failed.reason)
                val entries = files.contentsOfDirectoryAtPath(parentDir, null).orEmpty()
                assertEquals(listOf("not-a-directory"), entries, "Failed write must leave zero orphan files: $entries")
            } finally {
                files.removeItemAtPath(parentDir, null)
            }
            return@runTest
        }
        val readOnlyDir = NSTemporaryDirectory() + "nativra-camera-ro-" + NSUUID().UUIDString
        assertTrue(files.createDirectoryAtPath(readOnlyDir, true, null, null))
        assertEquals(0, chmod(readOnlyDir, 0x16Du)) // 0555
        try {
            var delivered: CameraPickerResult? = null
            writeCameraOutput(
                format = CameraImageFormat.Jpeg,
                write = { path ->
                    assertFalse(NSThread.isMainThread)
                    files.createFileAtPath(path, contents = null, attributes = null)
                },
                deliver = { delivered = it },
                outputDirectory = readOnlyDir,
            )
            val failed = assertIs<CameraPickerResult.Failed>(delivered)
            assertEquals(CameraFailureReason.Io, failed.reason)
            val entries = files.contentsOfDirectoryAtPath(readOnlyDir, null).orEmpty()
            assertTrue(entries.isEmpty(), "Failed write in read-only directory must leave zero orphan files: $entries")
        } finally {
            chmod(readOnlyDir, 0x1C0u) // 0700
            files.removeItemAtPath(readOnlyDir, null)
        }
    }

    private fun writeEmptyFile(path: String): Boolean {
        assertFalse(NSThread.isMainThread)
        return files.createFileAtPath(path, contents = null, attributes = null)
    }
}

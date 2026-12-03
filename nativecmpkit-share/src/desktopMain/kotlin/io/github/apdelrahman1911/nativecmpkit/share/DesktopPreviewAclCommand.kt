package io.github.apdelrahman1911.nativecmpkit.share

import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit.NANOSECONDS
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.TimeoutException

private const val MAX_ACL_OUTPUT_BYTES = 1024 * 1024

internal fun readPreviewAclCommand(builder: ProcessBuilder, timeoutSeconds: Long): String? {
    val deadline = System.nanoTime() + SECONDS.toNanos(timeoutSeconds)
    val process = try {
        builder.start()
    } catch (_: IOException) {
        return null
    }
    // Drain stdout while the process runs so a full pipe cannot prevent completion.
    val stdout = FutureTask { process.inputStream.use { it.readNBytes(MAX_ACL_OUTPUT_BYTES + 1) } }
    val stderr = FutureTask { process.errorStream.use { it.read() } }
    try {
        process.outputStream.close()
        Thread(stdout, "preview-acl-stdout").apply { isDaemon = true }.start()
        Thread(stderr, "preview-acl-stderr").apply { isDaemon = true }.start()
        if (!process.waitFor(deadline - System.nanoTime(), NANOSECONDS) || process.exitValue() != 0) return null
        val bytes = stdout.get(deadline - System.nanoTime(), NANOSECONDS)
        if (bytes.size > MAX_ACL_OUTPUT_BYTES || stderr.get(deadline - System.nanoTime(), NANOSECONDS) != -1) {
            return null
        }
        return bytes.toString(Charsets.UTF_8)
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        return null
    } catch (_: IOException) {
        return null
    } catch (_: ExecutionException) {
        return null
    } catch (_: TimeoutException) {
        return null
    } finally {
        if (process.isAlive) process.destroyForcibly()
        stdout.cancel(true)
        stderr.cancel(true)
    }
}

package io.github.apdelrahman1911.nativecmpkit.sample.utils

import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.io.readByteArray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** A shared permit covers reads, decoding and encoding across previews and exports. */
internal class SampleImageWorkQueue(
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val permit = Semaphore(1)

    suspend fun <T> run(block: suspend () -> T): T = permit.withPermit {
        withContext(dispatcher) {
            currentCoroutineContext().ensureActive()
            val result = block()
            currentCoroutineContext().ensureActive()
            result
        }
    }
}

internal val sampleImageWork = SampleImageWorkQueue()

internal suspend fun prepareSampleImage(file: KmpFile, circleCrop: Boolean): ByteArray =
    sampleImageWork.run {
        val bytes = try {
            file.readByteArray(maxBytes = MAX_SAMPLE_IMAGE_BYTES)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw SampleImageException("The image could not be read. Check file access and the 8 MiB limit.", failure)
        }
        if (bytes.isEmpty()) throw SampleImageException("The selected image is empty.")
        currentCoroutineContext().ensureActive()
        val prepared = try {
            encodeSampleImage(bytes, circleCrop)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: SampleImageException) {
            throw failure
        } catch (failure: Exception) {
            throw SampleImageException("The image is corrupt or unsupported.", failure)
        }
        prepared.also {
            currentCoroutineContext().ensureActive()
            if (it.isEmpty()) throw SampleImageException("The image could not be encoded.")
        }
    }

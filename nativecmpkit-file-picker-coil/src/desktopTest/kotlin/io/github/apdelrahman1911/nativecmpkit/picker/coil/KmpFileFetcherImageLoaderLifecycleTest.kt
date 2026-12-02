package io.github.apdelrahman1911.nativecmpkit.picker.coil

import coil3.ImageLoader
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.Options
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.Buffer as KioBuffer
import kotlinx.io.IOException
import kotlinx.io.RawSource
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Verifies that Coil's real [ImageLoader.execute] pipeline closes the underlying [RawSource]
 * transferred by [KmpFileFetcher] exactly once on decoder failure and mid-decode cancellation.
 */
class KmpFileFetcherImageLoaderLifecycleTest {
    private val content = ByteArray(64) { index -> (index * 7).toByte() }
    private val file: File = Files.createTempFile("nativecmpkit-coil-pipeline", ".bin")
        .toFile()
        .apply { writeBytes(content) }

    @AfterTest
    fun cleanUp() {
        file.delete()
    }

    @Test
    fun decoderFailureClosesTransferredRawSourceExactlyOnce() = runBlocking {
        val rawSource = CountingRawSource(content)
        var opens = 0
        val failure = IOException("synthetic decoder failure")
        val loader = pipelineImageLoader(
            rawSource = rawSource,
            onOpen = { opens++ },
            decoderFactory = FailingDecoder.Factory(failure),
        )
        try {
            val result = withTimeout(5_000L) {
                loader.execute(
                    ImageRequest.Builder(coil3.PlatformContext.INSTANCE)
                        .data(KmpFile(file))
                        .build(),
                )
            }
            assertTrue(result is ErrorResult, "expected ErrorResult, got $result")
            assertTrue(result.throwable is IOException, "expected IOException, got ${result.throwable}")
            assertEquals(failure.message, result.throwable.message)
            assertEquals(1, opens)
            assertTrue(rawSource.readCalls >= 1, "decoder must have read from the transferred source")
            assertEquals(1, rawSource.closeCalls)
        } finally {
            loader.shutdown()
        }
    }

    @Test
    fun cancellationWhileDecodingClosesTransferredRawSourceExactlyOnce() = runBlocking {
        val rawSource = CountingRawSource(content)
        var opens = 0
        val decodeStarted = CompletableDeferred<Unit>()
        val decodeGate = CompletableDeferred<Unit>()
        val loader = pipelineImageLoader(
            rawSource = rawSource,
            onOpen = { opens++ },
            decoderFactory = SuspendingDecoder.Factory(decodeStarted, decodeGate),
        )
        try {
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                loader.execute(
                    ImageRequest.Builder(coil3.PlatformContext.INSTANCE)
                        .data(KmpFile(file))
                        .build(),
                )
            }
            withTimeout(5_000L) { decodeStarted.await() }
            withTimeout(5_000L) { job.cancelAndJoin() }
            assertEquals(1, opens)
            assertTrue(rawSource.readCalls >= 1)
            assertEquals(1, rawSource.closeCalls)
        } finally {
            decodeGate.complete(Unit)
            loader.shutdown()
        }
    }

    private fun pipelineImageLoader(
        rawSource: CountingRawSource,
        onOpen: () -> Unit,
        decoderFactory: Decoder.Factory,
    ): ImageLoader = ImageLoader.Builder(coil3.PlatformContext.INSTANCE)
        .components {
            add(
                Fetcher.Factory<KmpFile> { data, options, _ ->
                    KmpFileFetcher.createForTest(data, options, KmpFileFetcher.DEFAULT_BROWSER_MAX_BYTES) {
                        onOpen()
                        rawSource
                    }
                },
            )
            add(decoderFactory)
        }
        .build()

    private class CountingRawSource(private val bytes: ByteArray) : RawSource {
        private var offset = 0
        var readCalls = 0
            private set
        var closeCalls = 0
            private set

        override fun readAtMostTo(sink: KioBuffer, byteCount: Long): Long {
            readCalls++
            if (offset >= bytes.size) return -1L
            val count = minOf(byteCount, (bytes.size - offset).toLong()).toInt()
            sink.write(bytes, offset, offset + count)
            offset += count
            return count.toLong()
        }

        override fun close() {
            closeCalls++
        }
    }

    private class FailingDecoder(
        private val result: SourceFetchResult,
        private val failure: Throwable,
    ) : Decoder {
        override suspend fun decode(): DecodeResult {
            result.source.source().readByte()
            throw failure
        }

        class Factory(private val failure: Throwable) : Decoder.Factory {
            override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder =
                FailingDecoder(result, failure)
        }
    }

    private class SuspendingDecoder(
        private val result: SourceFetchResult,
        private val started: CompletableDeferred<Unit>,
        private val gate: CompletableDeferred<Unit>,
    ) : Decoder {
        override suspend fun decode(): DecodeResult {
            result.source.source().readByte()
            started.complete(Unit)
            gate.await()
            error("cancelled before reaching this point")
        }

        class Factory(
            private val started: CompletableDeferred<Unit>,
            private val gate: CompletableDeferred<Unit>,
        ) : Decoder.Factory {
            override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder =
                SuspendingDecoder(result, started, gate)
        }
    }
}

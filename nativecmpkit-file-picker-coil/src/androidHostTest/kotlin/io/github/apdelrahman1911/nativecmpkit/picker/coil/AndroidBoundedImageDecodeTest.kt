@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package io.github.apdelrahman1911.nativecmpkit.picker.coil

import android.net.Uri
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidBoundedImageDecodeTest {
    @Test
    fun boundedDecodeMeasuresTheRealAndroidBitmapAndClosesItsFile() = withProbe { probe, file ->
        file.writeDecodeRaster()
        measureDecodeThreadAllocation { probe.success(KmpFile(Uri.fromFile(file))) }
    }

    @Test
    fun corruptDecodeClosesItsFile() = withProbe { probe, file ->
        val bytes = byteArrayOf(1, 2, 3, 4)
        file.writeBytes(bytes)
        probe.corrupt(KmpFile(Uri.fromFile(file)), bytes.size)
    }

    @Test
    fun cancellingAfterHandoffClosesTheFile() = withProbe { probe, file ->
        file.writeDecodeRaster()
        probe.cancel(KmpFile(Uri.fromFile(file)))
    }

    private fun withProbe(block: suspend (BoundedImageDecodeProbe, File) -> Unit) = runTest {
        val context = RuntimeEnvironment.getApplication()
        val file = File.createTempFile("coil-bounded-decode", ".bmp", context.cacheDir)
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            block(BoundedImageDecodeProbe(context, dispatcher), file)
        } finally {
            Dispatchers.resetMain()
            file.delete()
        }
    }
}

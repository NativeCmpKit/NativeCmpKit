package io.github.apdelrahman1911.nativecmpkit.share.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NativeLibLoaderTest {
    @Test
    fun defaultLoaderUsesTheBundleEvenWithALoadableExternalLibrary() =
        verifyExternalSearchPath(trusted = false)

    @Test
    fun windowsArm64AliasesHaveAnExplicitBundlingDiagnostic() {
        for (arch in listOf("aarch64", "ARM64")) {
            val failure = assertFailsWith<IllegalStateException> {
                bundledLibraryLocation("Windows 11", arch)
            }
            assertEquals(
                "Unsupported bundled native platform: Windows ARM64. nativecmpkit-share does not package a Windows ARM64 library.",
                failure.message,
            )
        }
    }

    @Test
    fun windowsX64StillResolvesTheBundledDll() {
        for (arch in listOf("amd64", "x86_64")) {
            assertEquals(
                "native/windows-x64/nativecmpkit_share_native.dll" to "nativecmpkit_share_native.dll",
                bundledLibraryLocation("Windows 11", arch),
            )
        }
    }
}

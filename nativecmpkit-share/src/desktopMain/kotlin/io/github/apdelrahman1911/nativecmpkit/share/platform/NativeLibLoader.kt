// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.share.platform

import java.io.File
import java.io.InputStream

private const val LIB_NAME = "nativecmpkit_share_native"

/**
 * Loads the native share library from JAR resources.
 *
 * Packagers may opt into a trusted java.library.path with -Dnativecmpkit.share.trustSystemLibrary=true.
 * The bundled library is expected at: native/<os>-<arch>/<libFileName>
 * It is extracted to a user-scoped cache directory and loaded via [System.load].
 */
internal fun loadNativeLibrary() {
    if (System.getProperty("nativecmpkit.share.trustSystemLibrary", "false").toBoolean()) {
        try {
            System.loadLibrary(LIB_NAME)
            return
        } catch (_: UnsatisfiedLinkError) {
            // Fall back to the bundled payload when the trusted library is unavailable.
        }
    }

    val (resourcePath, libFileName) = bundledLibraryLocation(System.getProperty("os.name").orEmpty(), System.getProperty("os.arch").orEmpty())

    val inputStream: InputStream = NativeShareBridge::class.java.classLoader
        ?.getResourceAsStream(resourcePath)
        ?: error(
            "Native library not found in JAR resources at '$resourcePath'. " +
                "Ensure the native library is built for this platform."
        )

    val userHome = System.getProperty("user.home") ?: error("No user.home for the private native cache; configure a trusted system library")
    val cacheDir = File(userHome, ".cache/nativecmpkit-share")
    val targetFile = inputStream.use { input -> extractShareNativeLibrary(input.readBytes(), cacheDir, libFileName) }

    @Suppress("UnsafeDynamicallyLoadedCode")
    System.load(targetFile.absolutePath)
}

/** Resource path inside the JAR and the platform file name of the bundled library. */
internal fun bundledLibraryLocation(osName: String, osArch: String): Pair<String, String> {
    val normalizedOs = osName.lowercase()
    val (osPart, libFileName) = when {
        "mac" in normalizedOs || "darwin" in normalizedOs ->
            "macos" to "lib$LIB_NAME.dylib"

        "win" in normalizedOs ->
            "windows" to "$LIB_NAME.dll"

        "nux" in normalizedOs || "nix" in normalizedOs ->
            "linux" to "lib$LIB_NAME.so"

        else -> error("Unsupported OS: $osName")
    }

    val archPart = when (osArch.lowercase()) {
        "aarch64", "arm64" -> "arm64"
        "amd64", "x86_64" -> "x64"
        else -> error("Unsupported architecture: $osArch")
    }

    check(osPart != "windows" || archPart != "arm64") {
        "Unsupported bundled native platform: Windows ARM64. nativecmpkit-share does not package a Windows ARM64 library."
    }
    return "native/$osPart-$archPart/$libFileName" to libFileName
}

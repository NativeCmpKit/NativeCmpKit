// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.ui.web

import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Owns a fresh JVM and its process-local test settings. */
internal fun runDesktopWebViewTestJvm(
    probe: Class<*>,
    scenario: String,
    headless: Boolean,
    includeJavaFx: Boolean = true,
    loopbackHosts: List<String> = emptyList(),
    forwardOutput: Boolean = false,
    systemProperties: Map<String, String> = emptyMap(),
) {
    val classpath = (System.getProperty("java.class.path").split(File.pathSeparator) +
        generateSequence(probe.classLoader) { it.parent }.filterIsInstance<URLClassLoader>()
            .flatMap { it.urLs.asSequence() }.filter { it.protocol == "file" }
            .map { Path.of(it.toURI()).toString() }.toList())
        .distinct().filter { includeJavaFx || !File(it).name.startsWith("javafx-") }
    val executable = if (File.separatorChar == '\\') "java.exe" else "java"
    val java = Path.of(System.getProperty("java.home"), "bin", executable)
    val directory = Files.createTempDirectory("desktop-webview-probe-")
    val output = directory.resolve("child.log")
    val dump = directory.resolve("threads.log")
    val argFile = directory.resolve("java.args")
    val hosts = directory.resolve("hosts")
    try {
        val arguments = buildList {
            add("-Xmx256m")
            add("-Djava.awt.headless=$headless")
            // Carry renderer settings into the fresh JVM; setting them after JFXPanel/AWT
            // initialization cannot test the requested pipeline.
            val rendererKeys = setOf("sun.java2d.metal", "sun.java2d.opengl", "prism.order", "prism.verbose",
                "nativecmpkit.test.expectedDisplayBackend")
            require(systemProperties.keys.all { it in rendererKeys })
            val rendererProperties = rendererKeys.mapNotNull { key ->
                System.getProperty(key)?.let { key to it }
            }.toMap() + systemProperties
            rendererProperties.forEach { (key, value) -> add("-D$key=$value") }
            if (loopbackHosts.isNotEmpty()) {
                Files.writeString(hosts, loopbackHosts.joinToString("\n", postfix = "\n") { "127.0.0.1 $it" })
                add("-Djdk.net.hosts.file=$hosts")
                add("-Djava.net.useSystemProxies=false")
            }
            addAll(listOf("-cp", classpath.joinToString(File.pathSeparator), probe.name, scenario))
        }
        // Use an argument file to stay within the Windows process command-line limit.
        Files.writeString(argFile, arguments.joinToString("\n", postfix = "\n") {
            "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        })
        val process = ProcessBuilder(java.toString(), "@$argFile")
            .redirectErrorStream(true).redirectOutput(output.toFile()).start()
        try {
            if (!process.waitFor(90, TimeUnit.SECONDS)) {
                val threads = desktopProbeThreadDump(process, java, dump)
                throw AssertionError("$scenario timed out; output:\n${Files.readString(output)}\n$threads")
            }
            val log = Files.readString(output)
            assertEquals(0, process.exitValue(), log)
            assertTrue(log.lineSequence().any { it == "Desktop WebView probe passed: $scenario" }, log)
            if (forwardOutput) print(log)
        } finally {
            if (process.isAlive) {
                process.destroyForcibly()
                assertTrue(process.waitFor(10, TimeUnit.SECONDS), "$scenario JVM did not terminate")
            }
        }
    } finally {
        Files.deleteIfExists(output)
        Files.deleteIfExists(dump)
        Files.deleteIfExists(argFile)
        Files.deleteIfExists(hosts)
        Files.deleteIfExists(directory)
    }
}

private fun desktopProbeThreadDump(process: Process, java: Path, dump: Path): String = runCatching {
    val jcmd = java.resolveSibling(if (java.fileName.toString() == "java.exe") "jcmd.exe" else "jcmd")
    val diagnostic = ProcessBuilder(jcmd.toString(), process.pid().toString(), "Thread.print", "-l")
        .redirectErrorStream(true).redirectOutput(dump.toFile()).start()
    try {
        if (diagnostic.waitFor(5, TimeUnit.SECONDS)) Files.readString(dump)
        else "Thread dump timed out"
    } finally {
        if (diagnostic.isAlive) {
            diagnostic.destroyForcibly()
            diagnostic.waitFor(5, TimeUnit.SECONDS)
        }
    }
}.getOrElse { "Could not capture thread dump: ${it.message}" }

internal fun completeDesktopWebViewTestProbe(scenario: String, verify: () -> Unit): Nothing {
    try {
        verify()
        println("Desktop WebView probe passed: $scenario")
        exitProcess(0)
    } catch (error: Throwable) {
        error.printStackTrace()
        exitProcess(1)
    }
}

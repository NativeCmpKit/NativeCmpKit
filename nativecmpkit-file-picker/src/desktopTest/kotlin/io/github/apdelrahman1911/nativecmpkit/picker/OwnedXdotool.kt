package io.github.apdelrahman1911.nativecmpkit.picker

import java.util.concurrent.TimeUnit

internal fun ownedXdotool(vararg arguments: String, allowEmpty: Boolean = false): String {
    repeat(3) { attempt ->
        val process = ProcessBuilder(listOf("xdotool") + arguments).redirectErrorStream(true).start()
        check(process.waitFor(5, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            "Owned window command timed out"
        }
        val output = process.inputStream.bufferedReader().use { it.readText() }
        check(output.length < 8192) { "Unbounded native window output" }
        val exit = process.exitValue()
        if (exit == 0 || (allowEmpty && exit == 1 && output.isBlank())) return output.trim()
        // GTK can destroy a window between xdotool enumerating it and checking its
        // visibility or querying its children. Retry with a fresh search.
        val vanishedDuringSearch = allowEmpty && arguments.first() == "search" && exit == 1 &&
            "BadWindow (invalid Window parameter)" in output &&
            ("(X_QueryTree)" in output || "(X_GetWindowAttributes)" in output)
        check(vanishedDuringSearch && attempt < 2) {
            "Owned window command ${arguments.first()} exited $exit: $output"
        }
    }
    error("Owned window search did not complete")
}

package io.github.apdelrahman1911.nativecmpkit.share

import java.nio.file.Path

private const val ACL_UUID = "[0-9A-Fa-f]{8}(?:-[0-9A-Fa-f]{4}){3}-[0-9A-Fa-f]{12}"
private val denyAce = Regex(
    """[ \t]*(\d+):[ \t]+(?:user:\S+|group:\S+|$ACL_UUID)(?: inherited)?[ \t]+deny(?:[ \t]+([a-z_,]+))?[ \t]*""",
)
private val directoryAclRights = setOf(
    "list", "add_file", "search", "delete", "add_subdirectory", "delete_child",
    "readattr", "writeattr", "readextattr", "writeextattr", "readsecurity", "writesecurity", "chown",
    "file_inherit", "directory_inherit", "limit_inherit", "only_inherit",
)

internal fun isMacOsPreviewHost(): Boolean =
    System.getProperty("os.name").orEmpty().contains("mac", ignoreCase = true)

internal fun verifyMacOsPreviewDirectory(path: Path, inspectAcl: (Path) -> String? = ::readMacOsPreviewAcl) {
    check(isProtectedMacOsPreviewAcl(inspectAcl(path))) {
        "The desktop preview directory has an extended allow ACL or its ACL cannot be verified"
    }
}

private fun readMacOsPreviewAcl(path: Path): String? {
    val name = path.toString()
    if (!path.isAbsolute || name.any { it == '\r' || it == '\n' }) return null
    // Numeric owners and UUID ACL principals avoid ambiguous display names.
    val builder = ProcessBuilder("/bin/ls", "-ledn", "--", name)
    builder.environment()["LC_ALL"] = "C"
    return readPreviewAclCommand(builder, timeoutSeconds = 5)
}

private val directoryListingHeader = Regex(
    """d[r-][w-][xsS-][r-][w-][xsS-][r-][w-][xtT-]([+@]?)[ \t]+\d+[ \t]+""" +
        // The owner/group columns can include spaces in named listings.
        """\S+[ \t]+\S(?:[^\r\n]*?\S)?[ \t]+\d+[ \t]+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)""" +
        """[ \t]+[0-9]{1,2}[ \t]+(?:[0-9]{2}:[0-9]{2}|[0-9]{4})[ \t]+\S.*""",
)

private fun isProtectedMacOsPreviewAcl(listing: String?): Boolean {
    val lines = listing?.lines() ?: return false
    val header = directoryListingHeader.matchEntire(lines.first()) ?: return false
    val modeSuffix = header.groupValues[1]
    val entries = lines.drop(1).filterNot(String::isBlank)
    if (entries.isEmpty()) return modeSuffix != "+"
    return entries.withIndex().all { (index, line) ->
        val entry = denyAce.matchEntire(line) ?: return@all false
        val rights = entry.groups[2]?.value
        entry.groupValues[1].toIntOrNull() == index &&
            (rights == null || rights.split(',').all(directoryAclRights::contains))
    }
}

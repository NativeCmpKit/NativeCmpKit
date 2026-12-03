package io.github.apdelrahman1911.nativecmpkit.share

import io.github.apdelrahman1911.nativecmpkit.share.platform.shareProcessFileOwner
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.AclEntry
import java.nio.file.attribute.AclEntryFlag.INHERIT_ONLY
import java.nio.file.attribute.AclEntryPermission.APPEND_DATA
import java.nio.file.attribute.AclEntryPermission.DELETE
import java.nio.file.attribute.AclEntryPermission.DELETE_CHILD
import java.nio.file.attribute.AclEntryPermission.WRITE_ACL
import java.nio.file.attribute.AclEntryPermission.WRITE_ATTRIBUTES
import java.nio.file.attribute.AclEntryPermission.WRITE_DATA
import java.nio.file.attribute.AclEntryPermission.WRITE_NAMED_ATTRS
import java.nio.file.attribute.AclEntryPermission.WRITE_OWNER
import java.nio.file.attribute.AclEntryType.ALLOW
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.UserPrincipal
import java.nio.file.attribute.UserPrincipalNotFoundException

private val replacementPermissions = setOf(
    DELETE, DELETE_CHILD, WRITE_ACL, WRITE_OWNER, WRITE_ATTRIBUTES, WRITE_NAMED_ATTRS,
)
private val creationPermissions = setOf(WRITE_DATA, APPEND_DATA)

private val windowsProcessUserPrincipal: UserPrincipal? by lazy {
    val name = readWindowsProcessUserName() ?: return@lazy null
    try {
        FileSystems.getDefault().userPrincipalLookupService.lookupPrincipalByName(name)
    } catch (_: UserPrincipalNotFoundException) {
        null
    }
}

private val windowsProcessOwners: Set<UserPrincipal> by lazy {
    setOfNotNull(shareProcessFileOwner, windowsProcessUserPrincipal)
}

private val trustedWindowsPreviewOwners by lazy {
    val lookup = FileSystems.getDefault().userPrincipalLookupService
    val systemAccounts = listOf("NT AUTHORITY\\SYSTEM", "BUILTIN\\Administrators", "NT SERVICE\\TrustedInstaller")
    systemAccounts.mapNotNull { name ->
        try {
            lookup.lookupPrincipalByName(name)
        } catch (_: UserPrincipalNotFoundException) {
            null
        }
    }.toSet() + windowsProcessOwners
}

internal fun isWindowsPreviewFileSystem(path: Path): Boolean =
    System.getProperty("os.name").startsWith("Windows") && path.fileSystem == FileSystems.getDefault()

internal fun verifyWindowsPreviewDirectories(path: Path, requireProcessOwner: Boolean = false) {
    var current = path.root
    require(current.toString().matches(Regex("[a-zA-Z]:\\\\"))) {
        "The desktop preview requires a local Windows drive path"
    }
    verifyWindowsPreviewDirectory(current, isLeaf = current == path, requireProcessOwner)
    for (name in path) {
        current = current.resolve(name)
        verifyWindowsPreviewDirectory(current, isLeaf = current == path, requireProcessOwner)
    }
}

private fun verifyWindowsPreviewDirectory(path: Path, isLeaf: Boolean, requireProcessOwner: Boolean) {
    val attributes = Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
    if (attributes.isSymbolicLink || attributes.isOther) {
        throw UnsupportedOperationException("The desktop preview does not follow links or Windows reparse points")
    }
    require(attributes.isDirectory) { "A desktop preview ancestor must be a directory" }
    verifyWindowsPreviewAcl(path, protectCreation = isLeaf, requireProcessOwner = isLeaf && requireProcessOwner)
}

internal fun verifyWindowsPreviewAcl(path: Path, protectCreation: Boolean, requireProcessOwner: Boolean = false) {
    val view = Files.getFileAttributeView(path, AclFileAttributeView::class.java, NOFOLLOW_LINKS)
        ?: throw UnsupportedOperationException("The desktop preview requires verifiable Windows ACLs")
    val owner = view.owner
    check(owner in trustedWindowsPreviewOwners && (!requireProcessOwner || owner in windowsProcessOwners)) {
        "The desktop preview path belongs to an untrusted filesystem owner"
    }
    check(isProtectedWindowsPreviewAcl(view.acl, trustedWindowsPreviewOwners, protectCreation)) {
        "The desktop preview ACL grants mutation to an untrusted principal or cannot be verified"
    }
    verifyWindowsPreviewSddl(path, protectCreation = protectCreation)
}

internal fun isProtectedWindowsPreviewAcl(
    acl: List<AclEntry>,
    trustedOwners: Set<UserPrincipal>,
    protectCreation: Boolean,
): Boolean {
    // A default Windows volume can allow creating new entries at its root.
    // On existing ancestors, only permissions that can replace or redirect a
    // checked entry matter. The staging parent must also reject inherit-only
    // mutation rights before a new child has a chance to inherit them.
    val forbidden = if (protectCreation) replacementPermissions + creationPermissions else replacementPermissions
    return acl.any { it.type() == ALLOW && INHERIT_ONLY !in it.flags() && it.principal() in trustedOwners } &&
        acl.none { entry ->
            entry.type() == ALLOW && (protectCreation || INHERIT_ONLY !in entry.flags()) &&
                entry.principal() !in trustedOwners &&
                entry.permissions().any { it in forbidden }
        }
}

internal data class WindowsPreviewDescriptor(val sddl: String, val processSid: String)

internal fun verifyWindowsPreviewSddl(
    path: Path,
    requireOwnerOnly: Boolean = false,
    protectCreation: Boolean = true,
    readDescriptor: (Path) -> WindowsPreviewDescriptor? = ::readWindowsPreviewDescriptor,
) {
    val descriptor = readDescriptor(path)
    val failureReason = if (descriptor == null) {
        "null-descriptor"
    } else {
        windowsPreviewSddlRejectionReason(descriptor, requireOwnerOnly, protectCreation)
    }
    check(failureReason == null) {
        "The desktop preview native DACL grants untrusted access or cannot be verified ($failureReason)"
    }
}

private fun readWindowsProcessUserName(): String? {
    val systemRoot = System.getenv("SystemRoot")?.let(Path::of) ?: return null
    if (!systemRoot.isAbsolute) return null
    val powershell = systemRoot.resolve("System32/WindowsPowerShell/v1.0/powershell.exe")
    val script = "\$ErrorActionPreference = 'Stop'; " +
        "[Console]::OutputEncoding = [Text.UTF8Encoding]::new(\$false); " +
        "[System.Security.Principal.WindowsIdentity]::GetCurrent().Name"
    val builder = ProcessBuilder(
        powershell.toString(), "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", script,
    )
    return readPreviewAclCommand(builder, timeoutSeconds = 10)
        ?.trimEnd('\r', '\n')
        ?.takeIf { it.isNotBlank() && '\n' !in it && '\r' !in it }
}

private fun readWindowsPreviewDescriptor(path: Path): WindowsPreviewDescriptor? {
    val systemRoot = System.getenv("SystemRoot")?.let(Path::of) ?: return null
    if (!systemRoot.isAbsolute) return null
    val powershell = systemRoot.resolve("System32/WindowsPowerShell/v1.0/powershell.exe")
    val script = "\$ErrorActionPreference = 'Stop'; " +
        "[Console]::OutputEncoding = [Text.UTF8Encoding]::new(\$false); " +
        "[System.Security.Principal.WindowsIdentity]::GetCurrent().User.Value; " +
        "(Get-Acl -LiteralPath \$env:NATIVECMPKIT_ACL_PATH).Sddl"
    val builder = ProcessBuilder(
        powershell.toString(), "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", script,
    )
    builder.environment()["NATIVECMPKIT_ACL_PATH"] = path.toString()
    val lines = readPreviewAclCommand(builder, timeoutSeconds = 10)?.trimEnd('\r', '\n')?.lines() ?: return null
    if (lines.size != 2) return null
    return WindowsPreviewDescriptor(sddl = lines[1], processSid = lines[0])
}

private const val SYSTEM_SID = "S-1-5-18"
private const val ADMINISTRATORS_SID = "S-1-5-32-544"
private const val CREATOR_OWNER_SID = "S-1-3-0"
private const val AUTHENTICATED_USERS_SID = "S-1-5-11"
private const val TRUSTED_INSTALLER_SID = "S-1-5-80-956008885-3418522649-1831038044-1853292631-2271478464"
private val systemSids = setOf(SYSTEM_SID, ADMINISTRATORS_SID)
private val sidAliases = mapOf(
    "SY" to SYSTEM_SID, "BA" to ADMINISTRATORS_SID, "CO" to CREATOR_OWNER_SID, "AU" to AUTHENTICATED_USERS_SID,
)
private val knownSidAliases = setOf(
    "AA", "AC", "AN", "AO", "AP", "BG", "BO", "BU", "CA", "CD", "CG", "CN", "CY", "DA", "DC", "DD", "DG",
    "DU", "EA", "ED", "EK", "ER", "ES", "HA", "HI", "HO", "IS", "IU", "KA", "LA", "LG", "LS", "LU", "LW",
    "ME", "MP", "MU", "NO", "NS", "NU", "OW", "PA", "PO", "PS", "PU", "RA", "RC", "RD", "RE", "RM", "RO",
    "RS", "RU", "SA", "SI", "SO", "SS", "SU", "UD", "WD", "WR",
)
private val numericSid = Regex("S-1-[0-9]{1,15}(?:-[0-9]{1,10}){1,15}")
private val sddlHeader = Regex("""O:([^:()\s]+?)(?:G:([^:()\s]+))?D:((?:P|AI|AR){0,3})""")
private val daclFlag = Regex("P|AI|AR")
private val aceFlags = Regex("(?:OI|CI|NP|IO|ID){0,5}")
private val hexRights = Regex("0x[0-9A-Fa-f]{1,8}")
private const val READ_TRAVERSE_MASK = 0xa01200a9L  // GR, GX, SYNCHRONIZE, READ_CONTROL and file read/execute
private val readRights = setOf("FR", "FX", "GR", "GX", "RC")
private const val WINDOWS_CREATION_MASK = 0x6L  // WRITE_DATA (0x2), APPEND_DATA (0x4)
private val sddlRights = mapOf(
    "GA" to 0x10000000L, "GX" to 0x20000000L, "GW" to 0x40000000L, "GR" to 0x80000000L,
    "SD" to 0x10000L, "RC" to 0x20000L, "WD" to 0x40000L, "WO" to 0x80000L,
    "CC" to 0x1L, "DC" to 0x2L, "LC" to 0x4L, "SW" to 0x8L, "RP" to 0x10L, "WP" to 0x20L,
    "DT" to 0x40L, "LO" to 0x80L, "CR" to 0x100L,
    "FA" to 0x1f01ffL, "FR" to 0x120089L, "FW" to 0x120116L, "FX" to 0x1200a0L,
    "KA" to 0xf003fL, "KR" to 0x20019L, "KW" to 0x20006L, "KX" to 0x20019L,
)

internal fun isProtectedWindowsPreviewSddl(
    descriptor: WindowsPreviewDescriptor,
    requireOwnerOnly: Boolean = false,
    protectCreation: Boolean = true,
): Boolean = windowsPreviewSddlRejectionReason(descriptor, requireOwnerOnly, protectCreation) == null

private fun windowsPreviewSddlRejectionReason(
    descriptor: WindowsPreviewDescriptor,
    requireOwnerOnly: Boolean,
    protectCreation: Boolean,
): String? {
    val (sddl, processSid) = descriptor
    if (!isNumericSid(processSid)) return "invalid-process-sid"
    val start = sddl.indexOf('(')
    // Get-Acl without -Audit emits owner, group and DACL. An absent,
    // empty or null DACL cannot supply this header followed by an ACE.
    if (start !in 1..512) return "missing-dacl-ace"
    val header = sddlHeader.matchEntire(sddl.substring(0, start)) ?: return "invalid-header"
    val daclFlags = daclFlag.findAll(header.groupValues[3]).map { it.value }.toList()
    if (daclFlags.size != daclFlags.toSet().size) return "duplicate-dacl-flag"
    val processSidAliases = buildMap {
        if (processSid.startsWith("S-1-5-21-") && processSid.endsWith("-500")) {
            put("LA", processSid)
        }
    }
    val owner = canonicalSid(header.groupValues[1], processSidAliases) ?: return "invalid-owner"
    val trusted = systemSids + processSid + TRUSTED_INSTALLER_SID
    if (owner !in trusted) return "untrusted-owner"
    if (header.groups[2]?.let { canonicalSid(it.value, processSidAliases) == null } == true) return "invalid-group"
    val allowedWriters = if (requireOwnerOnly) systemSids + owner + processSid else trusted
    val allowedAncestorMask = READ_TRAVERSE_MASK or WINDOWS_CREATION_MASK

    var index = start
    var daclAceCount = 0
    var hasTrustedActiveAllow = false
    while (index < sddl.length) {
        if (sddl.startsWith("S:", index)) break
        val end = endOfSddlAce(sddl, index) ?: return "unterminated-ace"
        val fields = sddl.substring(index + 1, end).split(';', limit = 7)
        if (fields.size != 6 || (fields[0] != "A" && fields[0] != "D") || !aceFlags.matches(fields[1]) ||
            fields[3].isNotEmpty() || fields[4].isNotEmpty()
        ) return "unsupported-ace"
        val flags = fields[1].chunked(2).toSet()
        if (flags.size * 2 != fields[1].length) return "duplicate-ace-flag"
        val rights = fields[2]
        val mask = sddlRightsMask(rights) ?: return "invalid-rights"
        val trustee = canonicalSid(fields[5], processSidAliases) ?: return "invalid-trustee"
        daclAceCount++
        if (fields[0] == "A" && mask != 0L) {
            if (trustee in allowedWriters) {
                if ("IO" !in flags) hasTrustedActiveAllow = true
            } else {
                if (requireOwnerOnly) return "foreign-owner-only-ace"
                val creatorOwnerTemplate = trustee == CREATOR_OWNER_SID && "IO" in flags && ("OI" in flags || "CI" in flags)
                val readOnly = if (hexRights.matches(rights)) {
                    mask and READ_TRAVERSE_MASK.inv() == 0L
                } else {
                    rights.chunked(2).all(readRights::contains)
                }
                val allowedOnAncestor = !protectCreation && (
                    "IO" in flags || mask and allowedAncestorMask.inv() == 0L
                )
                if (!creatorOwnerTemplate && !readOnly && !allowedOnAncestor) {
                    return "untrusted-write-ace"
                }
            }
        }
        index = end + 1
    }
    return if (daclAceCount > 0 && hasTrustedActiveAllow) null else "no-trusted-allow"
}

private fun endOfSddlAce(sddl: String, start: Int): Int? {
    if (sddl[start] != '(') return null
    var depth = 1
    for (index in start + 1 until sddl.length) {
        when (sddl[index]) {
            '(' -> depth++
            ')' -> if (--depth == 0) return index
        }
    }
    return null
}

private fun sddlRightsMask(rights: String): Long? {
    if (hexRights.matches(rights)) return rights.substring(2).toLong(16)
    if (rights.isEmpty()) return null
    var mask = 0L
    for (right in rights.chunked(2)) mask = mask or (sddlRights[right] ?: return null)
    return mask
}

private fun canonicalSid(sid: String, extraAliases: Map<String, String> = emptyMap()): String? = when {
    sid in extraAliases -> extraAliases[sid]
    isNumericSid(sid) || sid in knownSidAliases -> sid
    else -> sidAliases[sid]
}

private fun isNumericSid(sid: String): Boolean {
    if (!numericSid.matches(sid)) return false
    val parts = sid.split('-')
    return parts[2].toLong() <= 0xffffffffffffL && parts.drop(3).all { it.toLong() <= 0xffffffffL }
}

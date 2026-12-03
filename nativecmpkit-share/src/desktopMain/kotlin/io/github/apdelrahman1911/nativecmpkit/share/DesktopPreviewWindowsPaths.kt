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

private val trustedWindowsPreviewOwners by lazy {
    val lookup = FileSystems.getDefault().userPrincipalLookupService
    val systemAccounts = listOf("NT AUTHORITY\\SYSTEM", "BUILTIN\\Administrators", "NT SERVICE\\TrustedInstaller")
    systemAccounts.mapNotNull { name ->
        try {
            lookup.lookupPrincipalByName(name)
        } catch (_: UserPrincipalNotFoundException) {
            null
        }
    }.toSet() + shareProcessFileOwner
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
    check(owner in trustedWindowsPreviewOwners && (!requireProcessOwner || owner == shareProcessFileOwner)) {
        "The desktop preview path belongs to an untrusted filesystem owner"
    }
    check(isProtectedWindowsPreviewAcl(view.acl, trustedWindowsPreviewOwners, protectCreation)) {
        "The desktop preview ACL grants mutation to an untrusted principal or cannot be verified"
    }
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

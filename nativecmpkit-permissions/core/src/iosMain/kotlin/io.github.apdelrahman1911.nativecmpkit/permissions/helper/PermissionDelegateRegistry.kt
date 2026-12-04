// Modified for nativeCmpkit (2026-10-24): permission safety, capability and request-lifecycle fixes.
package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import io.github.apdelrahman1911.nativecmpkit.permissions.Permission
import io.github.apdelrahman1911.nativecmpkit.permissions.PermissionBatchEntry
import platform.Foundation.NSLock

object PermissionDelegateRegistry {
    private val lock = NSLock()
    private data class Registration(
        val factory: () -> PermissionHelper,
        val entry: PermissionBatchEntry<Permission>,
    )

    private val delegates = mutableMapOf<Permission, Registration>()

    fun register(permission: Permission, factory: () -> PermissionHelper) {
        register(Registration(factory, PermissionBatchEntry(permission)))
    }

    /**
     * Declare a shared native prompt and optional ordering dependencies among requested permissions.
     * Higher priority selects the batch representative when its request has additional side effects.
     */
    fun register(
        permission: Permission,
        authorizationKey: String,
        afterAuthorization: Set<String> = emptySet(),
        priority: Int = 0,
        factory: () -> PermissionHelper,
    ) {
        require(authorizationKey.isNotBlank())
        register(Registration(factory, PermissionBatchEntry(permission, authorizationKey, afterAuthorization.toSet(), priority)))
    }

    /** Scoped test injection retains the real module's authorization grouping and priority. */
    internal fun replaceFactory(permission: Permission, factory: () -> PermissionHelper): () -> Unit {
        val previous = checkNotNull(registration(permission))
        register(previous.copy(factory = factory))
        return { register(previous) }
    }

    private fun register(registration: Registration) {
        lock.lock()
        try { delegates[registration.entry.permission] = registration } finally { lock.unlock() }
    }

    internal fun batchEntry(permission: Permission): PermissionBatchEntry<Permission> =
        registration(permission)?.entry ?: PermissionBatchEntry(permission)

    private fun registration(permission: Permission): Registration? {
        lock.lock()
        return try { delegates[permission] } finally { lock.unlock() }
    }

    /** Null means missing integration, not a factory/query/native failure. */
    internal fun findDelegate(permission: Permission): PermissionHelper? {
        // Never call application factories while holding the registry lock.
        return registration(permission)?.factory?.invoke()
    }

    // Retain the diagnostic/descriptor of the existing public lookup contract.
    fun getDelegate(permission: Permission): PermissionHelper = findDelegate(permission) ?: error(
            "No delegate registered for $permission. " +
                "Did you add the corresponding nativecmpkit-permissions-* dependency?"
    )
}

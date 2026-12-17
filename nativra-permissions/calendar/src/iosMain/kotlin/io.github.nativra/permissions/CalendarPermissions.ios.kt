// Modified for nativra (2026-10-24): permission safety, capability and request-lifecycle fixes.
package io.github.nativra.permissions

import io.github.nativra.permissions.helper.CalendarPermissionHelper
import io.github.nativra.permissions.helper.CalendarAccessMode
import io.github.nativra.permissions.helper.PermissionDelegateRegistry

internal actual fun registerReadCalendarPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        CalendarPermissionHelper(CalendarAccessMode.Read)
    }
}

internal actual fun registerWriteCalendarPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        CalendarPermissionHelper(CalendarAccessMode.Write)
    }
}

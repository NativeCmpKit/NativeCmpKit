// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.internal

import platform.UIKit.UIView

/**
 * Real UIControl target/action delivery needs UIApplication on older iOS releases.
 * Own an attached container, on Main, rather than invoking ObjCAction methods directly
 * or substituting a fake UIApplication in the standalone simctl-spawn executable.
 */
internal fun runNativeControlApplicationTest(block: (UIView) -> Unit) = onApplicationMain {
    val window = requireOwnedApplicationWindow()
    val parent = checkNotNull(window.rootViewController).view
    val container = UIView(frame = parent.bounds)
    parent.addSubview(container)
    try {
        check(sameNativeObject(container.window, window))
        block(container)
    } finally {
        container.removeFromSuperview()
    }
}

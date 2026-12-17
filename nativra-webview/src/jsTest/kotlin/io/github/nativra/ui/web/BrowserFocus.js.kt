// SPDX-License-Identifier: Apache-2.0
package io.github.nativra.ui.web

import org.w3c.dom.Element
import org.w3c.dom.ShadowRoot

internal actual fun shadowActiveElement(shadow: ShadowRoot): Element? = js("shadow.activeElement")

// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.apdelrahman1911.nativecmpkit.ui.web

import org.w3c.dom.Element
import org.w3c.dom.ShadowRoot

internal actual fun shadowActiveElement(shadow: ShadowRoot): Element? = js("shadow.activeElement")

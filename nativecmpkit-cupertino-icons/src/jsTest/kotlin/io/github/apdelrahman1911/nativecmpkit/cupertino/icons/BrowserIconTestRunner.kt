// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.cupertino.icons

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.test.TestResult
import kotlin.js.unsafeCast
import org.jetbrains.skiko.InternalSkikoApi
import org.jetbrains.skiko.wasm.awaitSkiko

@OptIn(ExperimentalTestApi::class, InternalSkikoApi::class)
internal actual fun runBrowserIconTest(block: suspend ComposeUiTest.() -> Unit): TestResult =
    awaitSkiko.then { runComposeUiTest(block = block) }.unsafeCast<TestResult>()

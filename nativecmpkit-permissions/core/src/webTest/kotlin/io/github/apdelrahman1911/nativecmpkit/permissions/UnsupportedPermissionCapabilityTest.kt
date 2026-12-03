// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.permissions

import kotlinx.coroutines.test.TestResult
import kotlin.test.Test

class UnsupportedPermissionCapabilityTest {
    @Test fun settingsKeepsFineLocationUnsupported(): TestResult =
        UnsupportedPublicFactoryFixture().settingsDoesNotTurnUnsupportedFineLocationIntoADenialOrPrecisionCapability()
}

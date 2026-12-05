// SPDX-License-Identifier: Apache-2.0
@file:OptIn(ExperimentalPermissionsApi::class)
package io.github.apdelrahman1911.nativecmpkit.permissions

import android.Manifest
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.*

/** Real installed manifest, SDK, native permission definitions and UID observations.
 * Dialog/selected-grant changes use the separate owned lifecycle/media consumer tests. */
@RunWith(AndroidJUnit4::class)
class AndroidPermissionPlanDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun granted(name: String) = context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
    private fun permission(name: String, native: String) = Permission("device-plan-$name").also {
        AndroidPermissionRegistry.register(it, AndroidPermissionMapping(native))
    }

    @Test fun undeclaredLocationCannotEnterTheNativeRequestPlan() {
        assertTrue(Build.VERSION.SDK_INT >= 34)
        val fine = permission("fine", Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = permission("coarse", Manifest.permission.ACCESS_COARSE_LOCATION)
        val background = permission("background", Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        for (native in listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION)) assertFalse(granted(native), "Fresh reporter must not hold location grants")
        val plan = AndroidPermissionObservation(context).plan(listOf(fine, coarse, background, fine))
        assertTrue(plan.foregroundPermissions(::granted).isEmpty(), "The reporter deliberately has no runtime location declarations")
        assertTrue(plan.backgroundPermissions(::granted).isEmpty())
        val state = plan.snapshot(background, ::granted) { false }
        assertEquals(PermissionRequestability.ConfigurationError, state.details.requestability)
        assertEquals(listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), state.details.missingManifestPermissions)
        assertFalse(state.status.isGranted)
        assertEquals(mapOf(fine to false, coarse to false, background to false), plan.results(::granted))
    }

    @Test fun installedMediaPlanExplicitlyRequestsSelectedAccessWithoutInventingAFullGrant() {
        assertTrue(Build.VERSION.SDK_INT >= 34)
        val image = permission("image", Manifest.permission.READ_MEDIA_IMAGES)
        val video = permission("video", Manifest.permission.READ_MEDIA_VIDEO)
        val selected = Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        val natives = listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, selected)
        @Suppress("DEPRECATION")
        val declared = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toSet()
        for (native in natives) {
            assertFalse(native in declared, "The reporter must remain unable to acquire runtime media grants")
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPermissionInfo(native, 0)
            assertEquals(PermissionInfo.PROTECTION_DANGEROUS, info.protectionLevel and PermissionInfo.PROTECTION_MASK_BASE)
            assertFalse(granted(native), "Reporter has not requested media access")
        }
        val plan = AndroidPermissionObservation(context).plan(listOf(image, video, image))
        assertEquals(natives, plan.foregroundPermissions(::granted))
        for (permission in listOf(image, video)) {
            val snapshot = plan.snapshot(permission, ::granted) { false }
            assertFalse(snapshot.status.isGranted)
            assertEquals(PermissionAccess.None, snapshot.details.access)
            assertEquals(PermissionAvailability.Available, snapshot.details.availability)
        }
    }
}

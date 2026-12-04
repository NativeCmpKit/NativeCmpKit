@file:OptIn(ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.app.Activity
import android.os.Build
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23, 28, 29, 30, 31, 33, 34], manifest = Config.NONE)
class AndroidGalleryStorageTest {
    @Test
    fun legacyAliasesShareOneRequestAndMediaGrantsHaveIndependentScopes() = runBlocking {
        val sdk = Build.VERSION.SDK_INT
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val application = shadowOf(activity.application)
        application.denyPermissions(
            READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE, READ_MEDIA_IMAGES, READ_MEDIA_VIDEO,
            READ_MEDIA_VISUAL_USER_SELECTED,
        )
        val registry = RecordingRegistry(activity)
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
        }
        val recomposer = Recomposer(coroutineContext)
        val composition = Composition(NoNodes(), recomposer)
        val results = mutableListOf<Map<Permission, Boolean>>()
        lateinit var state: MultiplePermissionsState
        val permissions = listOf(
            Permission.Gallery, Permission.ReadStorage, Permission.WriteStorage,
            Permission.ReadImage, Permission.ReadVideo,
        )

        try {
            composition.setContent {
                CompositionLocalProvider(
                    LocalContext provides activity,
                    LocalActivityResultRegistryOwner provides registry,
                    LocalLifecycleOwner provides owner,
                ) {
                    state = rememberMultiplePermissionsState(permissions, results::add)
                }
            }
            val (gallery, read, write, images, videos) = state.permissions
            val expectedNative = when {
                sdk <= 28 -> listOf(READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE)
                sdk <= 32 -> listOf(READ_EXTERNAL_STORAGE)
                sdk == 33 -> listOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
                else -> listOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED)
            }
            assertEquals(PermissionAvailability.Available, gallery.details.availability)
            assertEquals(sdk <= 28, write.details.availability == PermissionAvailability.Available)
            assertEquals(sdk >= 33, images.details.availability == PermissionAvailability.Available)
            assertTrue(registry.requests.isEmpty())

            state.launchMultiplePermissionRequest()
            assertEquals(listOf(expectedNative), registry.requests)
            assertTrue(results.isEmpty())
            val grant = expectedNative.first()
            application.grantPermissions(grant)
            registry.respond(grant)
            assertEquals(
                mapOf(
                    Permission.Gallery to (sdk <= 32),
                    Permission.ReadStorage to true,
                    Permission.WriteStorage to (sdk >= 29),
                    Permission.ReadImage to true,
                    Permission.ReadVideo to (sdk <= 32),
                ),
                results.single(),
            )
            assertEquals(permissions, results.single().keys.toList())
            if (sdk <= 32) assertEquals(gallery.status, read.status)
            assertEquals(
                if (sdk <= 32) PermissionAccess.Full else PermissionAccess.Limited,
                gallery.details.access,
            )
            if (sdk >= 34) {
                owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                application.denyPermissions(READ_MEDIA_IMAGES)
                application.grantPermissions(READ_MEDIA_VISUAL_USER_SELECTED)
                owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
                for (media in listOf(images, videos)) {
                    assertEquals(PermissionAccess.Limited, media.details.access)
                    assertFalse(media.status.isGranted)
                }
                assertEquals(1, results.size)
                assertEquals(1, registry.requests.size)
            }
        } finally {
            composition.dispose()
            recomposer.close()
            owner.lifecycle.currentState = Lifecycle.State.DESTROYED
            controller.pause().stop().destroy()
        }
    }

    private class RecordingRegistry(private val activity: Activity) :
        ActivityResultRegistry(), ActivityResultRegistryOwner {
        override val activityResultRegistry: ActivityResultRegistry get() = this
        val requests = mutableListOf<List<String>>()
        private var latestRequestCode = 0

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            latestRequestCode = requestCode
            requests += checkNotNull(contract.createIntent(activity, input).getStringArrayExtra(
                ActivityResultContracts.RequestMultiplePermissions.EXTRA_PERMISSIONS,
            )).toList()
        }

        fun respond(grant: String) {
            dispatchResult(latestRequestCode, requests.last().associateWith { it == grant })
        }
    }

    private class NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = error("Unexpected UI node")
        override fun insertBottomUp(index: Int, instance: Unit) = error("Unexpected UI node")
        override fun move(from: Int, to: Int, count: Int) = error("Unexpected UI node")
        override fun remove(index: Int, count: Int) = error("Unexpected UI node")
        override fun onClear() = Unit
    }
}

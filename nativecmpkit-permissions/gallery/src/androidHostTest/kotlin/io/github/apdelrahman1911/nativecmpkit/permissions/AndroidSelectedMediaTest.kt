@file:OptIn(ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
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
import kotlin.test.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33, 34], manifest = Config.NONE)
class AndroidSelectedMediaTest {
    @Test fun selectedOnlyNeverBecomesFullDuringRequestOrAfterBackgrounding() {
        for (permission in listOf(Permission.Gallery, Permission.ReadImage, Permission.ReadVideo)) {
            withState(permission) { state, registry, activity, lifecycle, results ->
                state.launchPermissionRequest()
                val native = if (permission == Permission.ReadVideo) listOf(READ_MEDIA_VIDEO)
                    else if (permission == Permission.Gallery) listOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
                    else listOf(READ_MEDIA_IMAGES)
                assertEquals(native + if (Build.VERSION.SDK_INT >= 34) listOf(READ_MEDIA_VISUAL_USER_SELECTED) else emptyList(), registry.requests.single())
                val selected = if (Build.VERSION.SDK_INT >= 34) arrayOf(READ_MEDIA_VISUAL_USER_SELECTED) else emptyArray()
                shadowOf(activity.application).grantPermissions(*selected)
                registry.respond(*selected)
                assertEquals(listOf(false), results)
                val scope = if (Build.VERSION.SDK_INT >= 34) PermissionAccess.Limited else PermissionAccess.None
                assertEquals(scope, state.details.access)
                assertFalse(state.status.isGranted)
                lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
                lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
                assertEquals(scope, state.details.access)
                assertEquals(listOf(false), results)
                // Reselecting/upgrading must opt in again, even with SELECTED already held.
                state.launchPermissionRequest()
                assertEquals(registry.requests.first(), registry.requests.last())
                shadowOf(activity.application).grantPermissions(*native.toTypedArray())
                registry.respond(*(native + selected).toTypedArray())
                assertEquals(listOf(false, true), results)
                assertEquals(PermissionAccess.Full, state.details.access)
                lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
                assertEquals(PermissionAccess.Full, state.details.access)
            }
        }
    }

    @Test fun denialHistoryDistinguishesRationaleFromSettingsAndSurvivesOwnerRecreation() {
        withState(Permission.ReadImage) { state, registry, activity, _, results ->
            // Android's false rationale does not establish NeverAsked versus an external permanent denial.
            assertEquals(PermissionRequestHistory.Unknown, state.details.requestHistory)
            assertEquals(PermissionRequestability.Unknown, state.details.requestability)
            state.launchPermissionRequest()
            activity.rationale += READ_MEDIA_IMAGES
            registry.respond()
            assertEquals(PermissionStatus.Denied(true), state.status)
            assertEquals(PermissionRequestHistory.Denied, state.details.requestHistory)
            assertEquals(PermissionRequestability.Requestable, state.details.requestability)
            state.launchPermissionRequest()
            activity.rationale -= READ_MEDIA_IMAGES
            registry.respond()
            assertEquals(PermissionRequestability.SettingsOnly, state.details.requestability)
            assertEquals(listOf(false, false), results)
            // A second composition reads persisted native history without inventing a new request result.
            withComposition(activity, Permission.ReadImage) { recreated, _, lifecycle, recreatedResults ->
                assertEquals(PermissionRequestHistory.Denied, recreated.details.requestHistory)
                assertEquals(PermissionRequestability.SettingsOnly, recreated.details.requestability)
                lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                shadowOf(activity.application).grantPermissions(READ_MEDIA_IMAGES)
                lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
                assertEquals(PermissionAccess.Full, recreated.details.access)
                assertEquals(PermissionRequestability.NotRequired, recreated.details.requestability)
                assertEquals(PermissionRequestHistory.Denied, recreated.details.requestHistory)
                assertTrue(recreatedResults.isEmpty())
            }
        }
    }

    @Test fun cancelledRequestDoesNotInventDenialHistory() = withState(Permission.ReadVideo) { state, registry, _, _, results ->
        state.launchPermissionRequest()
        registry.cancel()
        assertEquals(listOf(false), results)
        assertEquals(PermissionRequestHistory.Unknown, state.details.requestHistory)
        assertEquals(PermissionRequestability.Unknown, state.details.requestability)
    }

    private fun withState(permission: Permission, verify: (PermissionState, Registry, RationaleActivity, LifecycleRegistry, MutableList<Boolean>) -> Unit) {
        val controller = Robolectric.buildActivity(RationaleActivity::class.java).setup()
        val activity = controller.get()
        activity.applicationInfo.targetSdkVersion = 34
        activity.getSharedPreferences("nativecmpkit.permission.requests", Activity.MODE_PRIVATE).edit().clear().commit()
        shadowOf(activity.application).denyPermissions(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED)
        try {
            withComposition(activity, permission) { state, registry, lifecycle, results -> verify(state, registry, activity, lifecycle, results) }
        } finally { controller.pause().stop().destroy() }
    }

    class RationaleActivity : Activity() {
        val rationale = mutableSetOf<String>()
        override fun shouldShowRequestPermissionRationale(permission: String): Boolean = permission in rationale
    }

    private fun withComposition(activity: Activity, permission: Permission,
        verify: (PermissionState, Registry, LifecycleRegistry, MutableList<Boolean>) -> Unit) = runBlocking {
        val registry = Registry(activity)
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
        }
        val recomposer = Recomposer(coroutineContext)
        val composition = Composition(NoNodes(), recomposer)
        val results = mutableListOf<Boolean>()
        lateinit var state: PermissionState
        try {
            composition.setContent {
                CompositionLocalProvider(LocalContext provides activity, LocalActivityResultRegistryOwner provides registry,
                    LocalLifecycleOwner provides owner) { state = rememberPermissionState(permission, results::add) }
            }
            verify(state, registry, owner.lifecycle, results)
        } finally {
            composition.dispose()
            recomposer.cancel()
            owner.lifecycle.currentState = Lifecycle.State.DESTROYED
        }
    }

    private class Registry(private val activity: Activity) : ActivityResultRegistry(), ActivityResultRegistryOwner {
        override val activityResultRegistry: ActivityResultRegistry get() = this
        val requests = mutableListOf<List<String>>()
        private var code = 0
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            code = requestCode
            requests += checkNotNull(contract.createIntent(activity, input).getStringArrayExtra(ActivityResultContracts.RequestMultiplePermissions.EXTRA_PERMISSIONS)).toList()
        }
        fun respond(vararg grants: String) { dispatchResult(code, requests.last().associateWith { it in grants }) }
        fun cancel() { dispatchResult(code, emptyMap<String, Boolean>()) }
    }
    private class NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = error("Unexpected UI node")
        override fun insertBottomUp(index: Int, instance: Unit) = error("Unexpected UI node")
        override fun move(from: Int, to: Int, count: Int) = error("Unexpected UI node")
        override fun remove(index: Int, count: Int) = error("Unexpected UI node")
        override fun onClear() = Unit
    }
}

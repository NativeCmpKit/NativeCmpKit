// SPDX-License-Identifier: Apache-2.0
@file:OptIn(io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class)
package io.github.apdelrahman1911.nativecmpkit.share

import android.content.ContextWrapper
import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.apdelrahman1911.nativecmpkit.io.toKmpFile
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.*

/** Real Android chooser + Back dismissal. Android's public contract reports launch only. */
@RunWith(AndroidJUnit4::class)
class AndroidShareChooserOutcomeTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun realChooserDismissalKeepsExactlyOnePresentedCallbackAndNeverClaimsDelivery() {
        ActivityScenario.launch(ShareVerificationActivity::class.java).use { scenario ->
            lateinit var activity: ShareVerificationActivity
            scenario.onActivity { activity = it }
            waitUntil { onMain { activity.hasWindowFocus() } }
            val outcomes = CopyOnWriteArrayList<ShareOutcome>()
            var chooserPackage: String? = null
            val transport = object : ContextWrapper(activity) {
                override fun startActivity(intent: Intent) {
                    assertEquals(Intent.ACTION_CHOOSER, intent.action)
                    chooserPackage = assertNotNull(intent.resolveActivity(packageManager)).packageName
                    // No redirect, result fabrication or recipient launch: Android presents its chooser.
                    activity.startActivity(intent)
                }
            }
            var launched = false
            try {
                onMain {
                    deliverAndroidShareResult(transport, ShareContent.Text("Owned chooser dismissal", "Chooser subject"), ShareOptions()) {
                        assertEquals(Looper.getMainLooper(), Looper.myLooper())
                        outcomes += it
                    }
                    launched = true
                }
                assertEquals(listOf<ShareOutcome>(ShareOutcome.Presented), outcomes.toList())
                val expectedChooserPackages = setOfNotNull(chooserPackage, "android", "com.android.intentresolver")
                waitUntil {
                    val root = instrumentation.uiAutomation.rootInActiveWindow
                    try {
                        val pkg = root?.packageName?.toString()
                        pkg != null && pkg != activity.packageName && pkg in expectedChooserPackages &&
                            !onMain { activity.hasWindowFocus() }
                    } finally { @Suppress("DEPRECATION") root?.recycle() }
                }
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                waitUntil { onMain { activity.hasWindowFocus() } }
                launched = false
                instrumentation.waitForIdleSync()
                assertEquals(listOf<ShareOutcome>(ShareOutcome.Presented), outcomes.toList(),
                    "Chooser dismissal is not observable by startActivity: no Dismissed, Selected or Completed callback may be invented")
                println("NATIVECMPKIT_ANDROID_SHARE chooser=visible dismissal=back sourceFocus=restored outcomes=Presented count=1")
            } finally {
                // Only dismiss the chooser launched by this fixture, never a foreign foreground UI.
                if (launched) {
                    val expectedChooserPackages = setOfNotNull(chooserPackage, "android", "com.android.intentresolver")
                    val root = instrumentation.uiAutomation.rootInActiveWindow
                    val owned = try {
                        val pkg = root?.packageName?.toString()
                        pkg != null && pkg != activity.packageName && pkg in expectedChooserPackages
                    } finally { @Suppress("DEPRECATION") root?.recycle() }
                    if (owned) instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                }
            }
        }
    }

    @Test fun nativeIntentsPreserveAbsentEmptyAndUnicodeSubjectsForEveryContentKind() {
        val context = instrumentation.targetContext
        val directory = File(context.cacheDir, "nativecmpkit-share-device/files/subject-${System.nanoTime()}")
        assertTrue(directory.mkdirs())
        try {
            val first = File(directory, "one.txt").apply { writeText("one") }.toKmpFile()
            val second = File(directory, "two.txt").apply { writeText("two") }.toKmpFile()
            val options = ShareOptions(androidFileProviderAuthority = "${context.packageName}.share-device-files")
            for (subject in listOf(null, "", "Subject π – résumé\nsecond line")) {
                val contents = listOf(ShareContent.Text("body", subject), ShareContent.Url("https://example.invalid/", subject),
                    ShareContent.File(first, "text/plain", subject), ShareContent.Files(listOf(second, first, second), "text/plain", subject))
                for (content in contents) {
                    val intent = onMain { content.toShareIntent(context, options) }
                    assertEquals(subject != null, intent.hasExtra(Intent.EXTRA_SUBJECT))
                    assertEquals(subject, intent.getStringExtra(Intent.EXTRA_SUBJECT))
                    if (content is ShareContent.Text) assertEquals("body", intent.getStringExtra(Intent.EXTRA_TEXT))
                    if (content is ShareContent.Files) {
                        assertEquals(Intent.ACTION_SEND_MULTIPLE, intent.action)
                        assertEquals(3, assertNotNull(intent.clipData).itemCount)
                    }
                }
            }
        } finally { assertTrue(directory.deleteRecursively()) }
    }

    private fun waitUntil(predicate: () -> Boolean) {
        val deadline = System.nanoTime() + 20_000_000_000L
        while (!predicate()) {
            check(System.nanoTime() < deadline) { "Owned Android chooser transition did not complete" }
            Thread.sleep(20)
        }
    }

    private fun <T> onMain(action: () -> T): T {
        var value: Result<T>? = null
        instrumentation.runOnMainSync { value = runCatching(action) }
        return checkNotNull(value).getOrThrow()
    }
}

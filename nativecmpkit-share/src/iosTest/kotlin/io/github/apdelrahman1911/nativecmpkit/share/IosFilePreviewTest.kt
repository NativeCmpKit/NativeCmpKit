@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class,
)

package io.github.apdelrahman1911.nativecmpkit.share

import io.github.apdelrahman1911.nativecmpkit.share.internal.onApplicationMain
import platform.Foundation.NSURL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class IosFilePreviewTest {
    @Test fun dataSourceReturnsOneItemWithItsFileUrlAndTitle() = onApplicationMain {
        val url = NSURL.fileURLWithPath("/tmp/preview.txt")
        val item = IosPreviewItem(url, "Report")
        val controller = OwnedQuickLookController()
        val source = IosPreviewDataSource(item)
        assertEquals(1L, source.numberOfPreviewItemsInPreviewController(controller))
        val preview = source.previewController(controller, 0)
        assertSame(item, preview)
        assertEquals(url, preview.previewItemURL())
        assertEquals("Report", preview.previewItemTitle())
    }

    @Test fun cancellationWaitsForBothBarriersAndFreesAssociationsBeforeResult() = onApplicationMain {
        val controller = OwnedQuickLookController()
        val events = mutableListOf<String>()
        var finishDismissal: (() -> Unit)? = null
        val request = IosPreviewRequest(
            controller,
            IosPreviewItem(NSURL.fileURLWithPath("/tmp/preview.txt"), null),
            closeFile = { events += "close lease" },
            onFinish = { result ->
                assertNull(controller.delegate)
                assertNull(controller.dataSource)
                assertNull(controller.didShow)
                assertNull(controller.didDetach)
                assertEquals(PreviewResult.Cancelled, result)
                events += "callback"
            },
            dismiss = { exactController, completion ->
                assertSame(controller, exactController)
                events += "dismiss"
                finishDismissal = completion
            },
        )
        request.cancel()
        assertEquals(emptyList(), events)
        request.presentationCompleted()
        request.cancel()
        assertEquals(listOf("dismiss"), events)
        assertNotNull(controller.dataSource)
        val completed = assertNotNull(finishDismissal)
        completed()
        completed()
        request.presentationCompleted()
        assertEquals(listOf("dismiss", "close lease", "callback"), events)
    }

    @Test fun quickLookDelegateDismissalAndLateDetachDeliverOneResult() = onApplicationMain {
        val controller = OwnedQuickLookController()
        var closes = 0
        val results = mutableListOf<PreviewResult>()
        val request = IosPreviewRequest(
            controller,
            IosPreviewItem(NSURL.fileURLWithPath("/tmp/preview.txt"), null),
            closeFile = { closes++ },
            onFinish = { results += it },
        )
        request.presentationCompleted()
        val delegate = assertNotNull(controller.delegate)
        val detach = assertNotNull(controller.didDetach)
        delegate.previewControllerDidDismiss(controller)
        detach()
        assertEquals(1, closes)
        assertEquals(listOf<PreviewResult>(PreviewResult.Dismissed), results)
    }

    @Test fun presentationFailureReleasesTheLeaseAndIgnoresLateCompletion() = onApplicationMain {
        val controller = OwnedQuickLookController()
        var closes = 0
        val results = mutableListOf<PreviewResult>()
        val request = IosPreviewRequest(
            controller,
            IosPreviewItem(NSURL.fileURLWithPath("/tmp/preview.txt"), null),
            closeFile = { closes++ },
            onFinish = { results += it },
            dismiss = { _, _ -> error("Rejected presentation must have no dismissal") },
        )
        val failure = PreviewResult.Error("presentation rejected")
        request.cancel()
        request.fail(failure)
        request.presentationCompleted()
        request.fail(failure)
        assertNull(controller.delegate)
        assertNull(controller.dataSource)
        assertEquals(1, closes)
        assertEquals(listOf<PreviewResult>(failure), results)
    }
}

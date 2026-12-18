// SPDX-License-Identifier: Apache-2.0
@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package io.github.nativra.ui.utils

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.nativra.ui.internal.cancelScenePointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import io.github.nativra.ui.internal.onApplicationMain
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/** New callback/disposal/actual job-custody boundaries; the older accepted eight bodies stay intact. */
class DampedDragLifecycleRegressionTest {
    @Test fun cancellationFromActualStartAndStopCallbacksCannotRecreateFeedbackAndNextGestureRecovers() {
        requireUiDragShaderApplication()
        runUiDragShaderTest {
            lateinit var scope: CoroutineScope
            lateinit var animation: DampedDragAnimation
            lateinit var sibling: Job
            var cleanupScope: CoroutineScope? = null
            var cleanupAnimation: DampedDragAnimation? = null
            var cancelOnStart = true; var cancelOnStop = false
            var starts = 0; var stops = 0; var drags = 0
            try {
                setContent {
                    scope = rememberCallerOwnedAnimationScope()
                    cleanupScope = scope
                    animation = remember {
                        DampedDragAnimation(scope, 0f, 0f..1f, .001f, 1f, 1.5f,
                            onDragStarted = { starts++; if (cancelOnStart) cancel() },
                            onDragStopped = { stops++; if (cancelOnStop) cancel() },
                            onDrag = { _, _ -> drags++; updateValue(.75f) })
                    }
                    cleanupAnimation = animation
                    DisposableEffect(animation) { onDispose { animation.cancel() } }
                    Box(Modifier.size(100.dp).then(animation.modifier).testTag("drag"))
                }
                waitForIdle(); mainClock.autoAdvance = false
                runOnIdle { sibling = scope.launch(start = CoroutineStart.UNDISPATCHED) { awaitCancellation() } }

                // Complete the injected session BEFORE assertions, even when the owner cancels at start.
                onNodeWithTag("drag").performTouchInput { down(center); moveBy(Offset(20f, 0f)); up() }
                runOnIdle {
                    assertEquals(1, starts); assertEquals(0, stops); assertEquals(0, drags)
                    assertEquals(0, animation.activeOwnedJobCount)
                    assertSame(sibling, scope.coroutineContext[Job]!!.children.filter { it.isActive }.single())
                    cancelOnStart = false; cancelOnStop = true
                }

                onNodeWithTag("drag").performTouchInput { down(center); moveBy(Offset(20f, 0f)); up() }
                runOnIdle {
                    assertEquals(2, starts); assertEquals(1, stops); assertTrue(drags > 0)
                    // No delayed release may be launched AFTER the owner's stop callback cancelled it.
                    assertEquals(0, animation.activeOwnedJobCount)
                    assertSame(sibling, scope.coroutineContext[Job]!!.children.filter { it.isActive }.single())
                    cancelOnStop = false
                }
                onNodeWithTag("drag").performTouchInput { down(center); moveBy(Offset(20f, 0f)); up() }
                mainClock.advanceTimeBy(2_000)
                runOnIdle {
                    assertEquals(3, starts); assertEquals(2, stops)
                    assertEquals(.75f, animation.value, .001f)
                    animation.cancel()
                    assertEquals(0, animation.activeOwnedJobCount)
                    assertTrue(scope.isActive && sibling.isActive)
                }
                println("NATIVRA_DAMPED_CALLBACK_CUSTODY starts=$starts stops=$stops " +
                    "cancelledStartDrags=0 ownedAfterCancel=0 siblingPreserved=true")
            } finally {
                cleanupAnimation?.cancel()
                cleanupScope?.coroutineContext?.get(Job)?.cancel()
            }
        }
    }

    @Test fun removingAnActiveActualModifierLeavesNoReleaseWorkInTheCallerScopeAndRangeReplacementRecovers() {
        requireUiDragShaderApplication()
        runUiDragShaderTest {
            lateinit var scope: CoroutineScope
            lateinit var animation: DampedDragAnimation
            lateinit var retired: DampedDragAnimation
            lateinit var sibling: Job
            var cleanupScope: CoroutineScope? = null
            var cleanupAnimation: DampedDragAnimation? = null
            var cleanupRetired: DampedDragAnimation? = null
            val shown = mutableStateOf(true)
            val range = mutableStateOf(0f..1f)
            var starts = 0; var stops = 0; var disposals = 0
            try {
                setContent {
                    scope = rememberCallerOwnedAnimationScope()
                    cleanupScope = scope
                    Box(Modifier.size(160.dp).testTag("root")) {
                        if (shown.value) {
                            animation = remember(range.value) {
                                DampedDragAnimation(scope, range.value.start, range.value, .001f, 1f, 1.5f,
                                    onDragStarted = { starts++ }, onDragStopped = { stops++ },
                                    onDrag = { _, _ -> updateValue(range.value.endInclusive) })
                            }
                            cleanupAnimation = animation
                            val current = animation
                            DisposableEffect(current) { onDispose { current.cancel(); disposals++ } }
                            Box(Modifier.size(100.dp).then(current.modifier).testTag("drag"))
                        }
                    }
                }
                waitForIdle(); mainClock.autoAdvance = false
                runOnIdle { sibling = scope.launch(start = CoroutineStart.UNDISPATCHED) { awaitCancellation() } }
                onNodeWithTag("drag").performTouchInput { down(center); moveBy(Offset(20f, 0f)) }
                mainClock.advanceTimeBy(48)
                runOnUiThread {
                    retired = animation
                    cleanupRetired = retired
                    shown.value = false
                    Snapshot.sendApplyNotifications()
                }
                // A frozen clock needs an explicit frame for the active modifier to leave composition.
                mainClock.advanceTimeUntil(timeoutMillis = 1_000) { disposals == 1 }
                // Reset the injector and the actual scene only after the disposal has been observed.
                onNodeWithTag("root").performTouchInput { cancel() }
                cancelScenePointerInput()
                mainClock.advanceTimeBy(64)
                runOnIdle {
                    assertEquals(1, starts); assertEquals(0, stops); assertEquals(1, disposals)
                    assertEquals(0, retired.activeOwnedJobCount)
                    assertSame(sibling, scope.coroutineContext[Job]!!.children.filter { it.isActive }.single())
                    assertTrue(scope.isActive && sibling.isActive)
                    range.value = -2f..2f
                    shown.value = true
                    Snapshot.sendApplyNotifications()
                }
                mainClock.advanceTimeUntil(timeoutMillis = 1_000) { animation !== retired }
                onNodeWithTag("drag").performTouchInput { down(center); moveBy(Offset(20f, 0f)); up() }
                mainClock.advanceTimeBy(2_000)
                runOnIdle {
                    assertNotSame(retired, animation)
                    assertEquals(-2f..2f, animation.valueRange)
                    assertEquals(2f, animation.value, .001f)
                    assertEquals(2, starts); assertEquals(1, stops)
                    assertEquals(0, retired.activeOwnedJobCount)
                    animation.cancel()
                    assertTrue(scope.isActive && sibling.isActive)
                }
                println("NATIVRA_DAMPED_REMOVAL retiredOwned=0 cancelledStops=0 " +
                    "newRangeRecovered=true siblingPreserved=true")
            } finally {
                cleanupAnimation?.cancel()
                cleanupRetired?.cancel()
                cleanupScope?.coroutineContext?.get(Job)?.cancel()
            }
        }
    }

    @Test fun thousandSustainedUpdatesTraceActualJobTreesAcrossFramesAndRepressWithoutCancellingSiblingWork() {
        requireUiDragShaderApplication()
        // This case exercises the animation/job lanes, not pointer input (covered above).
        // The former empty scene used Skiko waitForIdle on UIKit Main with an
        // infinite timeout, although none of its nodes observed the animation.
        // That adds a global snapshot-idle loop and Darwin's nested runOnUiThread
        // runBlocking/run-loop bridge to a job-lane test. Neither can be bounded
        // by the elapsed assertion AFTER the call. Remove both waits entirely;
        // use finite explicit frames and inspect the actual animation jobs.
        // A fresh native run must confirm the historical stall is gone.
        onApplicationMain {
            val started = TimeSource.Monotonic.markNow()
            val scheduler = TestCoroutineScheduler()
            val clock = BroadcastFrameClock()
            val owner = SupervisorJob()
            val scope = CoroutineScope(StandardTestDispatcher(scheduler) + clock + owner)
            val animation = DampedDragAnimation(scope, 0f, 0f..1f, .001f, 1f, 1.5f, {}, {}, { _, _ -> })
            val sibling = scope.launch(start = CoroutineStart.UNDISPATCHED) { awaitCancellation() }
            val observedJobs = mutableSetOf<Job>()
            var maxRoot = 0; var maxActive = 0; var maxTotal = 0; var updates = 0; var represses = 0
            var frames = 0
            var maxFrameNs = 0L
            fun frame() {
                val frameStarted = TimeSource.Monotonic.markNow()
                scheduler.advanceTimeBy(16)
                scheduler.runCurrent()
                clock.sendFrame(scheduler.currentTime * 1_000_000L)
                scheduler.runCurrent()
                Snapshot.sendApplyNotifications()
                frames++
                maxFrameNs = maxOf(maxFrameNs, frameStarted.elapsedNow().inWholeNanoseconds)
                assertTrue(started.elapsedNow().inWholeMilliseconds < 10_000, "Animation workload exceeded 10s")
            }
            try {
                animation.press()
                repeat(50) { index ->
                    if (index > 0 && index % 10 == 0) { animation.release(); animation.press(); represses++ }
                    repeat(20) { update ->
                        animation.updateValue((index * 20 + update) / 999f)
                        updates++
                        observedJobs += ownedDescendants(owner)
                        scheduler.runCurrent()
                    }
                    frame()
                    val roots = owner.children.toList()
                    val descendants = ownedDescendants(owner)
                    observedJobs += descendants
                    maxRoot = maxOf(maxRoot, roots.size)
                    maxActive = maxOf(maxActive, descendants.count { it.isActive })
                    maxTotal = maxOf(maxTotal, descendants.size)
                    assertTrue(roots.size <= 3, "Unbounded root jobs after frame $index: ${roots.size}")
                    assertTrue(descendants.size <= 12, "Completed jobs accumulated at frame $index: ${descendants.size}")
                    assertTrue(roots.count { it.isActive && it !== sibling } <= 2,
                        "Active root jobs after frame $index: ${roots.count { it.isActive && it !== sibling }}")
                    assertTrue(descendants.count { it.isActive } <= 10,
                        "Active descendant jobs after frame $index: ${descendants.count { it.isActive }}")
                    assertTrue(animation.value.isFinite() && animation.progress in 0f..1f,
                        "Invalid value=${animation.value} progress=${animation.progress}")
                    assertTrue(animation.velocity.isFinite() && sibling.isActive,
                        "Invalid velocity=${animation.velocity} siblingActive=${sibling.isActive}")
                }
                // At most 125 explicit frames; never an unbounded scheduler.advanceUntilIdle().
                repeat(125) { if (animation.activeOwnedJobCount > 0) frame() }
                assertEquals(0, animation.activeOwnedJobCount)
                assertEquals(4, represses)
                assertEquals(1_000, updates)
                assertEquals(1f, animation.value, .001f)
                assertEquals(1f, animation.pressProgress, .001f)
                assertTrue(observedJobs.size >= 1_000, "Trace must include the actual per-update jobs")
                // 1,000 value jobs (plus each Animatable.animateTo's internal MutatorMutex
                // coroutineScope child); five feedback owners with three animateTo children
                // each; four cancelled delayed releases; the caller's unrelated sibling.
                assertTrue(observedJobs.size <= 2_000 + 5 * 7 + 4 + 1,
                    "More jobs allocated than the two bounded animation lanes require: ${observedJobs.size}")
                animation.cancel()
                scheduler.runCurrent()
                assertSame(sibling, owner.children.single())
                assertTrue(scope.isActive && sibling.isActive)
                val elapsedNs = started.elapsedNow().inWholeNanoseconds
                assertTrue(elapsedNs in 1 until 10_000_000_000L, "Stress workload stalled: elapsedNs=$elapsedNs")
                assertTrue(maxFrameNs in 1 until 1_000_000_000L, "One virtual frame stalled: $maxFrameNs ns")
                println("NATIVRA_DAMPED_JOB_TRACE updates=$updates frames=$frames represses=$represses maxRootChildren=$maxRoot " +
                    "maxActiveDescendants=$maxActive maxTotalDescendants=$maxTotal " +
                    "distinctObservedJobs=${observedJobs.size} elapsedNs=$elapsedNs maxFrameNs=$maxFrameNs " +
                    "virtualFrameClock=true hardwareFrameBudgetMeasured=false")
            } finally {
                animation.cancel()
                owner.cancel()
                scheduler.runCurrent()
                Snapshot.sendApplyNotifications()
            }
        }
    }
}

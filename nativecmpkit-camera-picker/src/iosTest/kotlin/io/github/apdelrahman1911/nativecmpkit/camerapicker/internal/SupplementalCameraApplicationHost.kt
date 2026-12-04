// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class,
    kotlin.experimental.ExperimentalNativeApi::class, kotlin.native.concurrent.ObsoleteWorkersApi::class)

package io.github.apdelrahman1911.nativecmpkit.camerapicker.internal

import kotlinx.cinterop.ExportObjCClass
import kotlinx.cinterop.ObjCObjectBase.OverrideInit
import kotlin.native.concurrent.FutureState
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.internal.test.GeneratedSuites
import kotlin.native.internal.test.testLauncherEntryPoint
import kotlin.system.exitProcess
import platform.Foundation.NSClassFromString
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSStringFromClass
import platform.Foundation.NSThread
import platform.Foundation.NSTimer
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDelegateProtocol
import platform.UIKit.UIApplicationMain
import platform.UIKit.UIResponder
import platform.UIKit.UIWindow

@kotlin.native.concurrent.ThreadLocal
private var supplementalArguments: Array<String> = emptyArray()

@ExportObjCClass(name = "NativecmpkitSupplementalCameraTestDelegate")
class SupplementalCameraApplicationDelegate : UIResponder, UIApplicationDelegateProtocol {
    @OverrideInit
    constructor() : super()

    private val windowOwner = NativeCameraApplicationDelegate()
    private var activationRequested = false

    override fun application(application: UIApplication, didFinishLaunchingWithOptions: Map<Any?, *>?): Boolean {
        // Reuse window registration for the existing Compose fixture. The supplemental
        // entry point owns activation and never starts the acceptance delegate's worker.
        return windowOwner.application(application, didFinishLaunchingWithOptions = didFinishLaunchingWithOptions)
    }

    override fun applicationDidBecomeActive(application: UIApplication) {
        check(NSThread.isMainThread)
        if (activationRequested) return
        activationRequested = true
        val deadline = NSProcessInfo.processInfo.systemUptime + 10.0
        NSTimer.scheduledTimerWithTimeInterval(0.05, repeats = true) { timer ->
            val readiness = runCatching { requireCameraApplicationWindow() }
            val window = readiness.getOrNull()
            if (window != null) {
                checkNotNull(timer).invalidate()
                runTests(window)
            } else if (NSProcessInfo.processInfo.systemUptime >= deadline) {
                println("Camera verification window failed to become ready: ${readiness.exceptionOrNull()?.message}")
                exitProcess(2)
            }
        }
    }

    private fun runTests(window: UIWindow) {
        val arguments = supplementalArguments
        val worker = Worker.start(name = "nativecmpkit-owned-supplemental-camera-tests")
        println("NATIVECMPKIT_UIKIT_ACTIVE mainWorker=${Worker.current.id} ownedWorker=${worker.id}")
        val runner = worker.execute(TransferMode.SAFE, { arguments }) { testLauncherEntryPoint(it) }
        NSTimer.scheduledTimerWithTimeInterval(0.05, repeats = true) { timer ->
            if (runner.state != FutureState.SCHEDULED) {
                checkNotNull(timer).invalidate()
                val runnerExit = try {
                    runner.result
                } catch (failure: Throwable) {
                    println("NATIVECMPKIT_UIKIT_RUNNER_ERROR type=${failure::class.simpleName}")
                    1
                }
                finishAfterWorkerTermination(worker, window, runnerExit)
            }
        }
    }

    private fun finishAfterWorkerTermination(worker: Worker, window: UIWindow, runnerExit: Int) {
        val termination = worker.requestTermination()
        NSTimer.scheduledTimerWithTimeInterval(0.05, repeats = true) { timer ->
            if (termination.state != FutureState.SCHEDULED) {
                checkNotNull(timer).invalidate()
                window.rootViewController = null
                window.hidden = true
                try {
                    termination.result
                } catch (failure: Throwable) {
                    println("NATIVECMPKIT_UIKIT_TERMINATION_ERROR type=${failure::class.simpleName}")
                    exitProcess(2)
                }
                println("NATIVECMPKIT_UIKIT_COMPLETED runnerExit=$runnerExit workerTerminated=true")
                exitProcess(runnerExit)
            }
        }
    }
}

fun supplementalCameraApplicationMain(arguments: Array<String>) {
    check(NSThread.isMainThread)
    check(GeneratedSuites.suites.isNotEmpty()) { "An empty generated registry is not a library test run" }
    supplementalArguments = arguments
    val delegate = checkNotNull(NSClassFromString("NativecmpkitSupplementalCameraTestDelegate"))
    UIApplicationMain(0, null, null, NSStringFromClass(delegate))
    exitProcess(2)
}

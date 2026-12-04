package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import kotlin.test.Test
import kotlin.test.assertEquals

class AppleBluetoothProbeTest {
    @Test
    fun scanningStartsOnceAndDisposalSilencesTheRetainedDelegate() {
        lateinit var delegate: AppleBluetoothDelegate
        val events = mutableListOf<String>()
        val probe = AppleBluetoothProbe(
            authorization = { BluetoothAuthorization.NotDetermined },
            openManager = {
                delegate = it
                val close: () -> Unit = { events += "close" }
                close
            },
        )

        probe.start { events += "change" }
        delegate.stateChanged({ false }) { error("scanned while powered off") }
        delegate.stateChanged({ true }) { events += "scan" }
        delegate.stateChanged({ true }) { error("scanned twice") }
        probe.stop()
        probe.stop()
        delegate.stateChanged({ error("read state after disposal") }) { error("scanned after disposal") }

        assertEquals(listOf("change", "change", "scan", "change", "close"), events)
    }

    @Test
    fun synchronousCompletionDuringConstructionClosesTheManagerAfterItReturns() {
        lateinit var delegate: AppleBluetoothDelegate
        lateinit var probe: AppleBluetoothProbe
        val events = mutableListOf<String>()
        probe = AppleBluetoothProbe(
            authorization = { BluetoothAuthorization.NotDetermined },
            openManager = {
                delegate = it
                delegate.stateChanged({ error("read state after completion") }) { error("scanned after completion") }
                events += "manager returned"
                val close: () -> Unit = { events += "close" }
                close
            },
        )

        probe.start {
            events += "change"
            probe.stop()
        }
        delegate.stateChanged({ true }) { error("late event started a scan") }
        probe.stop()

        assertEquals(listOf("change", "manager returned", "close"), events)
    }
}

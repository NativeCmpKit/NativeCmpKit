@file:OptIn(ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import kotlin.test.*

class AndroidPermissionRequestTest {
    private val gallery = Permission("test-gallery")
    private val storage = Permission("test-storage")
    private val fine = Permission("test-fine")
    private val coarse = Permission("test-coarse")
    private val background = Permission("test-background")
    private val unknown = Permission("test-unknown")
    private val notRequired = Permission("test-notRequired")
    private val mappings = mapOf(
        gallery to AndroidPermissionMapping("storage", maxSdkVersion = 32),
        storage to AndroidPermissionMapping("storage", maxSdkVersion = 32),
        fine to AndroidPermissionMapping(AndroidPermissionRequestPlan.FINE),
        coarse to AndroidPermissionMapping(AndroidPermissionRequestPlan.COARSE),
        background to AndroidPermissionMapping(AndroidPermissionRequestPlan.BACKGROUND, minSdkVersion = 29),
        notRequired to AndroidPermissionMapping("", alwaysGranted = true),
    )
    private fun plan(permissions: List<Permission>, sdk: Int) = AndroidPermissionRequestPlan(permissions, sdk, mapping = mappings::get)

    @Test fun unknownIsDeniedButExplicitOrVersionedNoGateIsNotRequired() {
        val plan = plan(listOf(unknown, notRequired, storage), 33)
        assertEquals(mapOf(unknown to false, notRequired to true, storage to true), plan.results { false })
        assertEquals(PermissionAvailability.Unsupported, plan.snapshot(unknown, { false }, { false }).details.availability)
        assertEquals(PermissionAvailability.NotRequired, plan.snapshot(storage, { false }, { false }).details.availability)
    }

    @Test fun aliasesDeduplicateNativeRequestAndFanOutToExactRequestedNames() {
        val plan = plan(listOf(storage, gallery, storage), 32)
        assertEquals(listOf("storage"), plan.foregroundPermissions { false })
        assertEquals(mapOf(storage to true, gallery to true), plan.results { it == "storage" })
        assertEquals(mapOf(gallery to true), plan(listOf(gallery), 32).results { true })
    }

    @Test fun fineIncludesCoarseOnAndroid12AndDoesNotTreatApproximateAsPrecise() {
        val plan = plan(listOf(fine, coarse), 31)
        assertEquals(listOf(AndroidPermissionRequestPlan.COARSE, AndroidPermissionRequestPlan.FINE), plan.foregroundPermissions { false })
        val result = plan.results { it == AndroidPermissionRequestPlan.COARSE }
        assertEquals(mapOf(fine to false, coarse to true), result)
        assertEquals(PermissionAccess.Approximate, plan.snapshot(fine, { it == AndroidPermissionRequestPlan.COARSE }, { false }).details.access)
        assertEquals(PermissionAccess.Approximate, plan.snapshot(coarse, { it == AndroidPermissionRequestPlan.COARSE }, { false }).details.access)
    }

    @Test fun approximateForegroundRemainsRequestableAndDoesNotRequireSettings() {
        val plan = plan(listOf(fine, coarse), 34)
        val approximate = plan.snapshot(fine, { it == AndroidPermissionRequestPlan.COARSE }, { false })
        assertEquals(PermissionStatus.Denied(false), approximate.status)
        assertEquals(PermissionAvailability.Available, approximate.details.availability)
        assertEquals(PermissionAccess.Approximate, approximate.details.access)
        assertEquals(PermissionRequestability.Requestable, approximate.details.requestability)
        assertNull(approximate.details.capability)
        assertNull(approximate.details.lastRequest)

        val precise = plan.snapshot(fine, { true }, { false })
        assertEquals(PermissionStatus.Granted, precise.status)
        assertEquals(PermissionAccess.Full, precise.details.access)
        assertEquals(PermissionRequestability.NotRequired, precise.details.requestability)
    }

    @Test fun selectedPhotosExposeLimitedScopeWithoutPretendingToGrantFullRead() {
        val image = Permission("test-images")
        val plan = AndroidPermissionRequestPlan(listOf(image), 34) {
            AndroidPermissionMapping(android.Manifest.permission.READ_MEDIA_IMAGES)
        }
        val snapshot = plan.snapshot(image, { it == android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED }, { false })
        assertFalse(snapshot.status.isGranted)
        assertEquals(PermissionAccess.Limited, snapshot.details.access)
    }

    @Test fun visualMediaRequestsExplicitlyOptIntoPartialAccessOnAndroid14AndLater() {
        val images = android.Manifest.permission.READ_MEDIA_IMAGES
        val videos = android.Manifest.permission.READ_MEDIA_VIDEO
        val selected = android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        val image = Permission("images")
        val video = Permission("videos")
        for (sdk in listOf(33, 34, 35, 37)) {
            val plan = AndroidPermissionRequestPlan(listOf(image, video, image), sdk) {
                AndroidPermissionMapping(if (it == image) images else videos)
            }
            val expected = listOf(images, videos) + if (sdk >= 34) listOf(selected) else emptyList()
            assertEquals(expected, plan.foregroundPermissions { false })
            assertEquals(expected, plan.foregroundPermissions { it == selected })
            assertEquals(mapOf(image to false, video to false), plan.results { it == selected })
            for (permission in listOf(image, video)) {
                val partial = plan.snapshot(permission, { it == selected }, { false })
                assertEquals(if (sdk >= 34) PermissionAccess.Limited else PermissionAccess.None, partial.details.access)
                val full = plan.snapshot(permission, { true }, { false })
                assertEquals(PermissionAccess.Full, full.details.access)
                assertTrue(full.status.isGranted) // Full grants may also hold SELECTED.
            }
        }
    }

    @Test fun android29BackgroundIsSeparateAndRequiresForeground() {
        val plan = plan(listOf(background, fine), 29)
        assertEquals(listOf(AndroidPermissionRequestPlan.FINE), plan.foregroundPermissions { false })
        assertTrue(plan.backgroundPermissions { false }.isEmpty())
        assertEquals(listOf(AndroidPermissionRequestPlan.BACKGROUND), plan.backgroundPermissions { it == AndroidPermissionRequestPlan.FINE })
    }

    @Test fun android30BackgroundIsSettingsOnlyWithoutImplicitEscalation() {
        val plan = plan(listOf(background), 30)
        assertTrue(plan.foregroundPermissions { false }.isEmpty())
        assertTrue(plan.backgroundPermissions { true }.isEmpty())
        assertEquals(PermissionRequestability.PrerequisiteRequired, plan.snapshot(background, { false }, { false }).details.requestability)
        assertEquals(PermissionRequestability.SettingsOnly, plan.snapshot(background, { it == AndroidPermissionRequestPlan.COARSE }, { false }).details.requestability)
    }

    @Test fun sdkBoundariesAndConstructorCompatibility() {
        val mapping = AndroidPermissionMapping("x", 23, 28, false)
        assertEquals("x", mapping.permissionString)
        fun result(sdk: Int) = AndroidPermissionRequestPlan(listOf(storage), sdk) { mapping }.results { false }.getValue(storage)
        assertTrue(result(22)); assertFalse(result(23)); assertFalse(result(28)); assertTrue(result(29))
    }

    @Test fun registryRejectsAmbiguousBlankButAllowsExplicitNoGate() {
        assertFailsWith<IllegalArgumentException> { AndroidPermissionRegistry.register(unknown, AndroidPermissionMapping("")) }
        assertFailsWith<IllegalArgumentException> { AndroidPermissionRegistry.register(unknown, AndroidPermissionMapping("x", 30, 20)) }
        AndroidPermissionRegistry.register(notRequired, AndroidPermissionMapping("", alwaysGranted = true))
        assertTrue(AndroidPermissionRegistry.getMapping(notRequired)!!.alwaysGranted)
    }

    @Test fun runnerCompletesEmptyAndAllFilteredWithoutNativeLaunch() {
        for (permissions in listOf(emptyList(), listOf(notRequired, unknown, storage))) {
            var result: Map<Permission, Boolean>? = null; var refreshes = 0
            val runner = AndroidPermissionRequestRunner({ plan(permissions, 33) }, { false }, { fail("native launch") }, { refreshes++ })
            runner.launch { assertEquals(1, refreshes); result = it }
            assertEquals(permissions.associateWith { it != unknown }, result)
        }
    }

    @Test fun runnerStagesNativeRequestsAndCompletesFullMapAfterRefresh() {
        val grants = mutableSetOf<String>(); val launches = mutableListOf<List<String>>()
        var result: Map<Permission, Boolean>? = null; var refreshed = false
        val runner = AndroidPermissionRequestRunner({ plan(listOf(gallery, storage, fine, background, unknown), 29) },
            grants::contains, { launches += it.toList() }, { refreshed = true })
        runner.launch { assertTrue(refreshed); result = it }
        assertEquals(listOf("storage", AndroidPermissionRequestPlan.FINE), launches.single())
        grants += launches.single()
        runner.onNativeResult(launches.single().associateWith { true })
        assertNull(result)
        assertEquals(listOf(AndroidPermissionRequestPlan.BACKGROUND), launches[1])
        grants += AndroidPermissionRequestPlan.BACKGROUND
        runner.onNativeResult(mapOf(AndroidPermissionRequestPlan.BACKGROUND to true))
        assertEquals(mapOf(gallery to true, storage to true, fine to true, background to true, unknown to false), result)
    }

    @Test fun cancelledNativeRequestStillCompletesEveryIdentityAndCanRelaunch() {
        var launches = 0; val results = mutableListOf<Map<Permission, Boolean>>()
        val runner = AndroidPermissionRequestRunner({ plan(listOf(gallery, storage, notRequired), 32) },
            { false }, { launches++ }, {})
        runner.launch { results += it }; runner.onNativeResult(emptyMap())
        runner.launch { results += it }; runner.onNativeResult(mapOf("storage" to false))
        assertEquals(2, launches)
        assertEquals(List(2) { mapOf(gallery to false, storage to false, notRequired to true) }, results)
    }

    @Test fun cancelledFineUpgradeDoesNotOpenBackgroundPromptOnAndroid29() {
        val launches = mutableListOf<List<String>>()
        val results = mutableListOf<Map<Permission, Boolean>>()
        val runner = AndroidPermissionRequestRunner(
            { plan(listOf(fine, coarse, background), 29) },
            { it == AndroidPermissionRequestPlan.COARSE },
            { launches += it.toList() },
            {},
        )

        runner.launch { results += it }
        runner.onNativeResult(emptyMap())

        assertEquals(listOf(listOf(AndroidPermissionRequestPlan.FINE)), launches)
        assertEquals(listOf(mapOf(fine to false, coarse to true, background to false)), results)
    }

    @Test fun realStorageRegistrationsKeepLegacyReadWriteAndAudioInTheirSdkRanges() {
        val read = Permission.ReadStorage
        val write = Permission.WriteStorage
        val audio = Permission.ReadAudio
        val permissions = listOf(read, write, audio)
        val legacyRead = android.Manifest.permission.READ_EXTERNAL_STORAGE
        val legacyWrite = android.Manifest.permission.WRITE_EXTERNAL_STORAGE
        val mediaAudio = android.Manifest.permission.READ_MEDIA_AUDIO
        val cases = mapOf(
            28 to listOf(legacyRead, legacyWrite),
            29 to listOf(legacyRead),
            30 to listOf(legacyRead),
            32 to listOf(legacyRead),
            33 to listOf(mediaAudio),
            37 to listOf(mediaAudio),
        )

        for ((sdk, expected) in cases) {
            val plan = AndroidPermissionRequestPlan(permissions, sdk)
            assertEquals(expected, plan.foregroundPermissions { false }, "API $sdk")
            val snapshot = plan.snapshot(write, { false }, { false })
            if (sdk >= 29) {
                assertEquals(PermissionAvailability.NotRequired, snapshot.details.availability, "API $sdk")
                assertEquals(PermissionAccess.Unknown, snapshot.details.access, "API $sdk")
            }
        }
    }

    @Test fun disposingRunnerSuppressesOldResults() {
        val runner = AndroidPermissionRequestRunner({ plan(listOf(fine), 31) }, { false }, {}, {})
        runner.launch { fail("disposed owner callback") }
        runner.dispose()
        runner.onNativeResult(emptyMap())
    }
}

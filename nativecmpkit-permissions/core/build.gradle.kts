// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
plugins {
    id("compose.multiplatform")
    id("module.publication")
}

kotlin {
    sourceSets.matching { it.name == "androidDeviceTest" }.configureEach {
        dependencies {
            implementation(libs.junit)
            implementation(libs.androidx.test.runner)
            implementation(libs.androidx.test.core)
            implementation(libs.androidx.test.junit)
        }
    }

    sourceSets.named("androidHostTest").dependencies {
        implementation(libs.junit)
        implementation(libs.robolectric)
        // Real public Gallery aliases; this is test-only, not a core API dependency.
        implementation(projects.nativecmpkitPermissions.nativecmpkitPermissionsGallery)
        implementation(projects.nativecmpkitPermissions.nativecmpkitPermissionsNotifications)
    }

    sourceSets.named("iosTest").dependencies {
        implementation(projects.nativecmpkitPermissions.nativecmpkitPermissionsCamera)
        implementation(projects.nativecmpkitPermissions.nativecmpkitPermissionsMicrophone)
        implementation(projects.nativecmpkitPermissions.nativecmpkitPermissionsLocation)
        implementation(projects.nativecmpkitPermissions.nativecmpkitPermissionsBackgroundLocation)
        implementation(projects.nativecmpkitPermissions.nativecmpkitPermissionsGallery)
        implementation(projects.nativecmpkitPermissions.nativecmpkitPermissionsNotifications)
    }

    sourceSets.commonTest.dependencies {
        implementation(libs.kotlinx.coroutines.test)
    }

    sourceSets.commonMain.dependencies {
        implementation(libs.kotlinx.coroutines.core)
        api(libs.compose.foundation)
    }

    sourceSets.androidMain.dependencies {
        implementation(libs.activity.compose)
    }
}

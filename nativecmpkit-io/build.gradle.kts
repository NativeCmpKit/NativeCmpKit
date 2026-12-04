// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
plugins {
    id("compose.multiplatform")
    id("module.publication")
}

// IO has no Compose declarations; the plugin supplies transitive browser runtime resources only.
composeCompiler {
    targetKotlinPlatforms.set(emptySet())
}

kotlin {
    sourceSets.matching { it.name == "androidDeviceTest" }.configureEach {
        kotlin.srcDir("src/androidTestFixtures/kotlin")
        dependencies {
            implementation(libs.junit)
            implementation(libs.androidx.test.runner)
            implementation(libs.androidx.test.core)
            implementation(libs.androidx.test.junit)
            implementation(libs.androidx.core)
            // Actual native IO/Coil lifecycle checks share one self-instrumenting APK.
            implementation(projects.nativecmpkitFilePickerCoil)
            implementation(libs.coil)
        }
    }

    sourceSets.named("androidHostTest") {
        kotlin.srcDir("src/androidTestFixtures/kotlin")
        dependencies {
            implementation(libs.junit)
            implementation(libs.robolectric)
        }
    }

    sourceSets.commonMain.dependencies {
        implementation(libs.kotlinx.coroutines.core)
        api(projects.nativecmpkitCore)
        api(libs.kotlinx.io.core)
    }

    sourceSets.commonTest.dependencies {
        implementation(libs.kotlinx.coroutines.test)
        implementation(libs.kotlin.test)
    }

    sourceSets.desktopTest.dependencies {
        implementation(libs.kotlinx.coroutines.core)
    }

    sourceSets.webMain.dependencies {
        // W3C File is part of the public KmpFile constructor/property and extension API.
        api(libs.kotlinx.browser)
    }
}

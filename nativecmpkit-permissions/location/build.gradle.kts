plugins {
    id("compose.multiplatform")
    id("module.publication")
}

kotlin {
    sourceSets.iosMain.dependencies {
        implementation(libs.kotlinx.coroutines.core)
    }

    sourceSets.commonTest.dependencies {
        implementation(libs.kotlinx.coroutines.test)
    }

    sourceSets.commonMain.dependencies {
        api(projects.nativecmpkitPermissions.nativecmpkitPermissionsCore)
    }
}

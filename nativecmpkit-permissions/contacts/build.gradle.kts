plugins {
    id("compose.multiplatform")
    id("module.publication")
}

kotlin {
    sourceSets.named("androidHostTest").dependencies {
        implementation(libs.junit)
        implementation(libs.robolectric)
    }

    sourceSets.androidMain.dependencies {
        implementation(libs.activity.compose)
        implementation(libs.kotlinx.coroutines.core)
    }

    sourceSets.commonMain.dependencies {
        api(projects.nativecmpkitPermissions.nativecmpkitPermissionsCore)
    }
}

// Nativra module and sample projects.
rootProject.name = "Nativra"

pluginManagement {
    includeBuild("convention-plugins")
    repositories {
        google {
            mavenContent {
                releasesOnly()
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    @Suppress("UnstableApiUsage")
    repositories {
        google()
        mavenCentral()
    }
}

// Verification requires an explicitly installed JDK17, not a remote JVM resolver.
// See docs/testing/installed-jdk17-prerequisite.md.

include(
    // Artifact modules
    ":nativra-core",
    ":nativra-ui",
    ":nativra-webview",
    ":nativra-cupertino-icons",
    ":nativra-navigation",
    ":nativra-io",
    ":nativra-file-picker",
    ":nativra-file-picker-coil",
    ":nativra-permissions",
    ":nativra-permissions:core",
    ":nativra-permissions:camera",
    ":nativra-permissions:gallery",
    ":nativra-permissions:location",
    ":nativra-permissions:background-location",
    ":nativra-permissions:bluetooth",
    ":nativra-permissions:contacts",
    ":nativra-permissions:calendar",
    ":nativra-permissions:notifications",
    ":nativra-permissions:wifi",
    ":nativra-permissions:microphone",
    ":nativra-geo",
    ":nativra-maps",
    ":nativra-camera-picker",
    ":nativra-share",
    // Sample modules
    ":sample:android",
    ":sample:desktop",
    ":sample:web-js",
    ":sample:web-wasm",
    ":sample:common",
)

// Rename projects to keep published artifact names unchanged
project(":nativra-permissions:core").name = "nativra-permissions-core"
project(":nativra-permissions:camera").name = "nativra-permissions-camera"
project(":nativra-permissions:gallery").name = "nativra-permissions-gallery"
project(":nativra-permissions:location").name = "nativra-permissions-location"
project(":nativra-permissions:background-location").name = "nativra-permissions-background-location"
project(":nativra-permissions:bluetooth").name = "nativra-permissions-bluetooth"
project(":nativra-permissions:contacts").name = "nativra-permissions-contacts"
project(":nativra-permissions:calendar").name = "nativra-permissions-calendar"
project(":nativra-permissions:notifications").name = "nativra-permissions-notifications"
project(":nativra-permissions:wifi").name = "nativra-permissions-wifi"
project(":nativra-permissions:microphone").name = "nativra-permissions-microphone"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")
enableFeaturePreview("STABLE_CONFIGURATION_CACHE")

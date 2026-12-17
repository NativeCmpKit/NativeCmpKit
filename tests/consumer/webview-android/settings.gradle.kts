pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}

rootProject.name = "nativra-webview-android-consumer"

val candidate = File(providers.gradleProperty("nativraRepository").get())
require(candidate.isAbsolute && candidate.isDirectory)

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        exclusiveContent {
            forRepository { maven { url = candidate.toURI() } }
            filter { includeGroup("io.github.nativra") }
        }
        google()
        mavenCentral()
    }
}

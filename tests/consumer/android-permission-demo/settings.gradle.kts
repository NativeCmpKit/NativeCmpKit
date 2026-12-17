// Disposable source-only API33/34/35 test host; no repository publication.
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
    versionCatalogs { create("libs") { from(files("../../../gradle/libs.versions.toml")) } }
}
rootProject.name = "nativra-owned-android-permission-demo"
includeBuild("../../..") {
    dependencySubstitution {
        substitute(module("verification.nativra:unpublished-permission-core"))
            .using(project(":nativra-permissions:nativra-permissions-core"))
        substitute(module("verification.nativra:unpublished-permission-gallery"))
            .using(project(":nativra-permissions:nativra-permissions-gallery"))
        substitute(module("verification.nativra:unpublished-permission-microphone"))
            .using(project(":nativra-permissions:nativra-permissions-microphone"))
        substitute(module("verification.nativra:unpublished-picker"))
            .using(project(":nativra-file-picker"))
    }
}

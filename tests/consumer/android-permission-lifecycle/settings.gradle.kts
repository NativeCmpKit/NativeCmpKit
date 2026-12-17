// Apache-2.0; disposable source consumer only, never a publishing project.
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
    versionCatalogs { create("libs") { from(files("../../../gradle/libs.versions.toml")) } }
}
rootProject.name = "nativra-owned-android-permission-lifecycle"
includeBuild("../../..") {
    dependencySubstitution {
        substitute(module("verification.nativra:unpublished-permission-core"))
            .using(project(":nativra-permissions:nativra-permissions-core"))
        substitute(module("verification.nativra:unpublished-permission-location"))
            .using(project(":nativra-permissions:nativra-permissions-location"))
        substitute(module("verification.nativra:unpublished-permission-background-location"))
            .using(project(":nativra-permissions:nativra-permissions-background-location"))
        substitute(module("verification.nativra:unpublished-permission-camera"))
            .using(project(":nativra-permissions:nativra-permissions-camera"))
        substitute(module("verification.nativra:unpublished-permission-notifications"))
            .using(project(":nativra-permissions:nativra-permissions-notifications"))
    }
}

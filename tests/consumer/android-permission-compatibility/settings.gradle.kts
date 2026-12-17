// SPDX-License-Identifier: Apache-2.0
// Unpublished public-library verification only, not a sample or publishing project.
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
    versionCatalogs { create("libs") { from(files("../../../gradle/libs.versions.toml")) } }
}
rootProject.name = "nativra-owned-permission-compatibility-verification"
include(":helper", ":reporter")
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
    }
}

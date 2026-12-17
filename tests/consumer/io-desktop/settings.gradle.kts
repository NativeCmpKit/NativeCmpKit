// Explicitly PARTIAL standalone consumer; no producer/composite/source fallback.
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "nativra-core-io-desktop-consumer"

val candidateRepository = providers.gradleProperty("nativraRepository").orNull
    ?: error("Pass the exact absolute local -PnativraRepository")
val candidateDirectory = java.io.File(candidateRepository)
require(candidateDirectory.isAbsolute && candidateDirectory.isDirectory) {
    "nativraRepository must be an existing absolute local Maven repository directory"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        exclusiveContent {
            forRepository {
                maven {
                    name = "PartialCoreIoCandidateOnly"
                    url = candidateDirectory.toURI()
                    metadataSources {
                        gradleMetadata()
                        mavenPom()
                    }
                }
            }
            filter { includeGroup("io.github.nativra") }
        }
        google()
        mavenCentral()
    }
}

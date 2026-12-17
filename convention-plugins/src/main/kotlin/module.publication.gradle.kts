// Modified for nativeCmpkit migration (2026-10-24); upstream authorship is retained below.
plugins {
    id("com.vanniktech.maven.publish")
}

val localVerification = providers.gradleProperty("nativecmpkitVerification").orNull == "true"
val releaseTag = providers.gradleProperty("release.tag")
val releaseRevision = providers.gradleProperty("release.revision")
require(releaseTag.isPresent == releaseRevision.isPresent) {
    "Release POM provenance requires both release.tag and release.revision."
}
if (releaseTag.isPresent) {
    val tag = releaseTag.get()
    require(tag == "v${project.version}" &&
        !project.version.toString().endsWith("-SNAPSHOT", ignoreCase = true)) {
        "The release POM tag must match the non-snapshot publication version."
    }
    val revision = providers.exec {
        workingDir(rootProject.layout.projectDirectory)
        commandLine("git", "rev-parse", "--verify", "HEAD")
    }.standardOutput.asText.get().trim()
    val taggedRevision = providers.exec {
        workingDir(rootProject.layout.projectDirectory)
        commandLine("git", "rev-parse", "--verify", "refs/tags/$tag^{commit}")
    }.standardOutput.asText.get().trim()
    require(releaseRevision.get().matches(Regex("[0-9a-f]{40}")) &&
        releaseRevision.get() == revision && taggedRevision == revision) {
        "The release POM revision and tag must identify the checked-out Git commit."
    }
}

// Standalone Central operations do not always execute the root repository-task guard.
tasks.matching { it.name.contains("MavenCentral", ignoreCase = true) }.configureEach {
    doFirst {
        check(providers.gradleProperty("nativecmpkitNativeMode").orNull == "release") {
            "Maven Central operations require explicit -PnativecmpkitNativeMode=release."
        }
    }
}

publishing {
    repositories {
        maven {
            name = "NativecmpkitVerification"
            url = uri(rootProject.layout.buildDirectory.dir("verification-repo"))
        }
    }
}

mavenPublishing {
    publishToMavenCentral(automaticRelease = true)
    // The root task guard permits unsigned artifacts ONLY in this exact, isolated
    // file repository mode; remote/Central tasks reject the mode outright.
    if (!localVerification) signAllPublications()

    coordinates(group.toString(), project.name, version.toString())

    pom {
        name.set("NativeCmpKit - " + project.name.removePrefix("nativecmpkit-"))
        description.set("Independent Kotlin Multiplatform native component toolkit, derived from Calf under Apache-2.0.")
        url.set("https://github.com/NativeCmpKit/NativeCmpKit")

        licenses {
            license {
                name.set("Apache-2.0")
                url.set("https://opensource.org/licenses/Apache-2.0")
            }
        }
        developers {
            developer {
                id.set("Apdelrahman1911")
                name.set("abdelrahman fahmy")
                url.set("https://github.com/Apdelrahman1911")
            }
            developer {
                id.set("MohamedRejeb")
                name.set("Mohamed Rejeb")
                email.set("mohamedrejeb445@gmail.com")
            }
        }
        issueManagement {
            system.set("GitHub")
            url.set("https://github.com/NativeCmpKit/NativeCmpKit/issues")
        }
        scm {
            connection.set("scm:git:https://github.com/NativeCmpKit/NativeCmpKit.git")
            developerConnection.set("scm:git:ssh://git@github.com/NativeCmpKit/NativeCmpKit.git")
            url.set("https://github.com/NativeCmpKit/NativeCmpKit")
            tag.set(releaseTag)
        }
        releaseRevision.orNull?.let { properties.put("releaseSourceRevision", it) }
    }
}

configureIndependentPublicationCoordinates()
configurePublicationNotices()

// Library JS KLIBs must not bundle duplicate 3.3 MiB copies of skiko.wasm/skiko.mjs
// from org.jetbrains.compose's web runtime unpacker; consuming web apps supply Skiko once.
// jsTestProcessResources is intentionally untouched so jsBrowserTest keeps its Skiko runtime.
tasks.matching { it.name == "jsProcessResources" }.configureEach {
    if (this is org.gradle.api.tasks.AbstractCopyTask) {
        exclude("**/skiko.wasm", "**/skiko.mjs", "**/skikod8.mjs", "**/skiko.js", "**/skiko.wasm.map")
    }
}

// Modified for nativra migration (2026-10-24); no publication is authorized by this change.
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.gradle.api.publish.maven.tasks.PublishToMavenLocal
import java.io.File
import io.github.nativra.buildlogic.PublicationVersionPolicy
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnLockMismatchReport
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnPlugin
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnRootEnvSpec
import org.jetbrains.kotlin.gradle.targets.web.yarn.BaseYarnRootEnvSpec

plugins {
    alias(libs.plugins.androidApplication).apply(false)
    alias(libs.plugins.androidKotlinMultiplatformLibrary).apply(false)
    alias(libs.plugins.kotlinMultiplatform).apply(false)
    alias(libs.plugins.kotlinJvm).apply(false)
    alias(libs.plugins.kotlinSerialization).apply(false)
    alias(libs.plugins.composeCompiler).apply(false)
    alias(libs.plugins.composeMultiplatform).apply(false)
    alias(libs.plugins.vanniktech.maven.publish).apply(false)
    // Resolve the existing convention classpath without applying its publisher.
    // The root and executable convention tests share one version policy.
    id("module.publication").apply(false)
}

// JS and Wasm have separate KGP environments and lock stores. These exact
// versions retain the project's reviewed Node24/Yarn pins; registry checksums
// are a TOFU bootstrap, not an independently reviewed supply-chain trust root.
fun BaseYarnRootEnvSpec.freezeNativraDependencies() {
    version.set("1.22.22")
    ignoreScripts.set(true)
    yarnLockMismatchReport.set(YarnLockMismatchReport.FAIL)
    yarnLockAutoReplace.set(false)
    reportNewYarnLock.set(true)
}
// KGP2.4.20 creates a modern spec in EACH project. NpmProject/webpack use
// that local spec, not the root setup spec. Pin every late-applied instance:
// otherwise Wasm inherits26.2.0 while the root only installs24.16.0.
allprojects {
    plugins.withType<NodeJsPlugin> {
        extensions.configure<NodeJsEnvSpec> { version.set("24.16.0") }
    }
    plugins.withType<WasmNodeJsPlugin> {
        extensions.configure<WasmNodeJsEnvSpec> { version.set("24.16.0") }
    }
}
plugins.withType<YarnPlugin> {
    extensions.configure<YarnRootEnvSpec> { freezeNativraDependencies() }
}
plugins.withType<WasmYarnPlugin> {
    extensions.configure<WasmYarnRootEnvSpec> { freezeNativraDependencies() }
}

val nativraVersion = providers.gradleProperty("nativra.version")
    .orElse("${libs.versions.nativra.get()}-SNAPSHOT")
PublicationVersionPolicy.validate(nativraVersion.get())

val verificationMode = providers.gradleProperty("nativraVerification").orElse("false")
require(verificationMode.get() in setOf("true", "false")) { "nativraVerification must be true or false" }
val verificationRepository = layout.buildDirectory.dir("verification-repo")
val verificationTargets = providers.gradleProperty("nativraVerificationTargets").orElse("desktop")
require(verificationTargets.get() in setOf("desktop", "all")) { "Verification targets must be desktop or all" }
val stageVerificationPublications = tasks.register("stageVerificationPublications") {
    group = "verification"
    description = "Stage isolated candidate Maven publications only under build/verification-repo; never contact a remote repository."
    doFirst {
        check(verificationMode.get() == "true") { "Local staging requires -PnativraVerification=true" }
    }
}

allprojects {
    group = "io.github.nativra"
    version = nativraVersion.get()

    // A deliberate local opt-in is a safety interlock, not owner authorization.
    // Publishing still requires an explicit owner request and verified credentials/namespace.
    val allowPublishing = providers.gradleProperty("nativra.allowPublishing")
    tasks.withType<PublishToMavenRepository>().configureEach {
        doFirst {
            val destination = repository.url
            val exactVerificationRepository = repository.name == "NativraVerification" &&
                destination.scheme == "file" && destination.authority.isNullOrEmpty() &&
                File(destination).canonicalFile == verificationRepository.get().asFile.canonicalFile
            if (exactVerificationRepository) {
                check(verificationMode.get() == "true") {
                    "Isolated local staging requires -PnativraVerification=true."
                }
            } else {
                check(verificationMode.get() != "true") {
                    "Local verification mode forbids ALL remote/arbitrary-repository publication, even with an allowPublishing flag."
                }
                check(allowPublishing.orNull == "true") {
                    "Publishing is disabled. Obtain owner authorization before using -Pnativra.allowPublishing=true."
                }
                check(providers.gradleProperty("nativraNativeMode").orNull == "release") {
                    "Remote publication requires explicit full-matrix native release mode and its verification gates."
                }
            }
        }
    }
    tasks.withType<PublishToMavenLocal>().configureEach {
        doFirst { error("Use isolated stageVerificationPublications instead of modifying the user's Maven-local repository.") }
    }
    // Vanniktech also exposes standalone Central deployment/release/drop tasks;
    // those may contact Central without executing PublishToMavenRepository.
    tasks.configureEach {
        if (name.contains("MavenCentral", ignoreCase = true)) {
            doFirst {
                check(verificationMode.get() != "true") {
                    "Maven Central operations are forbidden in local verification mode."
                }
                check(allowPublishing.orNull == "true") {
                    "Maven Central operations are disabled until owner-authorized publishing is explicitly enabled."
                }
            }
        }
    }
}

// KGP/AGP register publications late. Match actual publication tasks, not guessed
// artifact files; the partial desktop mode explicitly leaves other variants unstaged.
gradle.projectsEvaluated {
    val selected = if (verificationTargets.get() == "all")
        setOf("kotlinMultiplatform", "android", "desktop", "js", "wasmJs", "iosArm64", "iosSimulatorArm64")
    else setOf("kotlinMultiplatform", "desktop")
    stageVerificationPublications.configure {
        dependsOn(subprojects.flatMap { subproject ->
            subproject.tasks.withType<PublishToMavenRepository>().filter {
                it.repository.name == "NativraVerification" && it.publication.name in selected
            }
        })
    }
}

import java.nio.file.Files
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier

plugins { id("com.android.application") version "9.4.0" }

val candidateVersion = providers.gradleProperty("nativraVersion").get()
require(Regex("[0-9]+\\.[0-9]+\\.[0-9]+(?:-[A-Za-z0-9]+(?:[.-][A-Za-z0-9]+)*)?").matches(candidateVersion))
val candidateGroup = "io.github.nativra"
val candidateModules = listOf(
    "nativra-camera-picker",
    "nativra-core",
    "nativra-cupertino-icons",
    "nativra-file-picker",
    "nativra-file-picker-coil",
    "nativra-geo",
    "nativra-io",
    "nativra-navigation",
    "nativra-permissions",
    "nativra-permissions-background-location",
    "nativra-permissions-bluetooth",
    "nativra-permissions-calendar",
    "nativra-permissions-camera",
    "nativra-permissions-contacts",
    "nativra-permissions-core",
    "nativra-permissions-gallery",
    "nativra-permissions-location",
    "nativra-permissions-microphone",
    "nativra-permissions-notifications",
    "nativra-permissions-wifi",
    "nativra-share",
    "nativra-ui",
    "nativra-webview",
)

android {
    namespace = "nativra.consumer.minsdk"
    compileSdk = 37
    defaultConfig {
        applicationId = "nativra.consumer.minsdk"
        minSdk = 23
        targetSdk = 37
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies { candidateModules.forEach { implementation("$candidateGroup:$it:$candidateVersion") } }

// Check real resolved bytes, not just requested coordinates, before accepting the APK.
tasks.register("verifyCandidateBindings") {
    outputs.upToDateWhen { false }
    doLast {
        val repository = file(providers.gradleProperty("nativraRepository").get())
        val seen = mutableSetOf<String>()
        for (artifact in configurations.getByName("debugRuntimeClasspath").incoming.artifacts.artifacts) {
            val id = artifact.id.componentIdentifier
            check(id !is ProjectComponentIdentifier) { "Producer project substitution is forbidden" }
            if (id is ModuleComponentIdentifier && id.group == candidateGroup) {
                check(id.version == candidateVersion)
                val root = candidateModules.single { id.module == it || id.module == "$it-android" }
                val staged = repository.resolve("${candidateGroup.replace('.', '/')}/${id.module}/$candidateVersion/${artifact.file.name}")
                check(staged.isFile && Files.mismatch(staged.toPath(), artifact.file.toPath()) == -1L) {
                    "Resolved Android artifact differs from the staged candidate: $id"
                }
                seen += root
            }
        }
        check(seen == candidateModules.toSet()) { "Missing candidate Android roots: ${candidateModules.toSet() - seen}" }
        println("MIN_SDK_23_CANDIDATE_ROOTS=${seen.size}")
    }
}
tasks.named("preBuild") { dependsOn("verifyCandidateBindings") }

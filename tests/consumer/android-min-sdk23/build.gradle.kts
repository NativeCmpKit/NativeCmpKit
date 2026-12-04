import java.nio.file.Files
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier

plugins { id("com.android.application") version "9.4.0" }

val candidateVersion = providers.gradleProperty("nativecmpkitVersion").get()
require(Regex("[0-9]+\\.[0-9]+\\.[0-9]+(?:-[A-Za-z0-9]+(?:[.-][A-Za-z0-9]+)*)?").matches(candidateVersion))
val candidateGroup = "io.github.apdelrahman1911.nativecmpkit"
val candidateModules = listOf(
    "nativecmpkit-camera-picker",
    "nativecmpkit-core",
    "nativecmpkit-cupertino-icons",
    "nativecmpkit-file-picker",
    "nativecmpkit-file-picker-coil",
    "nativecmpkit-geo",
    "nativecmpkit-io",
    "nativecmpkit-navigation",
    "nativecmpkit-permissions",
    "nativecmpkit-permissions-background-location",
    "nativecmpkit-permissions-bluetooth",
    "nativecmpkit-permissions-calendar",
    "nativecmpkit-permissions-camera",
    "nativecmpkit-permissions-contacts",
    "nativecmpkit-permissions-core",
    "nativecmpkit-permissions-gallery",
    "nativecmpkit-permissions-location",
    "nativecmpkit-permissions-microphone",
    "nativecmpkit-permissions-notifications",
    "nativecmpkit-permissions-wifi",
    "nativecmpkit-share",
    "nativecmpkit-ui",
    "nativecmpkit-webview",
)

android {
    namespace = "nativecmpkit.consumer.minsdk"
    compileSdk = 37
    defaultConfig {
        applicationId = "nativecmpkit.consumer.minsdk"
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
        val repository = file(providers.gradleProperty("nativecmpkitRepository").get())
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

// Local staging for the WebView metadata and Desktop publications.
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.gradle.kotlin.dsl.withType

val suppliedRoot = java.io.File(checkNotNull(System.getProperty("nativra.webviewStagingRoot")))
check(suppliedRoot.isAbsolute && suppliedRoot.isDirectory) { "WebView staging requires an existing absolute root" }
val selectedRoot = suppliedRoot.canonicalFile
val publicationsByTask = mapOf(
    "publishKotlinMultiplatformPublicationToNativraVerificationRepository" to "kotlinMultiplatform",
    "publishDesktopPublicationToNativraVerificationRepository" to "desktop",
)

gradle.beforeProject {
    val root = rootProject
    if (root.projectDir.canonicalFile != selectedRoot || path != ":nativra-webview") return@beforeProject
    // Gradle's explicit task selection owns discovery. Attach guards before the
    // publication plugin creates its tasks, then inspect their configured inputs.
    tasks.withType<PublishToMavenRepository>().configureEach {
        val expectedPublication = publicationsByTask[name] ?: return@configureEach
        val task = this
        task.doFirst {
            check(root.name == "Nativra") { "Unexpected WebView staging root identity" }
            check(root.providers.gradleProperty("nativraVerification").orNull == "true") { "WebView staging requires local verification mode" }
            check(root.providers.gradleProperty("nativraVerificationTargets").orNull == "desktop") { "WebView staging requires the desktop-only verification target" }
            check(root.providers.gradleProperty("nativra.version").orNull == "0.1.0-preview.1") { "Unexpected WebView staging candidate version" }
            val stagingRepository = root.layout.buildDirectory.dir("verification-repo").get().asFile.canonicalFile
            val repository = task.repository
            val url = repository.url
            check(repository.name == "NativraVerification" && url.scheme == "file" &&
                url.authority.isNullOrEmpty() && java.io.File(url).canonicalFile == stagingRepository) {
                "WebView staging must use the exact isolated local repository"
            }
            val publication = task.publication
            check(publication.name == expectedPublication && publication.groupId == "io.github.nativra" &&
                publication.version == "0.1.0-preview.1") { "Unexpected WebView publication identity" }
            val expectedArtifact = "nativra-webview" + if (expectedPublication == "desktop") "-desktop" else ""
            check(publication.artifactId == expectedArtifact) { "Unexpected WebView publication artifact identity" }
        }
        task.doLast { println("NATIVRA_WEBVIEW_STAGE task=${task.path} group=${task.publication.groupId} version=${task.publication.version}") }
    }
}

// Local staging for the WebView metadata and Desktop publications.
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.gradle.kotlin.dsl.withType

val selectedRoot = java.io.File(checkNotNull(System.getProperty("nativecmpkit.webviewStagingRoot"))).canonicalFile
check(selectedRoot.isAbsolute && selectedRoot.isDirectory) { "WebView staging requires an existing absolute root" }

gradle.projectsEvaluated {
    val root = rootProject
    if (root.projectDir.canonicalFile != selectedRoot) return@projectsEvaluated
    check(root.name == "NativeCmpKit") { "Unexpected WebView staging root identity" }
    check(root.providers.gradleProperty("nativecmpkitVerification").orNull == "true") { "WebView staging requires local verification mode" }
    check(root.providers.gradleProperty("nativecmpkitVerificationTargets").orNull == "desktop") { "WebView staging requires the desktop-only verification target" }
    check(root.providers.gradleProperty("nativeCmpkit.version").orNull == "0.1.0-preview.1") { "Unexpected WebView staging candidate version" }
    val stagingRepository = root.layout.buildDirectory.dir("verification-repo").get().asFile.canonicalFile
    val module = root.project(":nativecmpkit-webview")
    val publicationNames = setOf("kotlinMultiplatform", "desktop")
    val publicationTasks = module.tasks.withType<PublishToMavenRepository>()
    val localPublications = publicationTasks.matching {
        it.repository.name == "NativecmpkitVerification" && it.publication.name in publicationNames
    }
    localPublications.configureEach {
        val task = this
        val url = task.repository.url
        check(url.scheme == "file" && url.authority.isNullOrEmpty() && java.io.File(url).canonicalFile == stagingRepository) { "WebView staging must use the exact isolated local repository" }
        check(task.publication.groupId == "io.github.apdelrahman1911.nativecmpkit" && task.publication.version == "0.1.0-preview.1") { "Unexpected WebView publication group/version" }
        check(task.publication.artifactId == "nativecmpkit-webview" + if (task.publication.name == "desktop") "-desktop" else "") { "Unexpected WebView publication artifact identity" }
        task.doLast { println("NATIVECMPKIT_WEBVIEW_STAGE task=${task.path} group=${task.publication.groupId} version=${task.publication.version}") }
    }
    root.tasks.register("stageWebViewVerificationPublications") {
        group = "verification"
        description = "PARTIAL: stage WebView metadata+desktop only into the exact local verification repository"
        // Publication tasks can be registered by another projectsEvaluated listener.
        dependsOn(root.providers.provider {
            val selected = localPublications.toList()
            val names = selected.map { it.publication.name }
            check(names.size == publicationNames.size && names.toSet() == publicationNames) {
                val observed = module.tasks.names.filter { it.contains("PublicationTo") }.sorted()
                "WebView staging requires exactly root and desktop publications; selected=${names.sorted()}, observed=$observed"
            }
            selected
        })
    }
}

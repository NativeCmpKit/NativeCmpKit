import groovy.json.JsonSlurper
import java.security.MessageDigest
import org.gradle.api.Project
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.bundling.Zip
import org.gradle.jvm.tasks.Jar
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType

/**
 * Accompany every published coordinate with lightweight legal notices without duplicating
 * repository-only research archives (licenses/native-dependency-supplements/**) or bloated
 * javadoc bundles across Maven Central publications.
 */
fun Project.configurePublicationNotices() {
    val moduleName = name
    val root = rootProject.layout.projectDirectory
    val isNative = moduleName in setOf("nativecmpkit-file-picker", "nativecmpkit-share")
    val nativeNotices = rootProject.layout.buildDirectory.dir("native-notices/$moduleName")
    val embedded = layout.buildDirectory.dir("publication-notices/embedded")
    val javadocStub = layout.buildDirectory.dir("publication-notices/javadoc-stub")
    val rootNotices = listOf("LICENSE", "NOTICE", "THIRD_PARTY_NOTICES.md").map(root::file)

    val prepareEmbedded = tasks.register<Sync>("prepareEmbeddedPublicationNotices") {
        group = "verification"
        description = "Prepare lightweight module-scoped legal notices for JVM/AAR/sources archives."
        into(embedded)
        from(rootNotices) { into("META-INF/nativecmpkit/$moduleName") }
        from(root.dir("licenses")) {
            // Historical research/correspondence JSON archives remain in Git; never bloat published JARs.
            exclude("native-dependency-supplements/**")
            into("META-INF/nativecmpkit/$moduleName/licenses")
        }
        duplicatesStrategy = DuplicatesStrategy.FAIL
    }

    val prepareJavadocStub = tasks.register("prepareMinimalJavadocStub") {
        group = "verification"
        description = "Generate a minimal Maven-Central-compliant Javadoc stub README."
        outputs.dir(javadocStub)
        doLast {
            val outDir = javadocStub.get().asFile
            outDir.mkdirs()
            outDir.resolve("README.txt").writeText(
                """
                NativeCmpKit ($moduleName) — Kotlin Multiplatform API Documentation

                This minimal Javadoc stub satisfies Maven Central publication requirements
                without duplicating multi-megabyte assets across 161 KMP target coordinates.

                Documentation and source repository:
                  https://github.com/NativeCmpKit/NativeCmpKit
                License: Apache-2.0
                """.trimIndent() + "\n",
                Charsets.UTF_8,
            )
        }
    }

    // KGP source archives use the current JVM Jar base. The deprecated
    // org.gradle.api.tasks.bundling.Jar is only a subclass of this type.
    tasks.withType<Jar>().configureEach {
        if (name.endsWith("JavadocJar", ignoreCase = true) || archiveClassifier.orNull == "javadoc") {
            from(prepareJavadocStub)
        } else {
            from(prepareEmbedded)
            if (isNative && name == "desktopJar") {
                // Only desktopJar ships the 5-OS Rust JNI native libraries; attach native crate notices there.
                from(nativeNotices)
            }
        }
    }
    // AGP 9.4's public BundleAar task extends Zip. Keep the match narrow so
    // independent resource/source archives are not silently rewritten.
    tasks.withType<Zip>().matching { it.name.endsWith("Aar") }.configureEach { from(prepareEmbedded) }

    val verifyNotices = tasks.register("verifyPublicationNotices") {
        group = "verification"
        description = "Reject candidate publications with absent/stale/incomplete native dependency notice collection."
        dependsOn(prepareEmbedded, prepareJavadocStub)
        doLast {
            rootNotices.forEach { check(it.asFile.isFile) { "A required project notice is missing" } }
            if (isNative) {
                val report = nativeNotices.get().file(
                    "META-INF/nativecmpkit/native-dependencies/$moduleName/licenses-report.json"
                ).asFile
                check(report.isFile) {
                    "Collect checksum-verified native crate license materials before staging/publication; see tests/consumer/collect_native_licenses.py."
                }
                val data = JsonSlurper().parse(report) as Map<*, *>
                check(data["module"] == moduleName && data["complete_material_collection"] == true &&
                    (data["gaps"] as? List<*>)?.isEmpty() == true) {
                    "Native license materials are incomplete or belong to a different module; no publication permitted."
                }
                fun sha256(relative: String): String = MessageDigest.getInstance("SHA-256")
                    .digest(layout.projectDirectory.file(relative).asFile.readBytes())
                    .joinToString("") { "%02x".format(it) }
                check(data["cargo_toml_sha256"] == sha256("native/Cargo.toml") &&
                    data["cargo_lock_sha256"] == sha256("native/Cargo.lock")) {
                    "Native notice materials were collected for different manifest/lock inputs."
                }
            }
        }
    }
    tasks.withType<PublishToMavenRepository>().configureEach {
        dependsOn(verifyNotices)
        if (isNative && name.startsWith("publishDesktopPublication")) dependsOn("verifyNativeResources")
    }
}

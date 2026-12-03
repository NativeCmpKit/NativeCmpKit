import org.gradle.accessors.dm.LibrariesForLibs
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.kotlin.dsl.the
import java.io.File
import java.net.URI
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.HexFormat

private const val officialJavaFxGroup = "org.openjfx"
private const val fallbackJavaFxGroup = "io.github.apdelrahman1911.nativecmpkit.openjfx"
private const val fallbackJavaFxVersion = "21.0.13.1-nativecmpkit.1"
private const val fallbackRepositoryProperty = "nativecmpkitJavaFxFallbackRepository"
private val javaFxModules = listOf("base", "graphics", "controls", "media", "web", "swing").map { "javafx-$it" }

/**
 * Selects a complete desktop distribution for a source build or application.
 * Published libraries use these producer-host coordinates as compileOnly.
 */
fun Project.javaFxDependencies(): List<String> {
    val os = System.getProperty("os.name").lowercase()
    val arch = System.getProperty("os.arch").lowercase()
    val x64 = arch in setOf("amd64", "x86_64")
    val arm64 = arch in setOf("aarch64", "arm64")
    val classifier = when {
        os.contains("linux") && x64 -> "linux"
        os.contains("linux") && arm64 -> "linux-aarch64"
        os.contains("mac") && x64 -> "mac"
        os.contains("mac") && arm64 -> "mac-aarch64"
        os.contains("windows") && x64 -> "win"
        else -> error("JavaFX desktop runtime is not supported on $os/$arch. " +
            "Supported: Linux x64/arm64, macOS x64/arm64, Windows x64; no classifier fallback.")
    }
    val fallback = providers.gradleProperty(fallbackRepositoryProperty).orNull
    if (fallback == null) {
        val version = the<LibrariesForLibs>().versions.javafx.get()
        return javaFxModules.map { "$officialJavaFxGroup:$it:$version:$classifier" }
    }

    check(!providers.gradleProperty("nativecmpkitJavaFxCandidateRoot").isPresent) {
        "Choose either the OpenJFX Maven fallback or the historical one-JAR runtime probe."
    }
    // Preserve the input path components until symlink validation has checked them.
    val repository = if (fallback.startsWith("file:")) Path.of(URI(fallback))
        else rootProject.projectDir.toPath().resolve(fallback)
    val verified = providers.of(VerifyJavaFxFallback::class.java) {
        parameters.repository.set(repository.toString())
        parameters.pins.fileValue(rootProject.file("tests/dependency/javafx-http2-cancellation/fallback-sha256.tsv"))
        parameters.classifier.set(classifier)
        parameters.buildDirectory.set(rootProject.layout.buildDirectory)
    }
    val snapshot = File(verified.get())

    // Project repositories take precedence over the settings repositories in
    // this build. Keep Google and Maven Central for all regular dependencies.
    repositories.apply {
        exclusiveContent {
            forRepository {
                maven {
                    name = "nativeCmpKitPrivateJavaFx"
                    url = snapshot.toURI()
                    metadataSources {
                        mavenPom()
                        ignoreGradleMetadataRedirection()
                    }
                }
            }
            filter { includeGroup(fallbackJavaFxGroup) }
        }
        google()
        mavenCentral()
    }
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            val coordinate = "${requested.group}:${requested.name}:${requested.version}"
            when (requested.group) {
                officialJavaFxGroup -> throw GradleException(
                    "Remove $coordinate from the JavaFX fallback classpath. " +
                        "Use all six $fallbackJavaFxGroup modules together.",
                )
                fallbackJavaFxGroup -> check(
                    requested.name in javaFxModules && requested.version == fallbackJavaFxVersion,
                ) { "Unexpected JavaFX fallback coordinate: $coordinate" }
                else -> Unit
            }
        }
    }
    return javaFxModules.map { "$fallbackJavaFxGroup:$it:$fallbackJavaFxVersion:$classifier" }
}

/** A tracked configuration input so a reused configuration also rechecks the local repository. */
abstract class VerifyJavaFxFallback : ValueSource<String, VerifyJavaFxFallback.Parameters> {
    interface Parameters : ValueSourceParameters {
        val repository: Property<String>
        val pins: RegularFileProperty
        val classifier: Property<String>
        val buildDirectory: DirectoryProperty
    }

    override fun obtain(): String {
        val root = Path.of(parameters.repository.get()).toAbsolutePath()
        for (ancestor in generateSequence(root) { it.parent }) {
            check(!Files.isSymbolicLink(ancestor)) { "Linked JavaFX fallback repository path: $ancestor" }
        }
        check(Files.isDirectory(root)) { "JavaFX fallback repository is missing: $root" }
        val canonicalRoot = root.toRealPath()
        val buildDirectory = parameters.buildDirectory.get().asFile.toPath()
        val snapshots = Files.createDirectories(buildDirectory).toRealPath().resolve("javafx-fallback-snapshots")
        check(!snapshots.startsWith(canonicalRoot) && !canonicalRoot.startsWith(snapshots)) {
            "JavaFX fallback repository and verified snapshot directory must be separate"
        }
        Files.walk(canonicalRoot).use { paths ->
            paths.forEach { path ->
                check(!Files.isSymbolicLink(path)) { "Linked JavaFX fallback repository entry: $path" }
            }
        }
        val classifier = parameters.classifier.get()
        val expected = mutableMapOf<String, String>()
        for (line in parameters.pins.get().asFile.readLines()) {
            if (line.startsWith("#")) continue
            val (scope, digest, relative) = line.split('\t').also { check(it.size == 3) }
            if (scope != "all" && scope != classifier) continue
            check(digest.matches(Regex("[a-f0-9]{64}")) &&
                relative.split('/').all { it.matches(Regex("[A-Za-z0-9._+-]+")) && it !in listOf(".", "..") }
            ) { "Invalid JavaFX fallback SHA-256 pin: $relative" }
            check(expected.put(relative, digest) == null) { "Duplicate JavaFX fallback pin: $relative" }
        }

        for (module in javaFxModules) {
            val directory = "${fallbackJavaFxGroup.replace('.', '/')}/$module/$fallbackJavaFxVersion"
            val basename = "$module-$fallbackJavaFxVersion"
            val names = setOf("$basename.pom", "$basename.jar", "$basename-$classifier.jar")
            val legal = "legal/${module.replace('-', '.')}"
            val notices = setOf("LICENSE", "ADDITIONAL_LICENSE_INFO", "ASSEMBLY_EXCEPTION", "NOTICE.md")
            check(names.all { "$directory/$it" in expected } && notices.all { "$legal/$it" in expected }) {
                "Incomplete JavaFX fallback pins for $module ($classifier)"
            }
            val actual = canonicalRoot.resolve(directory).toFile().list()?.toSet()
            check(actual == names) { "Incomplete or unexpected JavaFX fallback artifacts: $directory ($classifier)" }
        }
        val pinsKey = expected.toSortedMap().entries.joinToString("\n") { (path, digest) -> "$digest\t$path" }
        val id = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pinsKey.toByteArray()))
        Files.createDirectories(snapshots)
        check(Files.isDirectory(snapshots, NOFOLLOW_LINKS)) { "Linked JavaFX snapshot directory: $snapshots" }
        val snapshot = snapshots.resolve("$classifier-$id")
        val staging = Files.createTempDirectory(snapshots, ".copy-")
        try {
            for ((relative, digest) in expected) {
                val source = canonicalRoot.resolve(relative)
                check(Files.isRegularFile(source, NOFOLLOW_LINKS) && source.toRealPath() == source) {
                    "Missing or linked JavaFX fallback file: $relative"
                }
                val copy = staging.resolve(relative)
                Files.createDirectories(copy.parent)
                val sha256 = MessageDigest.getInstance("SHA-256")
                DigestInputStream(Files.newInputStream(source, NOFOLLOW_LINKS), sha256).use { input ->
                    Files.newOutputStream(copy).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
                check(HexFormat.of().formatHex(sha256.digest()) == digest) {
                    "JavaFX fallback SHA-256 mismatch: $relative"
                }
                check(copy.toFile().setReadOnly()) { "Cannot seal JavaFX fallback file: $relative" }
            }
            // Keep the same Maven URL for the same pins across Gradle projects and builds.
            // Publish only the complete snapshot, with owner-only traversal on POSIX.
            if (!Files.exists(snapshot, NOFOLLOW_LINKS)) {
                setDirectoryPermissions(staging, "r-x------")
                try {
                    Files.move(staging, snapshot, ATOMIC_MOVE)
                    return snapshot.toString()
                } catch (error: FileSystemException) {
                    if (!Files.exists(snapshot, NOFOLLOW_LINKS)) throw error
                    // Another Gradle process published this pin set first.
                }
            }
            verifyExistingSnapshot(snapshot, staging, expected.keys)
            return snapshot.toString()
        } finally {
            if (Files.exists(staging, NOFOLLOW_LINKS)) {
                setDirectoryPermissions(staging, "rwx------")
                Files.walk(staging).use { paths ->
                    paths.filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }.forEach { it.toFile().setWritable(true) }
                }
                check(staging.toFile().deleteRecursively()) { "Cannot delete staged JavaFX fallback: $staging" }
            }
        }
    }

    private fun setDirectoryPermissions(root: Path, mode: String) {
        if (Files.getFileAttributeView(root, PosixFileAttributeView::class.java) == null) return
        val permissions = PosixFilePermissions.fromString(mode)
        Files.walk(root).use { paths ->
            paths.filter { Files.isDirectory(it, NOFOLLOW_LINKS) }
                .forEach { Files.setPosixFilePermissions(it, permissions) }
        }
    }

    private fun verifyExistingSnapshot(snapshot: Path, staging: Path, expected: Set<String>) {
        check(Files.isDirectory(snapshot, NOFOLLOW_LINKS)) { "Invalid JavaFX fallback snapshot: $snapshot" }
        Files.walk(snapshot).use { paths ->
            val files = paths.filter { !Files.isDirectory(it, NOFOLLOW_LINKS) }.toList()
            val expectedFiles = expected.map { snapshot.resolve(it) }.toSet()
            check(files.toSet() == expectedFiles) { "Unexpected JavaFX fallback snapshot contents: $snapshot" }
            for (file in files) {
                val relative = snapshot.relativize(file)
                check(Files.isRegularFile(file, NOFOLLOW_LINKS) && Files.mismatch(file, staging.resolve(relative)) == -1L) {
                    "JavaFX fallback snapshot SHA-256 mismatch or linked file: $relative"
                }
            }
        }
    }
}

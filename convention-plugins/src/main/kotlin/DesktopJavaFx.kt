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
import java.net.HttpURLConnection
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
internal const val supportedJavaFxDistribution = "adopted"
private const val repositoryUrlProperty = "nativecmpkitJavaFxRepositoryUrl"
private const val distributionProperty = "nativecmpkitJavaFxDistribution"
private val javaFxClassifiers = setOf("linux", "linux-aarch64", "mac", "mac-aarch64", "win")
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
    val remote = providers.gradleProperty(repositoryUrlProperty).orNull
    val distribution = selectJavaFxDistribution(providers.gradleProperty(distributionProperty).orNull, fallback, remote)
    if (distribution == "stock-prepublication") {
        logger.warn("NativeCmpKit: stock-prepublication OpenJFX is development compatibility only; " +
            "the supported distribution is $fallbackJavaFxGroup:$fallbackJavaFxVersion. " +
            "Select -P$distributionProperty=adopted with a staged repository until release.")
        val version = the<LibrariesForLibs>().versions.javafx.get()
        return javaFxModules.map { "$officialJavaFxGroup:$it:$version:$classifier" }
    }

    check(!providers.gradleProperty("nativecmpkitJavaFxCandidateRoot").isPresent) {
        "Choose either the OpenJFX Maven fallback or the historical one-JAR runtime probe."
    }
    // Preserve the input path components until symlink validation has checked them.
    val repository = when {
        remote != null -> checkedJavaFxRepositoryUrl(remote).toString()
        fallback == null -> "https://repo.maven.apache.org/maven2/"
        fallback.startsWith("file:") -> Path.of(URI(fallback)).toString()
        else -> rootProject.projectDir.toPath().resolve(fallback).toString()
    }
    val verified = providers.of(VerifyJavaFxFallback::class.java) {
        parameters.repository.set(repository)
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
                    name = "nativeCmpKitAdoptedJavaFx"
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
    rejectStockJavaFx()
    return javaFxModules.map { "$fallbackJavaFxGroup:$it:$fallbackJavaFxVersion:$classifier" }
}

internal fun Project.rejectStockJavaFx() {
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
}

/** No network probing or silent downgrade: absent staging keeps historical offline builds usable. */
internal fun selectJavaFxDistribution(mode: String?, local: String?, remote: String?): String {
    check(local == null || remote == null) { "Choose one JavaFX repository, local or HTTPS" }
    val selected = mode ?: if (local != null || remote != null) supportedJavaFxDistribution else "stock-prepublication"
    check(selected in setOf(supportedJavaFxDistribution, "stock-prepublication")) { "Unknown JavaFX distribution: $selected" }
    check(selected != "stock-prepublication" || (local == null && remote == null)) {
        "stock-prepublication cannot be combined with an adopted repository"
    }
    return selected
}

internal fun checkedJavaFxRepositoryUrl(value: String): URI {
    val uri = URI(value)
    check(uri.scheme == "https" && uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null) {
        "JavaFX repository URL must be HTTPS without credentials, query or fragment"
    }
    return URI(value.trimEnd('/') + "/")
}

/** A tracked configuration input; pinned copies are rechecked on configuration-cache reuse. */
abstract class VerifyJavaFxFallback : ValueSource<String, VerifyJavaFxFallback.Parameters> {
    interface Parameters : ValueSourceParameters {
        val repository: Property<String>
        val pins: RegularFileProperty
        val classifier: Property<String>
        val buildDirectory: DirectoryProperty
    }

    override fun obtain(): String {
        val classifier = parameters.classifier.get()
        val expected = mutableMapOf<String, String>()
        for (line in parameters.pins.get().asFile.readLines()) {
            if (line.startsWith("#")) continue
            val (scope, digest, relative) = line.split('\t').also { check(it.size == 3) }
            check(scope in javaFxClassifiers + "all") { "Unknown JavaFX pin scope" }
            check(digest.matches(Regex("[a-f0-9]{64}")) &&
                relative.split('/').all { it.matches(Regex("[A-Za-z0-9._+-]+")) && it !in listOf(".", "..") }
            ) { "Invalid JavaFX fallback SHA-256 pin: $relative" }
            if (scope != "all" && scope != classifier) continue
            check(expected.put(relative, digest) == null) { "Duplicate JavaFX fallback pin: $relative" }
        }

        check(classifier in javaFxClassifiers) { "Unsupported JavaFX classifier" }
        for (module in javaFxModules) {
            val directory = "${fallbackJavaFxGroup.replace('.', '/')}/$module/$fallbackJavaFxVersion"
            val basename = "$module-$fallbackJavaFxVersion"
            val required = listOf("$directory/$basename.pom", "$directory/$basename.jar", "$directory/$basename-$classifier.jar", "$directory/$basename-notices.zip") +
                listOf("LICENSE", "ADDITIONAL_LICENSE_INFO", "ASSEMBLY_EXCEPTION", "NOTICE.md").map { "legal/${module.replace('-', '.')}/$it" }
            check(expected.keys.containsAll(required)) { "Incomplete JavaFX fallback pins for $module ($classifier)" }
        }
        val pinsKey = expected.toSortedMap().entries.joinToString("\n") { (path, digest) -> "$digest\t$path" }
        val id = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pinsKey.toByteArray()))
        val input = parameters.repository.get()
        if (input.startsWith("https:")) {
            return remoteSnapshot(checkedJavaFxRepositoryUrl(input), classifier, id, expected)
        }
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
        val allHosts = parameters.pins.get().asFile.readLines().filter { !it.startsWith("#") }.any {
            val (scope, _, relative) = it.split('\t')
            scope != "all" && scope != classifier && Files.exists(canonicalRoot.resolve(relative), NOFOLLOW_LINKS)
        }
        for (module in javaFxModules) {
            val directory = "${fallbackJavaFxGroup.replace('.', '/')}/$module/$fallbackJavaFxVersion"
            val basename = "$module-$fallbackJavaFxVersion"
            val names = setOf("$basename.pom", "$basename.jar", "$basename-$classifier.jar", "$basename-notices.zip")
            val legal = "legal/${module.replace('-', '.')}"
            val notices = setOf("LICENSE", "ADDITIONAL_LICENSE_INFO", "ASSEMBLY_EXCEPTION", "NOTICE.md")
            check(names.all { "$directory/$it" in expected } && notices.all { "$legal/$it" in expected }) {
                "Incomplete JavaFX fallback pins for $module ($classifier)"
            }
            val actual = canonicalRoot.resolve(directory).toFile().list()?.toSet().orEmpty()
            val full = (names - "$basename-$classifier.jar") + javaFxClassifiers.map { "$basename-$it.jar" }
            check(actual == if (allHosts) full else names) { "Incomplete or unexpected JavaFX fallback artifacts: $directory ($classifier)" }
        }
        // A combined repository must verify every host, even when consuming only one.
        for (line in parameters.pins.get().asFile.readLines().filter { !it.startsWith("#") }) {
            val (scope, digest, relative) = line.split('\t')
            if (allHosts && scope != "all" && scope != classifier) {
                checkDigest(canonicalRoot.resolve(relative), digest)
            }
        }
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

    private fun checkDigest(file: Path, expected: String) {
        check(Files.isRegularFile(file, NOFOLLOW_LINKS) && file.toRealPath() == file) { "Missing or linked JavaFX file: $file" }
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(Files.newInputStream(file, NOFOLLOW_LINKS), digest).use { it.transferTo(java.io.OutputStream.nullOutputStream()) }
        check(HexFormat.of().formatHex(digest.digest()) == expected) { "JavaFX fallback SHA-256 mismatch: $file" }
    }

    private fun remoteSnapshot(base: URI, classifier: String, id: String, expected: Map<String, String>): String {
        val snapshots = parameters.buildDirectory.get().asFile.toPath().toAbsolutePath().resolve("javafx-fallback-snapshots")
        Files.createDirectories(snapshots)
        check(snapshots.toRealPath() == snapshots) { "Linked JavaFX snapshots path" }
        val snapshot = snapshots.resolve("$classifier-$id")
        if (Files.exists(snapshot, NOFOLLOW_LINKS)) {
            Files.walk(snapshot).use { paths ->
                check(paths.filter { !Files.isDirectory(it, NOFOLLOW_LINKS) }.toList().toSet() ==
                    expected.keys.map { snapshot.resolve(it) }.toSet()) { "Unexpected JavaFX snapshot contents" }
            }
            expected.forEach { (relative, digest) -> checkDigest(snapshot.resolve(relative), digest) }
            return snapshot.toString()
        }
        val download = Files.createTempDirectory(snapshots, ".download-")
        try {
            for ((relative, digest) in expected) {
                val destination = download.resolve(relative)
                Files.createDirectories(destination.parent)
                val module = relative.takeIf { it.startsWith("legal/javafx.") }?.split('/')?.get(1)?.replace('.', '-')
                val attachment = module?.let { "${fallbackJavaFxGroup.replace('.', '/')}/$it/$fallbackJavaFxVersion/$it-$fallbackJavaFxVersion-notices.zip" }
                if (attachment != null && attachment in expected) {
                    val archive = download.resolve(attachment)
                    if (!Files.exists(archive)) {
                        Files.createDirectories(archive.parent)
                        downloadFile(base, attachment, archive)
                        checkDigest(archive, expected.getValue(attachment))
                    }
                    java.util.zip.ZipFile(archive.toFile()).use { zip ->
                        val entry = zip.getEntry(relative.substringAfterLast('/'))
                        check(entry != null && entry.size in 0..8L * 1024 * 1024) { "Missing or oversized JavaFX notice: $relative" }
                        zip.getInputStream(entry).use { source ->
                            val data = source.readNBytes(8 * 1024 * 1024 + 1)
                            check(data.size <= 8 * 1024 * 1024) { "Oversized JavaFX notice" }
                            Files.write(destination, data)
                        }
                    }
                } else if (!Files.exists(destination)) {
                    downloadFile(base, relative, destination)
                }
                checkDigest(destination, digest)
                check(destination.toFile().setReadOnly()) { "Cannot seal JavaFX file" }
            }
            setDirectoryPermissions(download, "r-x------")
            try {
                Files.move(download, snapshot, ATOMIC_MOVE)
            } catch (error: FileSystemException) {
                if (!Files.exists(snapshot, NOFOLLOW_LINKS)) throw error
                verifyExistingSnapshot(snapshot, download, expected.keys)
            }
            return snapshot.toString()
        } finally {
            if (Files.exists(download, NOFOLLOW_LINKS)) {
                setDirectoryPermissions(download, "rwx------")
                Files.walk(download).use { paths -> paths.filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }.forEach { it.toFile().setWritable(true) } }
                check(download.toFile().deleteRecursively())
            }
        }
    }

    private fun downloadFile(base: URI, relative: String, destination: Path) {
        // No redirects (including HTTPS-to-HTTP), credentials or unbounded reads.
        val connection = base.resolve(relative).toURL().openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 30_000
        connection.readTimeout = 60_000
        try {
            check(connection.responseCode == 200) { "Adopted JavaFX unavailable: ${base.resolve(relative)} (${connection.responseCode}); no stock downgrade" }
            connection.inputStream.use { input ->
                Files.newOutputStream(destination).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val size = input.read(buffer)
                        if (size < 0) break
                        total += size
                        check(total <= 256L * 1024 * 1024) { "Oversized JavaFX artifact: $relative" }
                        output.write(buffer, 0, size)
                    }
                }
            }
        } finally {
            connection.disconnect()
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

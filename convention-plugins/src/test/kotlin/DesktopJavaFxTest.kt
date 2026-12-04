import org.gradle.testfixtures.ProjectBuilder
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.security.KeyStore
import java.net.InetSocketAddress
import javax.net.ssl.*
import com.sun.net.httpserver.HttpsServer
import com.sun.net.httpserver.HttpsConfigurator

/** Synthetic bytes test resolver/integrity policy; these are not JavaFX native tests. */
class DesktopJavaFxTest {
    private val modules = listOf("base", "graphics", "controls", "media", "web", "swing")
    private val group = "io.github.apdelrahman1911.nativecmpkit.openjfx"
    private val version = "21.0.13.1-nativecmpkit.1"
    private fun jar(module: String) = "${group.replace('.', '/')}/javafx-$module/$version/javafx-$module-$version-linux.jar"
    private fun fixture(root: Path): Path {
        val repo = Files.createDirectories(root.resolve("repository"))
        val rows = mutableListOf<String>()
        for (module in modules) {
            val classified = jar(module)
            val files = listOf(classified, classified.replace("-linux.jar", ".pom"), classified.replace("-linux.jar", ".jar")) +
                listOf("LICENSE", "ADDITIONAL_LICENSE_INFO", "ASSEMBLY_EXCEPTION", "NOTICE.md").map { "legal/javafx.$module/$it" }
            for (name in files) {
                val data = if (name.endsWith(".pom")) """<project><modelVersion>4.0.0</modelVersion><groupId>$group</groupId><artifactId>javafx-$module</artifactId><version>$version</version></project>""".toByteArray()
                    else name.toByteArray()
                Files.createDirectories(repo.resolve(name).parent)
                Files.write(repo.resolve(name), data)
                val digest = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
                rows += "${if (name.endsWith("-linux.jar")) "linux" else "all"}\t$digest\t$name"
            }
            val notices = classified.replace("-linux.jar", "-notices.zip")
            val bytes = java.io.ByteArrayOutputStream()
            java.util.zip.ZipOutputStream(bytes).use { zip ->
                for (name in listOf("LICENSE", "ADDITIONAL_LICENSE_INFO", "ASSEMBLY_EXCEPTION", "NOTICE.md")) {
                    zip.putNextEntry(java.util.zip.ZipEntry(name))
                    zip.write(Files.readAllBytes(repo.resolve("legal/javafx.$module/$name")))
                    zip.closeEntry()
                }
            }
            Files.write(repo.resolve(notices), bytes.toByteArray())
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()).joinToString("") { "%02x".format(it) }
            rows += "all\t$digest\t$notices"
        }
        Files.writeString(root.resolve("pins.tsv"), rows.joinToString("\n"))
        return repo
    }
    private fun verify(root: Path, repository: String): String {
        val project = ProjectBuilder.builder().withProjectDir(Files.createDirectories(root.resolve("project")).toFile()).build()
        return project.providers.of(VerifyJavaFxFallback::class.java) {
            parameters.repository.set(repository)
            parameters.classifier.set("linux")
            parameters.pins.fileValue(root.resolve("pins.tsv").toFile())
            parameters.buildDirectory.set(project.layout.buildDirectory)
        }.get()
    }
    @Test fun explicitSelectionKeepsOfflineDevelopmentAndNeverDowngradesAdopted() {
        assertEquals("adopted", supportedJavaFxDistribution)
        assertEquals("stock-prepublication", selectJavaFxDistribution(null, null, null))
        assertEquals("adopted", selectJavaFxDistribution(null, "stage", null))
        assertEquals("adopted", selectJavaFxDistribution(null, null, "https://example.com/repo"))
        assertEquals("adopted", selectJavaFxDistribution("adopted", null, null))
        assertThrows(IllegalStateException::class.java) { selectJavaFxDistribution("stock-prepublication", "stage", null) }
        assertThrows(IllegalStateException::class.java) { selectJavaFxDistribution("auto", null, null) }
        assertThrows(IllegalStateException::class.java) { selectJavaFxDistribution(null, "stage", "https://example.com") }
    }
    @Test fun repositoryUrlsMustUseHttpsAndNoEmbeddedCredentials() {
        assertEquals("https://example.com/maven/", checkedJavaFxRepositoryUrl("https://example.com/maven").toString())
        for (url in listOf("http://example.com", "file:/tmp/repo", "https://u:p@example.com", "https://example.com/?x=1", "https://example.com/#x")) {
            assertThrows(IllegalStateException::class.java) { checkedJavaFxRepositoryUrl(url) }
        }
    }
    @Test fun fileRepositoryResolvesSixModulesRejectsStockAndTampering() {
        val root = Files.createTempDirectory("javafx-file-test-").toRealPath()
        try {
            val repo = fixture(root)
            val snapshot = verify(root, repo.toString())
            val project = ProjectBuilder.builder().withProjectDir(root.resolve("project").toFile()).build()
            project.repositories.maven { url = Path.of(snapshot).toUri() }
            project.rejectStockJavaFx()
            val config = project.configurations.create("fx")
            modules.forEach { project.dependencies.add(config.name, "$group:javafx-$it:$version:linux") }
            assertEquals(6, config.resolve().size)
            val stock = project.configurations.create("stock")
            project.dependencies.add(stock.name, "org.openjfx:javafx-web:21.0.13:linux")
            assertThrows(Exception::class.java) { stock.resolve() }
            Files.writeString(repo.resolve("legal/javafx.web/NOTICE.md"), "tampered")
            assertThrows(Exception::class.java) { verify(root, repo.toString()) }
        } finally { root.toFile().walkBottomUp().forEach { it.setWritable(true); it.delete() } }
    }
    @Test fun combinedRepositoryChecksOtherHostsAndRequiresEveryModule() {
        val root = Files.createTempDirectory("javafx-five-host-test-").toRealPath()
        try {
            val repo = fixture(root)
            val rows = Files.readString(root.resolve("pins.tsv"))
            val additions = mutableListOf<String>()
            for (host in listOf("linux-aarch64", "mac", "mac-aarch64", "win")) {
                for (module in modules) {
                    val name = jar(module).replace("-linux.jar", "-$host.jar")
                    val data = "$host/$module fixture".toByteArray()
                    Files.write(repo.resolve(name), data)
                    val digest = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
                    additions += "$host\t$digest\t$name"
                }
            }
            Files.writeString(root.resolve("pins.tsv"), rows + "\n" + additions.joinToString("\n"))
            verify(root, repo.toString())
            val windows = repo.resolve(jar("web").replace("-linux.jar", "-win.jar"))
            val original = Files.readAllBytes(windows)
            Files.writeString(windows, "tamper")
            assertThrows(Exception::class.java) { verify(root, repo.toString()) }
            Files.write(windows, original)
            Files.delete(repo.resolve(jar("base").replace("-linux.jar", "-mac.jar")))
            assertThrows(Exception::class.java) { verify(root, repo.toString()) }
        } finally { root.toFile().walkBottomUp().forEach { it.setWritable(true); it.delete() } }
    }
    @Test fun httpsDownloadUsesTlsPinsAndRejectsChangedBytes() {
        val root = Files.createTempDirectory("javafx-https-test-").toRealPath()
        val original = HttpsURLConnection.getDefaultSSLSocketFactory()
        var server: HttpsServer? = null
        try {
            val repo = fixture(root)
            val key = root.resolve("server.p12")
            val keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString()
            val process = ProcessBuilder(keytool, "-genkeypair", "-alias", "server", "-keyalg", "RSA", "-storetype", "PKCS12",
                "-keystore", key.toString(), "-storepass", "fixture-only", "-dname", "CN=localhost", "-ext", "SAN=dns:localhost", "-validity", "1").redirectErrorStream(true).start()
            process.inputStream.readAllBytes()
            check(process.waitFor() == 0)
            val store = KeyStore.getInstance("PKCS12").apply { Files.newInputStream(key).use { load(it, "fixture-only".toCharArray()) } }
            val km = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, "fixture-only".toCharArray()) }
            val tm = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
            val ssl = SSLContext.getInstance("TLS").apply { init(km.keyManagers, tm.trustManagers, null) }
            HttpsURLConnection.setDefaultSSLSocketFactory(ssl.socketFactory)
            server = HttpsServer.create(InetSocketAddress("localhost", 0), 0).apply {
                httpsConfigurator = HttpsConfigurator(ssl)
                createContext("/") { exchange ->
                    val data = Files.readAllBytes(repo.resolve(exchange.requestURI.path.removePrefix("/")))
                    exchange.sendResponseHeaders(200, data.size.toLong())
                    exchange.responseBody.use { it.write(data) }
                }
                start()
            }
            val url = "https://localhost:${server.address.port}/"
            val snapshot = verify(root, url)
            assertTrue(Files.isRegularFile(Path.of(snapshot).resolve(jar("web"))))
            // Reused cache is also checked against pins; no stale success is trusted.
            Path.of(snapshot).resolve(jar("web")).toFile().setWritable(true)
            Files.writeString(Path.of(snapshot).resolve(jar("web")), "tamper")
            assertThrows(Exception::class.java) { verify(root, url) }
            // A fresh consumer rejects altered bytes served over valid TLS too.
            val fresh = Files.createDirectories(root.resolve("fresh"))
            Files.copy(root.resolve("pins.tsv"), fresh.resolve("pins.tsv"))
            Files.writeString(repo.resolve(jar("web")), "tamper")
            assertThrows(Exception::class.java) { verify(fresh, url) }
        } finally {
            server?.stop(0)
            HttpsURLConnection.setDefaultSSLSocketFactory(original)
            root.toFile().walkBottomUp().forEach { it.setWritable(true); it.delete() }
        }
    }
}

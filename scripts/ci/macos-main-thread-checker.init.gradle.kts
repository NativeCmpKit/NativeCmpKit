import org.gradle.api.tasks.testing.Test

// Pass Xcode's Main Thread Checker directly into the forked test worker JVM so
// macOS SIP on /bin/sh (./gradlew) does not strip DYLD_INSERT_LIBRARIES.
allprojects {
    val checker = providers.gradleProperty("nativecmpkitMainThreadChecker").orNull
    if (!checker.isNullOrBlank()) {
        tasks.withType<Test>().configureEach {
            environment("DYLD_INSERT_LIBRARIES", checker)
        }
    }
}

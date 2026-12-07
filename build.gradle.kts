plugins {
    id("com.android.application") version "8.13.0" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}

// Windows JVM test workers & aapt2 can hit edge cases on non-ASCII paths.
// Passing -PlifeBuildRoot=<ascii_path> redirects build outputs cleanly without moving source.
allprojects {
    val buildRoot = providers.gradleProperty("lifeBuildRoot").orNull
    if (!buildRoot.isNullOrBlank()) {
        layout.buildDirectory.set(file("$buildRoot/${project.name}"))
    }
}

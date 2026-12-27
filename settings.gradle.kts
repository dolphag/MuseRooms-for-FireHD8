pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io") {
            content { includeGroup("com.github.muserooms.muse-gadget-android") }
        }
    }
}

rootProject.name = "muse-rooms"

// The Muse gadget SDK comes from JitPack (version in gradle/libs.versions.toml).
// To build against a local checkout instead, for example while changing the SDK, put
//   museGadgetSdkDir=../muse-gadget-android
// in local.properties, or pass -PmuseGadgetSdkDir=<path>. See docs/ja/sdk.md.
val localProperties = java.util.Properties().apply {
    file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
val museGadgetSdkDir = (providers.gradleProperty("museGadgetSdkDir").orNull
    ?: localProperties.getProperty("museGadgetSdkDir"))?.takeIf { it.isNotBlank() }?.let { file(it) }
if (museGadgetSdkDir != null) {
    require(museGadgetSdkDir.resolve("settings.gradle.kts").isFile) {
        "museGadgetSdkDir=$museGadgetSdkDir is not a muse-gadget-android checkout"
    }
    logger.lifecycle("Using the Muse gadget SDK from $museGadgetSdkDir")
    includeBuild(museGadgetSdkDir) {
        dependencySubstitution {
            listOf("core", "media-rtc", "wakeword").forEach {
                substitute(module("com.github.muserooms.muse-gadget-android:$it")).using(project(":$it"))
            }
        }
    }
}
include(":app")

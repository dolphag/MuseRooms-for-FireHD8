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
            content { includeGroup("com.github.ttsuru.muse-gadget-android") }
        }
    }
}

rootProject.name = "echo-muse"

// The Muse gadget SDK is the ttsuru/muse-gadget-android fork (branch echo-muse), checked out as a git
// submodule; see docs/sdk.md. Its modules replace the JitPack artifacts of the same coordinates.
includeBuild("sdk/muse-gadget-android") {
    dependencySubstitution {
        listOf("core", "media-rtc", "wakeword").forEach {
            substitute(module("com.github.ttsuru.muse-gadget-android:$it")).using(project(":$it"))
        }
    }
}
include(":app")

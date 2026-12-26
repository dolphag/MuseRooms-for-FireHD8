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
            content { includeGroup("com.github.nuitsjp.muse-gadget-android") }
        }
    }
}

rootProject.name = "echo-muse"

// The Muse gadget SDK is vendored from nuitsjp/muse-gadget-android v0.2.0 with a small patch
// (see sdk/muse-gadget-android/VENDORED.md); its modules replace the JitPack artifacts.
includeBuild("sdk/muse-gadget-android") {
    dependencySubstitution {
        listOf("core", "media-rtc", "wakeword").forEach {
            substitute(module("com.github.nuitsjp.muse-gadget-android:$it")).using(project(":$it"))
        }
    }
}
include(":app")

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

// The Muse gadget SDK comes from the ttsuru/muse-gadget-android fork (branch echo-muse, v0.2.0
// plus a few patches) as a git submodule; see docs/sdk.md. Its modules replace the JitPack artifacts.
includeBuild("sdk/muse-gadget-android") {
    dependencySubstitution {
        listOf("core", "media-rtc", "wakeword").forEach {
            substitute(module("com.github.nuitsjp.muse-gadget-android:$it")).using(project(":$it"))
        }
    }
}
include(":app")

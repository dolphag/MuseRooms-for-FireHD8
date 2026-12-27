plugins {
    alias(libs.plugins.android.application)
}

val museGadgetSdkVersion = libs.versions.museGadget.get()
// The day of the commit this build is made from (shown beside the version in the settings).
val commitDate: String = runCatching {
    providers.exec { commandLine("git", "log", "-1", "--format=%cs") }.standardOutput.asText.get().trim()
}.getOrDefault("").takeIf { Regex("\\d{4}-\\d{2}-\\d{2}").matches(it) } ?: ""

android {
    namespace = "io.github.ttsuru.echomuse"
    compileSdk = 35

    defaultConfig {
        // The installed app keeps its original ID so updates keep its data and device-owner status.
        applicationId = "jp.nuits.echomuse"
        minSdk = 30
        targetSdk = 34
        versionCode = 3
        versionName = "0.1.2"
        buildConfigField("String", "MUSE_GADGET_SDK_VERSION", "\"$museGadgetSdkVersion\"")
        // Where the app looks for new versions (GitHub Releases).
        buildConfigField("String", "UPDATE_REPOSITORY", "\"ttsuru/echo-muse\"")
        buildConfigField("String", "BUILD_DATE", "\"$commitDate\"")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Release signing comes from the environment (the release workflow sets it from secrets):
    // ECHO_MUSE_KEYSTORE is the keystore's path, ECHO_MUSE_KEY_PASSWORD its password. Without
    // them the release APK is left unsigned.
    val releaseKeystore = System.getenv("ECHO_MUSE_KEYSTORE")?.takeIf { it.isNotBlank() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("ECHO_MUSE_KEY_PASSWORD")
                keyAlias = "echo-muse"
                keyPassword = System.getenv("ECHO_MUSE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.coroutines.core)
    implementation(libs.coroutines.android)
    // Document-start scripts for widget pages (WebRTC is removed before a page runs).
    implementation(libs.androidx.webkit)
    implementation(libs.muse.gadget.mediartc)
    implementation(libs.muse.gadget.wakeword)

    testImplementation(libs.junit)
    testImplementation(libs.json)
}

import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

val museGadgetSdkVersion = libs.versions.museGadget.get()

// An SDK token to build into the app, so the device needs none typed in: museSdkToken in
// local.properties (never committed), -PmuseSdkToken, or MUSE_SDK_TOKEN. Empty by default.
// Anyone with the APK can read it, so do not hand the APK out.
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
val museSdkToken = (providers.gradleProperty("museSdkToken").orNull
    ?: providers.environmentVariable("MUSE_SDK_TOKEN").orNull
    ?: localProperties.getProperty("museSdkToken")).orEmpty().trim()
require(museSdkToken.isEmpty() || Regex("^mgst_[A-Za-z0-9_-]{42}[AEIMQUYcgkosw048]$").matches(museSdkToken)) {
    "museSdkToken is not a 48-character mgst_... SDK token"
}

android {
    namespace = "io.github.ttsuru.echomuse"
    compileSdk = 35

    defaultConfig {
        // The installed app keeps its original ID so updates keep its data and device-owner status.
        applicationId = "jp.nuits.echomuse"
        minSdk = 30
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "MUSE_GADGET_SDK_VERSION", "\"$museGadgetSdkVersion\"")
        buildConfigField("String", "MUSE_SDK_TOKEN", "\"$museSdkToken\"")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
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
    implementation(libs.muse.gadget.mediartc)
    implementation(libs.muse.gadget.wakeword)

    testImplementation(libs.junit)
    testImplementation(libs.json)
}

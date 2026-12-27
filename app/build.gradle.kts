plugins {
    alias(libs.plugins.android.application)
}

val museGadgetSdkVersion = libs.versions.museGadget.get()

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
    // Document-start scripts for widget pages (WebRTC is removed before a page runs).
    implementation(libs.androidx.webkit)
    implementation(libs.muse.gadget.mediartc)
    implementation(libs.muse.gadget.wakeword)

    testImplementation(libs.junit)
    testImplementation(libs.json)
}

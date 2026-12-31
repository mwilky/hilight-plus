import com.github.triplet.gradle.androidpublisher.ReleaseStatus

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.github.triplet.play")
}

android {
    namespace = "com.mwilky.hilight.plus"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.mwilky.hilight.plus"
        minSdk = 37
        targetSdk = 37
        versionCode = 36
        versionName = "1.3.11"

        // Only the Pixel 11 series is supported, and it's arm64 only; skips the other ABIs'
        // copies of Conscrypt's native library.
        ndk { abiFilters += "arm64-v8a" }
    }

    // The upload key, from ~/.gradle/gradle.properties so no secret lives in the repo. Without
    // those properties, release builds stay unsigned.
    val uploadStoreFile = providers.gradleProperty("HILIGHT_STORE_FILE").orNull
    signingConfigs {
        if (uploadStoreFile != null) {
            create("release") {
                storeFile = file(uploadStoreFile)
                storePassword = providers.gradleProperty("HILIGHT_STORE_PASSWORD").get()
                keyAlias = providers.gradleProperty("HILIGHT_KEY_ALIAS").get()
                keyPassword = providers.gradleProperty("HILIGHT_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // Debug build with R8 on, for checking the shrunk app on device without a release signing
        // step. Pick it from Build Variants in Android Studio; plain "debug" stays unminified.
        create("debugMinified") {
            initWith(getByName("debug"))
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            matchingFallbacks += listOf("debug")
        }
    }

    buildFeatures {
        compose = true
        aidl = true
        buildConfig = true
    }

    packaging {
        // BouncyCastle's post-quantum tables and message bundles; the app only uses it to build
        // the Wireless debugging pairing certificate.
        resources.excludes += listOf("org/bouncycastle/pqc/**", "org/bouncycastle/x509/*.properties")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Releases straight to everyone on production, with the notes in src/main/play/release-notes,
// once Play's review passes. The service account key sits beside gradle.properties.
play {
    serviceAccountCredentials.set(file("${gradle.gradleUserHomeDir}/hilight-plus-eb2b55d59b29.json"))
    defaultToAppBundles.set(true)
    track.set("production")
    releaseStatus.set(ReleaseStatus.COMPLETED)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.colorpicker.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.palette)
    implementation(libs.api)
    implementation(libs.provider)
    implementation(libs.billing.ktx)
    implementation(libs.play.review)
    // Pairs with and connects to the phone's own Wireless debugging, to start the daemon without
    // Shizuku. Conscrypt supplies the TLS 1.3 key export the pairing protocol needs.
    implementation(libs.libadb.android)
    implementation(libs.conscrypt.android)
    // Already pulled in by libadb at runtime; declared to build the pairing certificate.
    implementation(libs.bcprov)
    // Play Billing pulls in androidx.fragment 1.1.0 via play-services-base; force a current release.
    implementation(libs.androidx.fragment)
    testImplementation(libs.junit)
    testImplementation(libs.json)
}

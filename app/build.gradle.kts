plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.konnect.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.konnect.app"
        // Chromebooks run Android 11 (ARC R) or Android 13 (ARCVM T); phones up to Android 15+.
        minSdk = 30
        targetSdk = 36
        versionCode = 3
        versionName = "2.0.1"
    }

    // One fixed key for every build so installed copies can update in place (the auto-updater
    // depends on this). The key is NOT in git: put it at signing/konnect.keystore (ignored) or
    // point KONNECT_KEYSTORE at it. Passwords/alias come from KONNECT_KEYSTORE_PASSWORD,
    // KONNECT_KEY_ALIAS and KONNECT_KEY_PASSWORD (defaults match the key that signed Beta 1).
    // Without the key, builds fall back to the local debug key and won't update over releases.
    fun cfg(name: String, default: String) =
        providers.gradleProperty(name).orElse(providers.environmentVariable(name)).getOrElse(default)
    val releaseKey = rootProject.file(cfg("KONNECT_KEYSTORE", "signing/konnect.keystore"))
    signingConfigs {
        if (releaseKey.exists()) create("konnect") {
            storeFile = releaseKey
            storePassword = cfg("KONNECT_KEYSTORE_PASSWORD", "android")
            keyAlias = cfg("KONNECT_KEY_ALIAS", "androiddebugkey")
            keyPassword = cfg("KONNECT_KEY_PASSWORD", "android")
        }
    }
    val konnectSigning = signingConfigs.findByName("konnect") ?: signingConfigs.getByName("debug")

    flavorDimensions += "control"
    productFlavors {
        // Play-Store-friendly build. Android 10+ forbids apps from flipping Wi-Fi/Bluetooth
        // directly when targeting modern SDKs, so remote Wi-Fi/Bluetooth requests open the
        // system quick-settings panel on the other device instead.
        create("standard") {
            dimension = "control"
        }
        // Sideload build that targets an older SDK so WifiManager.setWifiEnabled() and
        // BluetoothAdapter.enable()/disable() still work, letting you truly switch
        // Wi-Fi/Bluetooth off from the other device. Not eligible for the Play Store.
        create("direct") {
            dimension = "control"
            applicationIdSuffix = ".direct"
            versionNameSuffix = "-direct"
            minSdk = 28
            targetSdk = 28
        }
    }

    buildTypes {
        debug {
            signingConfig = konnectSigning
        }
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = konnectSigning
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.systemProperty("roborazzi.test.record", "true"); it.systemProperty("robolectric.conscryptMode", "OFF") }
    }
    lint {
        // The "direct" flavor intentionally targets an old SDK.
        disable += setOf("ExpiredTargetSdkVersion", "OldTargetApi")
    }
}

kotlin {
    compilerOptions {
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "androidx.compose.material3.ExperimentalMaterial3Api",
        )
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.graphics.shapes)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.libadb)
    implementation(libs.bouncycastle.pkix)
    // TLS 1.3 + exportKeyingMaterial for Wireless-debugging pairing (the platform copy is hidden API).
    implementation(libs.conscrypt.android)
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    implementation(libs.work.runtime)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}

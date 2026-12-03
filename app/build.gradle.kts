plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// CI passes the run number so every build has a higher versionCode than the last.
val buildNumber = (findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1

android {
    namespace = "com.netdoc.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.netdoc.app"
        minSdk = 26
        targetSdk = 36
        versionCode = buildNumber
        versionName = "0.$buildNumber"
    }

    // One fixed key for sideloaded test builds, so Android accepts each build as an update of the last.
    // This key is public (it lives in the repo) and is for test builds only. The Play Store build uses
    // Google's own signing and a separate private upload key.
    signingConfigs {
        create("shared") {
            storeFile = file("netdoc-sideload.jks")
            storePassword = "netdoc-sideload"
            keyAlias = "netdoc"
            keyPassword = "netdoc-sideload"
        }
    }

    buildTypes {
        debug { signingConfig = signingConfigs.getByName("shared") }
        release {
            isMinifyEnabled = false
            isDebuggable = false
            // Deliberately no signingConfig: the Play upload key lives outside this repo and is applied on the box.
        }
    }

    // "sideload" can update itself from GitHub; "play" never does (Google Play forbids self-updating apps).
    // "play" is the Wi-Fi Report by Atlas store app and needs its own id: the old com.netdoc.app stays with sideload
    // so existing test installs keep updating.
    flavorDimensions += "dist"
    productFlavors {
        create("sideload") { dimension = "dist" }
        create("play") {
            dimension = "dist"
            applicationId = "ai.atlasoperator.wifireport"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

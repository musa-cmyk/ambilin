plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.musacmyk.ambilin"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.musacmyk.ambilin"
        minSdk = 26 // Android 8.0
        targetSdk = 35
        versionCode = providers.gradleProperty("buildNumber").getOrElse("1").toInt()
        versionName = "1.0." + providers.gradleProperty("buildNumber").getOrElse("0")
    }

    // One APK per processor type keeps each file smaller (Python + FFmpeg are bundled),
    // plus a universal APK that installs on any phone.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    // youtubedl-android runs Python/FFmpeg as files on disk, so native libs must be extracted.
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    // One fixed key (from GitHub Secrets) so every new build installs over the previous one.
    // Without it, builds fall back to a throwaway debug key.
    val keystore = System.getenv("AMBILIN_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (keystore != null) create("ambilin") {
            storeFile = keystore
            storeType = "pkcs12"
            storePassword = System.getenv("AMBILIN_KEY_PASS")
            keyAlias = "ambilin"
            keyPassword = System.getenv("AMBILIN_KEY_PASS")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (keystore != null) signingConfigs.getByName("ambilin") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // yt-dlp + Python + FFmpeg for Android (GPL-3.0).
    val ytdl = "0.18.1"
    implementation("io.github.junkfood02.youtubedl-android:library:$ytdl")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$ytdl")

    // Thumbnails
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")
}

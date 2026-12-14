import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "app.wealthwise"
    // Google Play requires targetSdk 36 (Android 16) for new apps and updates since 31 Aug 2026.
    compileSdk = 36

    defaultConfig {
        applicationId = "app.wealthwise"
        minSdk = 26
        targetSdk = 36
        // Every Play upload needs a higher versionCode. CI passes -PversionCode=<run number>;
        // local builds fall back to 1. Bump versionName by hand for each public release.
        versionCode = providers.gradleProperty("versionCode").orNull?.toInt() ?: 1
        versionName = providers.gradleProperty("versionName").orNull ?: "1.0.0"
    }

    // A fixed debug key, committed on purpose: every build (Android Studio or GitHub Actions)
    // has the same SHA-1, so the Google Cloud OAuth client only has to be registered once.
    // Debug builds only. Release builds use the private upload key below and never this one.
    signingConfigs {
        getByName("debug") {
            storeFile = file("wealthwise-debug.jks")
            storePassword = "android"
            keyAlias = "wealthwise"
            keyPassword = "android"
        }
        // Private upload key for Google Play (see PLAY_STORE.md). Never committed.
        // Read from environment variables (GitHub Actions secrets) or from a git-ignored
        // keystore.properties file next to settings.gradle.kts for local builds.
        create("release") {
            val props = Properties().apply {
                val f = rootProject.file("keystore.properties")
                if (f.exists()) f.inputStream().use { load(it) }
            }
            fun value(env: String, key: String): String? =
                System.getenv(env)?.takeIf { it.isNotBlank() } ?: props.getProperty(key)

            val path = value("WW_UPLOAD_KEYSTORE", "storeFile")
            if (path != null) {
                storeFile = rootProject.file(path)
                storePassword = value("WW_UPLOAD_STORE_PASSWORD", "storePassword")
                keyAlias = value("WW_UPLOAD_KEY_ALIAS", "keyAlias")
                keyPassword = value("WW_UPLOAD_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        release {
            val upload = signingConfigs.getByName("release")
            // Without the upload key the release build is left unsigned (CI checks for this),
            // so it can never fall back to the public debug key.
            signingConfig = if (upload.storeFile != null) upload else null
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.work:work-runtime-ktx:2.10.0")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Google sign-in + Gmail read-only authorization
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
}

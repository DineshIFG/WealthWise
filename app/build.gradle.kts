import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// ---- AdMob -------------------------------------------------------------------------------
// Debug builds ALWAYS use Google's public test IDs, so you can tap ads freely while developing
// without risking your AdMob account (clicking your own real ads = invalid traffic = ban).
// Release builds use the real IDs in admob.properties (repo root). See ADS_PLAN.md.
val admobTestAppId = "ca-app-pub-3940256099942544~3347511713"
val admobTestUnits = mapOf(
    "banner" to "ca-app-pub-3940256099942544/9214589741",
    "native" to "ca-app-pub-3940256099942544/2247696110",
    "interstitial" to "ca-app-pub-3940256099942544/1033173712",
    "app_open" to "ca-app-pub-3940256099942544/9257395921",
    "rewarded" to "ca-app-pub-3940256099942544/5224354917",
)
// BuildConfig field name -> (key in admob.properties = ad unit name in AdMob, ad format)
val admobUnits = linkedMapOf(
    "AD_HOME_BANNER" to ("ww_home_banner" to "banner"),
    "AD_BUDGETS_BANNER" to ("ww_budgets_banner" to "banner"),
    "AD_SUMMARY_BANNER" to ("ww_summary_banner" to "banner"),
    "AD_SPENDING_NATIVE" to ("ww_spending_native" to "native"),
    "AD_BUDGET_SAVED_INTERSTITIAL" to ("ww_budget_saved_interstitial" to "interstitial"),
    "AD_PAYMENT_SAVED_INTERSTITIAL" to ("ww_payment_saved_interstitial" to "interstitial"),
    "AD_SUMMARY_OPEN_INTERSTITIAL" to ("ww_summary_open_interstitial" to "interstitial"),
    "AD_APP_OPEN" to ("ww_app_open" to "app_open"),
    "AD_REWARDED_AD_FREE" to ("ww_rewarded_ad_free" to "rewarded"),
)
val admobProps = Properties().apply {
    val f = rootProject.file("admob.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun admobValue(key: String): String = admobProps.getProperty(key).orEmpty().trim()
val admobRealAppId = admobValue("admob.app_id")
if (admobRealAppId.isNotEmpty()) {
    require(Regex("""ca-app-pub-\d{10,20}~\d{6,12}""").matches(admobRealAppId)) {
        "admob.properties: admob.app_id must look like ca-app-pub-1234567890123456~1234567890 (with ~), got '$admobRealAppId'"
    }
}
admobUnits.values.forEach { (name, _) ->
    val v = admobValue(name)
    require(v.isEmpty() || Regex("""ca-app-pub-\d{10,20}/\d{6,12}""").matches(v)) {
        "admob.properties: $name must be an ad unit ID like ca-app-pub-1234567890123456/1234567890 (with /), got '$v'"
    }
}
fun kotlinString(v: String) = "\"" + v + "\""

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
        debug {
            // Google's test ads only. Never put real IDs here.
            manifestPlaceholders["admobAppId"] = admobTestAppId
            buildConfigField("boolean", "ADS_ENABLED", "true")
            buildConfigField("String", "AD_TEST_DEVICE_IDS", kotlinString(""))
            admobUnits.forEach { (field, unit) -> buildConfigField("String", field, kotlinString(admobTestUnits.getValue(unit.second))) }
        }
        release {
            // Real ads. Without admob.app_id the release build has no ads at all (the SDK still
            // needs a valid-looking App ID in the manifest, so the test one is used but never called).
            val adsOn = admobRealAppId.isNotEmpty()
            if (!adsOn) logger.warn("WealthWise: admob.properties has no admob.app_id, release build will show NO ads.")
            manifestPlaceholders["admobAppId"] = if (adsOn) admobRealAppId else admobTestAppId
            buildConfigField("boolean", "ADS_ENABLED", adsOn.toString())
            buildConfigField("String", "AD_TEST_DEVICE_IDS", kotlinString(admobValue("admob.test_device_ids")))
            // An empty unit turns only that placement off.
            admobUnits.forEach { (field, unit) -> buildConfigField("String", field, kotlinString(if (adsOn) admobValue(unit.first) else "")) }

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
        buildConfig = true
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

    // Ads: Google Mobile Ads SDK + User Messaging Platform (GDPR/EEA, UK, Swiss and US state consent)
    implementation("com.google.android.gms:play-services-ads:25.5.0")
    implementation("com.google.android.ump:user-messaging-platform:4.0.0")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")

    // Google sign-in + Gmail read-only authorization
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
}

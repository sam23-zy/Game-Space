import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing: provided by CI secrets (see README). Falls back to the debug key
// so that every CI build still produces an installable APK.
val ksPath: String? = System.getenv("GS_KEYSTORE_PATH")
val hasReleaseKey = !ksPath.isNullOrBlank() && file(ksPath).exists()

// AdMob (rewarded interstitial for stamina). Defaults are Google's public test IDs:
// set ADMOB_APP_ID / ADMOB_REWARDED_ID (env or -P) with your own IDs before publishing.
fun cfg(name: String, def: String): String =
    (project.findProperty(name) as String?)?.takeIf { it.isNotBlank() } ?: System.getenv(name)?.takeIf { it.isNotBlank() } ?: def
val admobAppId = cfg("ADMOB_APP_ID", "ca-app-pub-3940256099942544~3347511713")
val admobRewardedId = cfg("ADMOB_REWARDED_ID", "ca-app-pub-3940256099942544/5354046379")

android {
    namespace = "com.zy.gamespace"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.zy.gamespace"
        minSdk = 24
        targetSdk = 36
        versionCode = (System.getenv("GS_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("GS_VERSION_NAME") ?: "1.0.0"
        manifestPlaceholders["admobAppId"] = admobAppId
        buildConfigField("String", "ADMOB_REWARDED_ID", "\"$admobRewardedId\"")
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(ksPath!!)
                storePassword = System.getenv("GS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("GS_KEY_ALIAS")
                keyPassword = System.getenv("GS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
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

    packaging {
        // libadb.so is an executable: it must be extracted to nativeLibraryDir to be runnable.
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols += "**/libadb.so"
        }
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/*.version",
                "/META-INF/androidx.*",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json",
                "/kotlin/**",
            )
        }
    }

    dependenciesInfo {
        includeInApk = false
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.08.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Ads: rewarded interstitial (+ consent form for EEA/UK users)
    implementation("com.google.android.gms:play-services-ads:25.5.0")
    implementation("com.google.android.ump:user-messaging-platform:4.0.0")

    // Shizuku
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}

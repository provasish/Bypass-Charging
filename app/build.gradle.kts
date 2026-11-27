plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// CI passes the run number so every build installs as an upgrade.
val ciRun = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()

// Builds from a version tag (v1.0) are named after it; others after the run.
val tagVersion = System.getenv("GITHUB_REF_NAME")
    ?.takeIf { System.getenv("GITHUB_REF_TYPE") == "tag" }
    ?.removePrefix("v")

// Optional stable release key (see README). Without it, release builds are
// signed with the debug key so the APK is still installable.
val keystorePath: String? = System.getenv("SIGNING_KEYSTORE")

android {
    namespace = "com.provasish.bypasscharging"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.provasish.bypasscharging"
        minSdk = 29
        targetSdk = 36
        versionCode = ciRun ?: 1
        versionName = tagVersion ?: if (ciRun != null) "1.0.$ciRun" else "1.0.0"
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                // Keys made with openssl are PKCS12; keytool's default is JKS.
                storeType = if (keystorePath.endsWith(".p12") || keystorePath.endsWith(".pfx")) "pkcs12" else "jks"
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = if (keystorePath != null) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")

    // Backdrop blur for the frosted-glass cards (real blur on Android 12+,
    // tinted scrim fallback on 10-11).
    implementation("dev.chrisbanes.haze:haze:1.7.0")
}

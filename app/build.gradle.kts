import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// local.properties (git-ignored) holds the SDK path and, optionally, where
// the signing key lives on this machine.
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

// Version code = 100 + number of commits, identical for local and CI builds
// of the same commit, so a newer build always installs over an older one.
// (CI checks out full history for this; the +100 keeps it above the old
// run-number based codes.)
val commitCount: Int = runCatching {
    val git = ProcessBuilder("git", "rev-list", "--count", "HEAD")
        .directory(rootDir)
        .redirectErrorStream(true)
        .start()
    git.inputStream.bufferedReader().readText().trim().toInt()
}.getOrDefault(0)

// Builds from a version tag (v1.0) are named after it; others after the run.
val tagVersion = System.getenv("GITHUB_REF_NAME")
    ?.takeIf { System.getenv("GITHUB_REF_TYPE") == "tag" }
    ?.removePrefix("v")

// Stable release key (see README): from environment variables (CI) or from
// local.properties (signing.keystore / signing.passwordFile / signing.alias).
// Without it, builds fall back to the debug key, which can't update a
// release install.
val keystorePath: String? = System.getenv("SIGNING_KEYSTORE") ?: localProps.getProperty("signing.keystore")
val passwordFromFile: String? = localProps.getProperty("signing.passwordFile")
    ?.let { file(it) }
    ?.takeIf { it.exists() }
    ?.readText()
    ?.trim()
val storePasswordValue: String? = System.getenv("SIGNING_STORE_PASSWORD") ?: passwordFromFile
val keyPasswordValue: String? = System.getenv("SIGNING_KEY_PASSWORD") ?: passwordFromFile
val keyAliasValue: String = System.getenv("SIGNING_KEY_ALIAS") ?: localProps.getProperty("signing.alias") ?: "bypass"

android {
    namespace = "com.provasish.bypasscharging"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.provasish.bypasscharging"
        minSdk = 29
        targetSdk = 36
        versionCode = 100 + commitCount
        versionName = tagVersion ?: "1.0.$commitCount"
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                // Keys made with openssl are PKCS12; keytool's default is JKS.
                storeType = if (keystorePath.endsWith(".p12") || keystorePath.endsWith(".pfx")) "pkcs12" else "jks"
                storePassword = storePasswordValue
                keyAlias = keyAliasValue
                keyPassword = keyPasswordValue
            }
        }
    }

    buildTypes {
        // Android Studio's Run button builds debug: sign it with the same key
        // so it can install over (and be updated by) the GitHub releases.
        debug {
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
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

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.uniscan.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.uniscan.app"
        minSdk = 23
        targetSdk = 35
        versionCode = 6
        versionName = "1.8.0"
    }

    // One fixed signing key for every build, so a new APK always installs as an update and keeps
    // the documents. The key comes from UNISCAN_KEYSTORE / UNISCAN_KEYSTORE_PASSWORD, set as
    // environment variables (GitHub Actions) or in ~/.gradle/gradle.properties (Android Studio).
    val keystorePath = (findProperty("UNISCAN_KEYSTORE") as String?) ?: System.getenv("UNISCAN_KEYSTORE")
    val keystorePassword = (findProperty("UNISCAN_KEYSTORE_PASSWORD") as String?) ?: System.getenv("UNISCAN_KEYSTORE_PASSWORD")
    val uniscanSigning = if (!keystorePath.isNullOrBlank() && !keystorePassword.isNullOrBlank() && file(keystorePath).exists()) {
        signingConfigs.create("uniscan") {
            storeFile = file(keystorePath)
            storePassword = keystorePassword
            keyAlias = "uniscan"
            keyPassword = keystorePassword
        }
    } else null

    buildTypes {
        getByName("debug") { if (uniscanSigning != null) signingConfig = uniscanSigning }
        getByName("release") {
            isMinifyEnabled = false
            if (uniscanSigning != null) signingConfig = uniscanSigning
        }
    }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

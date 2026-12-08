plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.torangrayaneh.ghasoor"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.torangrayaneh.ghasoor"
        // Apache POI 5.4.1 requires Android API 26 or newer.
        minSdk = 26
        targetSdk = 35
        versionCode = 15
        versionName = "2.4"
        // The target Poco handset uses ARM; omit emulator-only x86 binaries to keep the APK compact.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // Release APKs must always use the same private keystore.
    // Credentials are supplied through GitHub Actions secrets or local environment variables.
    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("ANDROID_KEYSTORE_PATH")
            val storePasswordValue = System.getenv("ANDROID_STORE_PASSWORD")
            val keyAliasValue = System.getenv("ANDROID_KEY_ALIAS")
            val keyPasswordValue = System.getenv("ANDROID_KEY_PASSWORD")

            if (!keystorePath.isNullOrBlank() &&
                !storePasswordValue.isNullOrBlank() &&
                !keyAliasValue.isNullOrBlank() &&
                !keyPasswordValue.isNullOrBlank()
            ) {
                storeFile = file(keystorePath)
                storePassword = storePasswordValue
                keyAlias = keyAliasValue
                keyPassword = keyPasswordValue
            }
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }

    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("org.opencv:opencv:4.10.0")
    // Bundled on-device OCR; does not require Google Play Services at runtime.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Offline Persian-script OCR used for Iranian cardholder names and back-side digits.
    implementation("com.rmtheis:tess-two:9.0.0")
    // OOXML workbook styling and Office Agile file encryption.
    implementation("org.apache.poi:poi-ooxml:5.4.1")
    implementation("org.bouncycastle:bcprov-jdk18on:1.80")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

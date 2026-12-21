import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.sahin.baglancal"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sahin.baglancal"
        minSdk = 26
        // 32'DE KALMALI: 33 ve üstünü hedefleyen uygulamalar Bluetooth'u kendisi açamaz
        // (BluetoothAdapter.enable() hep false döner).
        targetSdk = 32
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Güncellemeler eskisinin üstüne kurulabilsin diye imza hep aynı kalır
    signingConfigs {
        create("sabit") {
            storeFile = file("baglancal.jks")
            storePassword = "baglancal1"
            keyAlias = "baglancal"
            keyPassword = "baglancal1"
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("sabit")
        }
        getByName("debug") { signingConfig = signingConfigs.getByName("sabit") }
    }
    buildFeatures { compose = true }
    lint {
        disable += "ExpiredTargetSdkVersion"
        checkReleaseBuilds = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    // Spotify App Remote (Apache 2.0): github.com/spotify/android-sdk
    implementation(files("libs/spotify-app-remote-release-0.8.0.aar"))
    implementation("com.google.code.gson:gson:2.11.0")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}

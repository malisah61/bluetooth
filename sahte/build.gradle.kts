import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Yalnızca emülatör testi için: Spotify'ın yerine geçen boş oynatıcı. Yayınlanmaz.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.spotify.music"
    compileSdk = 36
    defaultConfig { applicationId = "com.spotify.music"; minSdk = 26; targetSdk = 34 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

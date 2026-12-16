plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.stickeratolyesi"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.stickeratolyesi"
        minSdk = 30
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        // Vosk yerel kütüphanesi boyutu büyütür; yalnızca telefonlarda kullanılan mimariler
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // Otomatik arka plan silme (Google Play services üzerinden)
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    // Çevrimdışı otomatik altyazı (konuşma tanıma)
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    implementation("com.alphacephei:vosk-android:0.3.75")
}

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
        // Her derlemede artar; böylece yeni APK eskisinin üstüne güncelleme olarak kurulur
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "1.0"
        // Vosk yerel kütüphanesi boyutu büyütür; yalnızca telefonlarda kullanılan mimariler
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    // Sabit imza anahtarı: Actions her derlemede yeni bir "debug" anahtarı üretirdi ve
    // Android farklı imzalı APK'yı güncelleme olarak kabul etmezdi (paketler silinirdi).
    signingConfigs {
        create("sabit") {
            storeFile = file("stickeratolyesi.jks")
            storeType = "pkcs12"
            storePassword = "JN9rAFdZg1APqism96f7"
            keyAlias = "stickeratolyesi"
            keyPassword = "JN9rAFdZg1APqism96f7"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("sabit") }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("sabit")
        }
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

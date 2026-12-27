plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.dreaming.music"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.dreaming.music"
        minSdk = 24
        targetSdk = 34
        // nomor build naik otomatis di CI (-PverCode=<nomor run>); dipakai Penjaga untuk membandingkan dengan rilis GitHub (tag app-<nomor>)
        versionCode = (project.findProperty("verCode") as String?)?.toIntOrNull() ?: 1
        versionName = "7.0"
        // pintasan uji otomatis (intent extra "nav") hanya aktif bila dibangun dengan -PdebugNav=true (workflow emulator)
        buildConfigField("boolean", "DEBUG_NAV", (project.findProperty("debugNav") == "true").toString())
        // APK dibuat ramping: hanya ponsel ARM (hampir semua HP). Build uji emulator (-PdebugNav) menambah x86_64.
        ndk {
            abiFilters += if (project.findProperty("debugNav") == "true")
                listOf("arm64-v8a", "armeabi-v7a", "x86_64") else listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        create("rel") {
            storeFile = file("dreaming.jks")
            storePassword = "dreaming123"
            keyAlias = "dreaming"
            keyPassword = "dreaming123"
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("rel")
            // R8: kode dioptimalkan & dipadatkan -> animasi/gulir lebih mulus di HP kelas menengah
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            signingConfig = signingConfigs.getByName("rel")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // model ONNX tidak dimampatkan: ukuran berkas asli bisa dibaca langsung (openFd) dan tidak ada waktu dekompresi
    androidResources { noCompress += "onnx" }
    buildFeatures { compose = true; buildConfig = true }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // pustaka native (potong latar ±20 MB per ABI) dimampatkan agar ukuran APK tetap kecil
        jniLibs.useLegacyPackaging = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    // memasang baseline profile (kompilasi lebih awal kode Compose + aplikasi) saat aplikasi pertama dijalankan
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // potong latar (orang) pada Buat poster — model segmentasi ikut di dalam aplikasi, jalan offline
    implementation("com.google.mlkit:segmentation-selfie:16.0.0-beta6")
    // efek kedalaman pemutar: pemisah orang/latar (ISNet) jalan di perangkat lewat ONNX Runtime
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.19.2")
    // masuk dengan Google (Credential Manager) — dipakai bila assets/cloud.json (Firebase) tersedia
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    testImplementation("junit:junit:4.13.2")
}

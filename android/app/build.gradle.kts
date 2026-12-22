plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.keremincii.messagingapp"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.keremincii.messagingapp"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        // Hetzner VPS. Domain olmadığı için sslip.io kullanılıyor: bu isim
        // kendiliğinden 195.201.220.222'ye çözülür, Caddy de bu isim için
        // Let's Encrypt'ten ücretsiz HTTPS sertifikası alır.
        // Yerel sunucuyla denemek için: "http://127.0.0.1:8080/" +
        // adb reverse tcp:8080 tcp:8080 (ve manifest'te usesCleartextTraffic).
        buildConfigField("String", "BASE_URL", "\"https://195-201-220-222.sslip.io/\"")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.emoji.picker)

    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.tink.android)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    debugImplementation(libs.androidx.compose.ui.tooling)
}

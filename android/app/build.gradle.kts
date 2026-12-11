plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.keremincii.mesajlas"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.keremincii.mesajlas"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        // Emülatörden bilgisayarın localhost'u 10.0.2.2'dir.
        // VPS'e geçince burayı sunucunun IP'si yapacağız.
        buildConfigField("String", "BASE_URL", "\"http://10.0.2.2:8080/\"")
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

    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.tink.android)

    debugImplementation(libs.androidx.compose.ui.tooling)
}

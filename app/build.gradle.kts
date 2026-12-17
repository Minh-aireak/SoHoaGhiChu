import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Khóa Gemini cài sẵn (tùy chọn): thêm dòng GEMINI_API_KEY=... vào local.properties (không đưa lên Git)
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val geminiApiKey: String = localProps.getProperty("GEMINI_API_KEY", "").trim()

android {
    namespace = "com.example.sohoaghichu"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.sohoaghichu"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiApiKey\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.recyclerview)
    // OCR: ML Kit Text Recognition (model đóng gói sẵn trong APK, chạy offline)
    implementation(libs.mlkit.text.recognition)
    // Tải ảnh thumbnail/preview
    implementation(libs.glide)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}

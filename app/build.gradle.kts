plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.bgremover"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.bgremover"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        // Sirf phone wale ABIs: APK chhota rehta hai
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")
}

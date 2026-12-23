plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.alienledger"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.alienledger"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
        // 지도 엔진(MapLibre)이 CPU마다 약 10MB라 실제로 쓰는 것만 넣는다. x86_64는 PC 에뮬레이터용.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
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
    buildFeatures {
        compose = true
    }
    // APK를 직접 내려받아 설치하는 앱이라, 네이티브 라이브러리를 압축해 내려받는 크기를 줄인다.
    packaging { jniLibs.useLegacyPackaging = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.04.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    // 침공지도. 기본 패키지(android-sdk)는 Vulkan이라 오래된 폰에서 안 뜰 수 있어 OpenGL 버전을 쓴다.
    implementation("org.maplibre.gl:android-sdk-opengl:13.8.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // 단위 테스트에는 안드로이드의 org.json이 없다
}

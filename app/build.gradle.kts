plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.omnipad"
    compileSdk {
        version = release(37)
    }
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.omnipad"
        minSdk = 33
        targetSdk = 37
        versionCode = 107
        versionName = "1.1.0"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    // Release key kept outside the repository: ~/.gradle/gradle.properties (OMNIPAD_*) + ~/.android/omnipad-release.jks.
    val storeFilePath = providers.gradleProperty("OMNIPAD_STORE_FILE").orNull
    signingConfigs {
        if (storeFilePath != null) {
            create("release") {
                storeFile = file(storeFilePath)
                storePassword = providers.gradleProperty("OMNIPAD_STORE_PASSWORD").get()
                keyAlias = providers.gradleProperty("OMNIPAD_KEY_ALIAS").get()
                keyPassword = providers.gradleProperty("OMNIPAD_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            optimization { enable = false }
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        aidl = true
        buildConfig = true
    }
    externalNativeBuild {
        cmake { path = file("src/main/cpp/CMakeLists.txt") }
    }
    // The Shizuku user service loads libomnipad.so from nativeLibraryDir as the shell user.
    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.core.ktx)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    testImplementation(libs.junit)
}

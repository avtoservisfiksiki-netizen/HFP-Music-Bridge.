plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.hfpmusicbridge"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.hfpmusicbridge"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
    }
}

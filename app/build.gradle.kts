plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.wireless.adbassistant"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.wireless.adbassistant"
        minSdk = 24
        targetSdk = 28
        versionCode = 1
        versionName = "1.0.0"
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions { jvmTarget = "1.8" }
}
dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
}

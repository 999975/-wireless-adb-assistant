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
        versionCode = 7
        versionName = "1.0.6"
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions { jvmTarget = "1.8" }
}
dependencies {
    // Keep API and provider versions aligned; API 12.2.0 retains the public newProcess API.
    implementation("dev.rikka.shizuku:api:12.2.0")
    implementation("dev.rikka.shizuku:provider:12.2.0")
}

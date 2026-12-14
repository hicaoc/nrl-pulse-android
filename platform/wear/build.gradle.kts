plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.nrlptt.pttapp.wear"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.nrlptt.pttapp.wear"
        minSdk = 26
        targetSdk = 35
        versionCode = 261204001
        versionName = "3.3.16"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    api(project(":core:model"))
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
}

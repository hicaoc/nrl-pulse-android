import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    signingConfigs {
        val signingPropsFile = rootProject.file("signing/keystore.properties")
        val signingProps = Properties().apply {
            if (signingPropsFile.isFile) signingPropsFile.inputStream().use(::load)
        }
        val ksPath = System.getenv("NRL_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
            ?: signingProps.getProperty("storeFile")?.takeIf { it.isNotBlank() }
        val ksPassword = System.getenv("NRL_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
            ?: signingProps.getProperty("storePassword")?.takeIf { it.isNotBlank() }
        val kAlias = System.getenv("NRL_KEY_ALIAS")?.takeIf { it.isNotBlank() }
            ?: signingProps.getProperty("keyAlias")?.takeIf { it.isNotBlank() }
        val kPassword = System.getenv("NRL_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
            ?: signingProps.getProperty("keyPassword")?.takeIf { it.isNotBlank() }

        if (ksPath != null && ksPassword != null && kAlias != null && kPassword != null) {
            create("release") {
                storeFile = rootProject.file(ksPath)
                storePassword = ksPassword
                keyAlias = kAlias
                keyPassword = kPassword
            }
        }
    }
    namespace = "com.nrlptt.pttapp"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nrlptt.pttapp"
        minSdk = 24
        targetSdk = 35
        versionCode = 261204029
        versionName = "3.3.44"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (signingConfigs.findByName("release") != null) signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    if (project.hasProperty("splitAbis")) {
        splits {
            abi {
                isEnable = true
                reset()
                include("arm64-v8a", "armeabi-v7a", "x86_64")
                isUniversalApk = true
            }
        }
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

base {
    archivesName.set("nrl-pulse-${android.defaultConfig.versionName}")
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.osmdroid)
    implementation(project(":core:audio"))
    implementation(project(":core:codec"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:auth"))
    implementation(project(":core:network"))
    implementation(project(":feature:nrl"))
    implementation(project(":feature:conference"))
    implementation(project(":core:security"))
    implementation(project(":core:database"))
    implementation(project(":core:model"))
    implementation(project(":platform:widget"))
    implementation(project(":platform:auto"))
    implementation(project(":platform:push"))
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.window)
    implementation(libs.play.services.wearable)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.compose.ui.test.junit)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.espresso)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.compose.ui.test.junit)
}

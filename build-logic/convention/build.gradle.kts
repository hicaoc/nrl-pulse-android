plugins {
    id("groovy-gradle-plugin")
}

group = "com.nrlptt.buildlogic"

repositories {
    google()
    mavenCentral()
}

dependencies {
    implementation(libs.android.gradle.plugin)
    implementation(libs.kotlin.gradle.plugin)
}

plugins { id("com.nrlptt.android-compose") }

dependencies {
    implementation(project(":core:audio"))
    implementation(project(":core:codec"))
    implementation(project(":core:protocol"))
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    testImplementation(libs.junit)
}

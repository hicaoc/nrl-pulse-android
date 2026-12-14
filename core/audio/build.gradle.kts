plugins { id("com.nrlptt.android-library") }

dependencies {
    implementation(project(":core:codec"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.vosk.android)
    implementation(libs.json)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
}

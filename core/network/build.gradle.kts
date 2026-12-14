plugins { id("com.nrlptt.android-library") }

dependencies {
    api(project(":core:protocol"))
    implementation(project(":core:codec"))
    implementation(project(":core:security"))
    implementation(libs.kotlinx.coroutines.core)
    api(libs.okhttp)
    testImplementation(libs.json)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}

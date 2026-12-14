plugins { id("com.nrlptt.android-library") }

dependencies {
    implementation(project(":core:network"))
    implementation(project(":core:security"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.okhttp)
    implementation(libs.androidx.browser)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.json)
    testImplementation(libs.kotlinx.coroutines.test)
}

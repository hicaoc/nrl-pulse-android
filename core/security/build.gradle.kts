plugins { id("com.nrlptt.android-library") }

dependencies {
    api(project(":core:protocol"))
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}

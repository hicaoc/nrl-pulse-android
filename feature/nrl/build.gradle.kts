plugins { id("com.nrlptt.android-library") }

dependencies {
    implementation(project(":core:audio"))
    implementation(project(":core:codec"))
    implementation(project(":core:protocol"))
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlinx.coroutines.test)
}

plugins { id("com.nrlptt.android-library") }

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:audio"))
    implementation(project(":core:network"))
    implementation(libs.kotlinx.coroutines.core)
}

plugins { id("com.nrlptt.android-library") }

dependencies {
    api(project(":core:model"))
    implementation(libs.kotlinx.coroutines.core)
}

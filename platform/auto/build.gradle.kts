plugins { id("com.nrlptt.android-library") }

dependencies {
    api(project(":core:model"))
    implementation(project(":platform:widget"))
    implementation(libs.car.app)
    implementation(libs.kotlinx.coroutines.core)
}

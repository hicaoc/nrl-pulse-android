pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven.aliyun.com/repository/central")
        mavenCentral()
    }
}

rootProject.name = "NRLAndroid"
include(":app")

val modules = listOf(
    ":core:common", ":core:model", ":core:database", ":core:security",
    ":core:network", ":core:protocol", ":core:codec", ":core:audio", ":core:testing",
    ":feature:shell", ":feature:auth", ":feature:nrl", ":feature:conference",
    ":feature:dmr", ":feature:fmo", ":feature:location", ":feature:devices",
    ":feature:admin", ":feature:yaesu", ":feature:settings",
    ":platform:auto", ":platform:wear", ":platform:widget", ":platform:push", ":platform:hytera-stub",
)
modules.forEach { include(it) }

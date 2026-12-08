// SafeCircle — Gradle settings.
//
// Reproducible-build related settings:
//  * dependencyResolutionManagement pins every repository (no dynamic versions).
//  * versionCatalog (gradle/libs.versions.toml) pins every dependency version.
pluginManagement {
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
        mavenCentral()
    }
}

rootProject.name = "SafeCircle"
include(":app")

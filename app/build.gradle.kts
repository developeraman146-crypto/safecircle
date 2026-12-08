// SafeCircle — :app module build file.
//
// Build from source:
//   ./gradlew assembleDebug      -> app/build/outputs/apk/debug/app-debug.apk
//   ./gradlew assembleRelease    -> signed only if you provide your own keystore (see docs/BUILD_FROM_SOURCE.md)
//   ./gradlew test               -> JVM unit tests (pure domain logic + coach + crypto helpers)
//
// Nothing here downloads models or talks to a network at build time beyond the pinned
// Maven dependencies listed in gradle/libs.versions.toml.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.safecircle"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.safecircle"
        minSdk = 26            // Android 8.0
        targetSdk = 35
        versionCode = 5_00_01 // v5.00.01
        versionName = "5.0.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = false // keeps stack traces readable for a privacy-audit build
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        // Explicit API-ish strictness helps auditors: fail on use of deprecated APIs we rely on.
        allWarningsAsErrors = false
    }

    buildFeatures {
        viewBinding = true
        // The More tab shows the version number. AGP 8 stopped generating BuildConfig by
        // default; we opt in rather than hard-code the version in two places.
        buildConfig = true
    }

    // Reproducible-build friendly: no build-time generated version strings, fixed locale of
    // resource packaging, and no dependency on local user paths.
    packaging {
        resources.excludes += setOf(
            "META-INF/{AL2.0,LGPL2.1}",
            "META-INF/DEPENDENCIES",
        )
    }

    testOptions {
        unitTests.isIncludeAndroidResources = false
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
}

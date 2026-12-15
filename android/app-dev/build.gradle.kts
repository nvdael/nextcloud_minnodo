// Minnodo Dev: the app to develop and test the libraries with. Never published; see
// docs/android.md#minnodo-dev.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "nu.vandael.minnodo.dev"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "nu.vandael.minnodo.dev"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = providers.gradleProperty("minnodo.version").get()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Only Minnodo's languages, so the libraries' own texts never appear in another one.
    androidResources {
        localeFilters += listOf("en", "nl", "de")
    }
}

dependencies {
    implementation(project(":ui"))
}

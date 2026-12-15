// The local database, the API client, login and sync; see docs/android.md.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "nu.vandael.minnodo.data"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 31
    }

    // Keeps the resources apart from those of an app built from these libraries.
    resourcePrefix = "minnodo_"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":model"))
}

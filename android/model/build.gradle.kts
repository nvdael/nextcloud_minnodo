import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Types and rules without Android, so they are tested on the JVM; see docs/android.md.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

// The same bytecode level as the Android modules.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

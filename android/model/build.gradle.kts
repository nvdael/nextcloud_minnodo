import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Types and rules without Android, so they are tested on the JVM; see docs/android.md.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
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

dependencies {
    api(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}

// The cases the TypeScript tests run too, in the repository's testdata/.
val testdata = rootDir.resolve("../testdata")
tasks.test {
    inputs.dir(testdata)
    systemProperty("minnodo.testdata", testdata.absolutePath)
}

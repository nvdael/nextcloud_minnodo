import org.jlleitschuh.gradle.ktlint.KtlintExtension

// AGP 9 compiles Kotlin itself (built-in Kotlin): do not add org.jetbrains.kotlin.android.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.aboutlibraries.android) apply false
}

val minnodoVersion = providers.gradleProperty("minnodo.version").get()
val ktlintVersion = libs.versions.ktlint.get()

subprojects {
    // An app built from this repository includes this build and depends on these coordinates,
    // such as nu.vandael.minnodo:ui; see docs/android.md.
    group = "nu.vandael.minnodo"
    version = minnodoVersion

    // The code style is set in the repository's .editorconfig.
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    extensions.configure<KtlintExtension> {
        version.set(ktlintVersion)
    }
}

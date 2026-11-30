// Plugins are declared here with `apply false` so every module resolves the same versions.
// Declaring the Kotlin JVM plugin here also aligns the Kotlin version AGP's built-in Kotlin uses.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

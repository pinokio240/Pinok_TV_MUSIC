// Top-level build file
plugins {
    alias(libs.plugins.android.application) apply false
    // AGP 9+ includes built-in Kotlin support, kotlin-android plugin is not needed.
    alias(libs.plugins.kotlin.compose) apply false
}

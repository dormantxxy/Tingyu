plugins {
    alias(libs.plugins.android.application) apply false
}
buildscript {
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
        classpath(libs.kotlin.compose.compiler.gradle.plugin)
    }
}

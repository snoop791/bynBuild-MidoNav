// Root build file for MidoNav.
// MidoNav is a 100% serverless, offline-capable Android navigation application.
// All plugins are declared here with `apply false` and applied per-module.

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.detekt) apply false
}

allprojects {
    group = "dev.midonav"
    version = libs.versions.appVersion.get()
}

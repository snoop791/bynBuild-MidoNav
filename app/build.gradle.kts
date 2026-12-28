plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.midonav"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.midonav"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
    }

    signingConfigs {
        create("release") {
            // Release builds in CI are signed with the debug key so artifacts are
            // installable for testing. For publication, configure a real
            // keystore via keystore.properties (see documentation/BUILD.md).
            val propsFile = rootProject.file("keystore.properties")
            if (propsFile.exists()) {
                // Manual key=value parsing: java.util.Properties cannot be
                // referenced directly in Gradle Kotlin DSL scripts because
                // `java` resolves to the Java plugin extension.
                val props = mutableMapOf<String, String>()
                propsFile.forEachLine { line ->
                    val parts = line.split("=", limit = 2)
                    if (parts.size == 2) props[parts[0].trim()] = parts[1].trim()
                }
                storeFile = props["storeFile"]?.let { file(it) }
                storePassword = props["storePassword"]
                keyAlias = props["keyAlias"]
                keyPassword = props["keyPassword"]
            }
        }
    }

    buildTypes {
        release {
            signingConfig = if (rootProject.file("keystore.properties").exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":storage"))
    implementation(project(":maps"))
    implementation(project(":routing"))
    implementation(project(":offline"))
    implementation(project(":search"))
    implementation(project(":navigation"))
    implementation(project(":voice"))
    implementation(project(":settings"))
    implementation(project(":updates"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.maplibre.android)

    debugImplementation(libs.androidx.ui.tooling)
}

pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // MapLibre publishes to Maven Central; explicit mirror for safety.
        maven { url = uri("https://repo1.maven.org/maven2/") }
    }
}

rootProject.name = "MidoNav"

include(
    ":app",
    ":core",
    ":storage",
    ":maps",
    ":routing",
    ":offline",
    ":search",
    ":navigation",
    ":voice",
    ":settings",
    ":updates",
)

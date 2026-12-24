pluginManagement {
    buildscript {
        repositories {
            google()
            mavenCentral()
        }
        dependencies {
            // The R8 inside Android Gradle Plugin 9.5.3 (9.5.29) writes code Android refuses to
            // run when a function is very large: opening any chat crashed (#825). Fixed in 9.5.31,
            // b/582226640. Remove this once the plugin brings 9.5.31 or newer itself.
            classpath("com.android.tools:r8:9.5.39")
        }
    }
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
    }
}

rootProject.name = "WABeastClient"
include(":app")

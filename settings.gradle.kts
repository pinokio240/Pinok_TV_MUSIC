pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // Maven Central из этой сети недоступен напрямую — используем зеркало Google.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Maven Central из этой сети недоступен напрямую — используем зеркало Google.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
    }
}

rootProject.name = "Pinok_TV_MUSIC"
include(":app")

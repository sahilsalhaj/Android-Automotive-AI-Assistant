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
        maven {
            url = uri("https://maven.spotify.com")
        }
        maven {
            url= uri("https://dl.google.com/dl/android/maven2")
        }
    }
}

rootProject.name = "Reno"
include(":app")
include(":plugin-base")
include(":plugin-property")
include(":plugin-vucs")
include(":spotify-module")

project(":plugin-base").projectDir = file("plugins/base")
project(":plugin-property").projectDir = file("plugins/property")
project(":plugin-vucs").projectDir = file("plugins/vucs")

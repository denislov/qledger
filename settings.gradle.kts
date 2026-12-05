pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "QLedger"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":app")
include(":core:model")
include(":core:datastore")
include(":core:database")
include(":core:network")
include(":core:security")
include(":core:domain")
include(":core:capture")
include(":core:capture-privileged")
include(":core:ui")
include(":feature:ledger")
include(":feature:assets")
include(":feature:investment")
include(":feature:analytics")
include(":feature:automation")
include(":feature:settings")
include(":widget")

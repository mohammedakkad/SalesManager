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
    repositories { google(); mavenCentral() }
}
rootProject.name = "SalesManager"
include(":app", ":salesmanager", ":admin")
include(":shared:core-model", ":shared:core-domain", ":shared:core-data", ":shared:core-remote", ":shared:core-pdf", ":shared:seller-ui")
include(":desktopApp")

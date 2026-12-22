pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "fyp"
include(":app", ":core", ":testkit")
listOf("today", "log", "modes", "care", "move", "insights", "profile").forEach { include(":feature:$it") }

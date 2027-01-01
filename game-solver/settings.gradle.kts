pluginManagement {
    repositories {
        google()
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

rootProject.name = "game-solver"

include(
    ":core",
    ":vision",
    ":brain",
    ":capture",
    ":overlay",
    ":actuator",
    ":app"
)

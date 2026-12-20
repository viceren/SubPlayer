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

rootProject.name = "SubPlayerReplica"

include(":app")
include(":core:common")
include(":core:data")
include(":core:network")
include(":core:download")
include(":core:subtitle")
include(":core:ai")
include(":core:mpv")
include(":core:danmu")

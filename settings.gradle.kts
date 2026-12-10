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
        // NewPipe Extractor (DIG's YouTube audio) is published on JitPack
        maven { url = uri("https://jitpack.io") }
    }
}
rootProject.name = "THOR404"
include(":app")

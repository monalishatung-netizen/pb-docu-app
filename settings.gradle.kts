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
        // Tesseract4Android is published on JitPack (not on Maven Central / Google).
        maven {
            url = uri("https://jitpack.io")
            content { includeGroupByRegex("cz\\.adaptech.*") }
        }
    }
}
rootProject.name = "PBDocucraft"
include(":app")

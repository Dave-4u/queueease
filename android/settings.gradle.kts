// settings.gradle.kts - tells Gradle (the build tool) where to download things and which folders are part of the app.
pluginManagement { // where Gradle finds its plugins
    repositories {
        google() // Google's shop (the Android plugin)
        mavenCentral() // the main public Java/Kotlin shop
        gradlePluginPortal() // Gradle's own plugin shop
    }
}
dependencyResolutionManagement { // where the libraries come from
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google() // AndroidX and Compose
        mavenCentral() // OkHttp, ZXing (QR codes), etc.
    }
}
rootProject.name = "QueueEase"
include(":app") // the one module: the "app" folder

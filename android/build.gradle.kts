// build.gradle.kts (top level) - the plugin versions, kept in one place.
plugins {
    id("com.android.application") version "8.7.3" apply false // builds Android apps
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false // compiles Kotlin
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false // Jetpack Compose compiler
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21" apply false // JSON <-> Kotlin classes
}

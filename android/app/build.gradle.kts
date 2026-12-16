// app/build.gradle.kts - how to build the QueueEase app and which libraries it uses.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.officialdev.queueease" // the code's package name
    compileSdk = 35

    defaultConfig {
        applicationId = "com.officialdev.queueease" // the app's unique id on a phone
        minSdk = 26 // Android 8.0 and newer
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        // The starting server address comes from gradle.properties (queueeaseServerUrl).
        val serverUrl = (project.findProperty("queueeaseServerUrl") as String?)?.trim()?.trimEnd('/')
            ?.ifEmpty { null } ?: "http://10.0.2.2:8000"
        require(serverUrl.startsWith("http://") || serverUrl.startsWith("https://")) {
            "queueeaseServerUrl must start with http:// or https://"
        }
        buildConfigField("String", "DEFAULT_SERVER_URL", "\"${serverUrl}\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true // let tests use fonts, colours, etc.
        unitTests.all {
            // Set QUEUEEASE_E2E_URL=http://127.0.0.1:8000 to also run the end-to-end test against a real server.
            it.systemProperty("e2eUrl", System.getenv("QUEUEEASE_E2E_URL") ?: "")
            it.systemProperty("shotsDir", System.getenv("QUEUEEASE_SHOTS_DIR") ?: layout.buildDirectory.dir("e2e-screens").get().asFile.absolutePath)
            it.maxHeapSize = "1536m"
        }
    }
    lint {
        abortOnError = false
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01") // keeps all Compose versions in step
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3") // base parts, restyled with our own colours and fonts
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    implementation("com.squareup.okhttp3:okhttp:4.12.0") // talks to the server
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3") // reads/writes JSON
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0") // background work
    implementation("com.google.zxing:core:3.5.3") // draws QR codes (kiosk ticket)
    implementation("com.journeyapps:zxing-android-embedded:4.3.0") { isTransitive = false } // the camera QR scanner (customer)

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1") // runs Android screens on a computer (for tests + screenshots)
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
}

pluginManagement {
    repositories { google(); gradlePluginPortal(); mavenCentral() }
    plugins {
        kotlin("jvm") version "2.0.21"
        kotlin("android") version "2.0.21"
        id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
        id("com.android.application") version "8.7.3"
        id("com.google.devtools.ksp") version "2.0.21-1.0.28"
    }
}
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "benzeeny"
include(":core")
// The Android app needs the Android SDK; machines without it (e.g. a sandbox) build and test :core only.
if (System.getenv("ANDROID_HOME") != null || System.getenv("ANDROID_SDK_ROOT") != null || file("local.properties").exists()) {
    include(":app")
}

// Top-level build file where you can add configuration options common to all sub-projects.
buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // Firebase Android Auth 25.0.0 is published with Kotlin 2.4 metadata.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.0")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.ksp) apply false
    id("com.google.gms.google-services") version "4.6.0" apply false
}

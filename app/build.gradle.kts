// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "app.fyp"
    defaultConfig { applicationId = "app.fyp"; versionCode = 1; versionName = "0.1.0" }
    // The app identity never leaves the device, and neither should a dependency list.
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    buildTypes {
        release {
            isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            // Debug key so the build can be sideloaded. Replace with your own upload key before publishing.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}
dependencies {
    implementation(project(":core"))
    listOf("today", "log", "modes", "care", "move", "insights", "profile").forEach { implementation(project(":feature:$it")) }
    implementation(libs.biometric)
    // biometric 1.1.0 brings fragment 1.2, which crashes every activity-result launch (permissions, file pickers).
    implementation(libs.fragment)
    testImplementation(project(":testkit"))
    debugImplementation(platform(libs.compose.bom)); debugImplementation(libs.compose.test.manifest)
}

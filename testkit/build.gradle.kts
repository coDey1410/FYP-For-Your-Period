// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
android { namespace = "app.fyp.testkit" }
dependencies {
    api(project(":core"))
    api(libs.junit); api(libs.robolectric); api(libs.roborazzi)
    api(libs.compose.test); api(libs.compose.test.manifest)
    api(libs.test.core); api(libs.coroutines.test)
}

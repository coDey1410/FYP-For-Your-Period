// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}
android { namespace = "app.fyp.move" }
dependencies {
    implementation(project(":core"))
    implementation(libs.lifecycle.service); implementation(libs.health.connect)
    testImplementation(project(":testkit"))
}

// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}
android { namespace = "app.fyp.profile" }
dependencies {
    implementation(project(":core"))
    implementation(libs.biometric); implementation(libs.work); implementation(libs.bouncycastle); implementation(libs.glance.appwidget)
    testImplementation(project(":testkit"))
}

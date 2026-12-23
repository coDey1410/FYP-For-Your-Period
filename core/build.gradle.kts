// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}
android { namespace = "app.fyp.core" }
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.ui); api(libs.compose.foundation); api(libs.compose.material3); api(libs.compose.icons)
    api(libs.core.ktx); api(libs.activity.compose)
    api(libs.lifecycle.compose); api(libs.lifecycle.viewmodel)
    api(libs.navigation.compose)
    api(libs.room.runtime); api(libs.room.ktx); ksp(libs.room.compiler)
    implementation(libs.sqlcipher)
    api(libs.coroutines); api(libs.serialization)
    testImplementation(libs.junit); testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric); testImplementation(libs.test.core)
}

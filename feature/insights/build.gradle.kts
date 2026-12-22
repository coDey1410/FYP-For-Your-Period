plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}
android { namespace = "app.fyp.insights" }
dependencies {
    implementation(project(":core"))

    testImplementation(project(":testkit"))
}

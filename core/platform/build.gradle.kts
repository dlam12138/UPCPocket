plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.upcpocket.app.platform"
}

dependencies {
    testImplementation(libs.junit)
}

plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    api(project(":core:plugin-api"))
    testImplementation(libs.junit)
}

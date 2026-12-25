plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":service-kit"))
    implementation(project(":phone-link"))
    testImplementation(kotlin("test"))
}

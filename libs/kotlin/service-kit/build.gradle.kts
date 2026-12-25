plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":contracts"))
    implementation(libs.java.websocket)
    testImplementation(kotlin("test"))
}

plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

dependencies {
    api(project(":phone-link"))
    implementation(project(":service-kit"))
}

application { mainClass = "com.camarasc.fakephone.MainKt" }

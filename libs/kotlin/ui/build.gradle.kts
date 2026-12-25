import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

val hasAndroidSdk = gradle.extra["camarasc.hasAndroidSdk"] as Boolean
if (hasAndroidSdk) apply(plugin = "com.android.kotlin.multiplatform.library")

kotlin {
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }
    jvm("desktop") {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    if (hasAndroidSdk) {
        targets.withType<KotlinMultiplatformAndroidLibraryTarget>().configureEach {
            namespace = "com.camarasc.ui"
            compileSdk { version = release(37) { minorApiLevel = 2 } }
            minSdk = 26
            compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        }
    }
    sourceSets {
        commonMain.dependencies {
            api(libs.jb.compose.runtime)
            api(libs.jb.compose.foundation)
            api(libs.jb.compose.material3)
            api(libs.jb.compose.ui)
        }
        named("desktopMain") { dependencies { implementation(libs.jb.compose.desktop.windows.x64) } }
    }
}

// Este módulo es dibujo: medidas y proporciones que solo tienen sentido donde están.
detekt { config.from(rootProject.file("config/detekt-ui.yml")) }

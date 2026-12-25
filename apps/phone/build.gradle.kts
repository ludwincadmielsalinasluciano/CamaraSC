import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Firma propia opcional en local.properties: firma.archivo, firma.clave, firma.alias
val localSettings =
    Properties().apply {
        rootProject
            .file("local.properties")
            .takeIf { it.isFile }
            ?.inputStream()
            ?.use { load(it) }
    }

android {
    namespace = "com.camarasc.phone"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.camarasc"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        localSettings.getProperty("firma.archivo")?.let { path ->
            create("propia") {
                storeFile = rootProject.file(path)
                storePassword = localSettings.getProperty("firma.clave")
                keyAlias = localSettings.getProperty("firma.alias")
                keyPassword = localSettings.getProperty("firma.clave")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Sin firma propia usa la de desarrollo de esta PC: sirve para instalar a mano, no para Play.
            signingConfig = signingConfigs.findByName("propia") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":phone-link"))
    implementation(project(":ui"))
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.zxing.core)
}

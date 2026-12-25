import java.util.Properties

pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "CamaraSC"

fun module(
    name: String,
    folder: String,
) {
    include(":$name")
    project(":$name").projectDir = file(folder)
}

module("contracts", "libs/kotlin/contracts")
module("phone-link", "libs/kotlin/phone-link")
module("service-kit", "libs/kotlin/service-kit")
module("framebus", "libs/kotlin/framebus")
module("ui", "libs/kotlin/ui")
module("control", "services/control")
module("link", "services/link")
module("studio", "apps/studio")
module("fake-phone", "tools/fake-phone")
module("end-to-end", "tools/end-to-end")
module("architecture-test", "tools/architecture-test")

// La app de Android solo se arma donde hay SDK de Android; lo demás se compila igual.
val localProperties =
    Properties().apply {
        file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
    }
val androidSdk = localProperties.getProperty("sdk.dir") ?: System.getenv("ANDROID_HOME")
val hasAndroidSdk = !androidSdk.isNullOrBlank() && file(androidSdk).isDirectory
gradle.extra["camarasc.hasAndroidSdk"] = hasAndroidSdk
if (hasAndroidSdk) module("phone", "apps/phone")

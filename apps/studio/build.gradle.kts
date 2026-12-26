import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

dependencies {
    implementation(project(":ui"))
    implementation(project(":service-kit"))
    implementation(project(":framebus"))
    // El programa instalado es uno solo y se abre a sí mismo como cada servicio. Ver docs/DECISIONS.md, D-010.
    implementation(project(":control"))
    implementation(project(":link"))
    implementation(libs.jb.compose.desktop.windows.x64)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.zxing.core)
    testImplementation(kotlin("test"))
}

// adb es lo que permite usar el cable. Va incluido para no depender de tener Android Studio.
val adbFolder = file("${System.getenv("LOCALAPPDATA")}/Android/Sdk/platform-tools")
val nativeFolder = rootProject.layout.projectDirectory.dir("native-build/bin")

// Lo que viaja junto al programa: el motor, los adaptadores y la app de Android.
val bundledFiles = layout.buildDirectory.dir("recursos")
val copyBundledFiles =
    tasks.register<Sync>("copyBundledFiles") {
        from(nativeFolder) { include("engine.exe", "*.dll", "camera-setup.exe") }
        from(adbFolder) {
            include("adb.exe", "AdbWin*.dll", "NOTICE.txt")
            into("adb")
        }
        from(rootProject.file("adapters/obs-plugin/data")) { into("obs-data") }
        if (gradle.extra["camarasc.hasAndroidSdk"] as Boolean) {
            dependsOn(":phone:assembleRelease")
            from(rootProject.file("apps/phone/build/outputs/apk/release")) {
                include("*.apk")
                rename { "CamaraSC.apk" }
            }
        }
        into(bundledFiles.map { it.dir("windows-x64") })
    }
tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(copyBundledFiles) }

// Compose no vigila esos archivos: sin esto, un motor nuevo no entraba al programa armado ni al instalador.
tasks.matching { it.name.endsWith("DistributableImpl") }.configureEach { inputs.files(copyBundledFiles).withPropertyName("recursos") }

tasks.withType<Test>().configureEach {
    systemProperty("camarasc.native", nativeFolder.asFile.path)
}

compose.desktop {
    application {
        mainClass = "com.camarasc.studio.app.MainKt"
        jvmArgs += listOf("--enable-native-access=ALL-UNNAMED", "-XX:InitialRAMPercentage=0.4", "-Xmx256m")

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "CamaraSC"
            packageVersion = "1.0.0"
            description = "Tu teléfono como cámara para OBS y videollamadas"
            vendor = "Salinas Cadmiel"
            appResourcesRootDir.set(bundledFiles)
            modules("java.logging", "java.management", "jdk.crypto.ec", "jdk.unsupported")
            windows {
                iconFile.set(project.file("icono/CamaraSC.ico"))
                menuGroup = "CamaraSC"
                shortcut = true
                dirChooser = true
                upgradeUuid = "3f6e2a51-7c0d-4b8e-9a44-d1c5b7e90f26"
            }
        }
    }
}

plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    testImplementation(kotlin("test"))
    testImplementation(project(":studio"))
    testImplementation(project(":service-kit"))
    testImplementation(project(":framebus"))
    testImplementation(project(":fake-phone"))
}

// Abre los servicios de verdad, así que hace falta el motor compilado, ffmpeg, y no tener CamaraSC abierto.
tasks.test {
    val engine = rootProject.file("native-build/bin/engine.exe")
    val servicesPath = classpath
    useJUnitPlatform()
    onlyIf("falta compilar el motor") { engine.isFile }
    inputs.file(engine).optional()
    systemProperty("camarasc.native", engine.parent)
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dcamarasc.classpath=${servicesPath.asPath}") })
    testLogging.showStandardStreams = true
}

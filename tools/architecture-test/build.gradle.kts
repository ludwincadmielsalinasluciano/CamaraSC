plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies { testImplementation(kotlin("test")) }

val root = rootProject.layout.projectDirectory
val sources =
    listOf("apps", "services", "adapters", "libs", "tools").map { folder ->
        root.dir(folder).asFileTree.matching {
            include("**/src/**/*.kt", "**/*.cpp", "**/*.h")
            exclude("**/build/**")
        }
    }

tasks.test {
    inputs.files(sources).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("camarasc.root", root.asFile.path)
}

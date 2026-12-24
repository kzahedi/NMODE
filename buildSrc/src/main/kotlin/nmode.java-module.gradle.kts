// What all new modules have in common.
plugins {
    `java-library`
}

val libs = the<VersionCatalogsExtension>().named("libs")

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(libs.findVersion("java").get().requiredVersion.toInt())
    }
}

dependencies {
    "testImplementation"(platform(libs.findLibrary("junit-bom").get()))
    "testImplementation"(libs.findLibrary("junit-jupiter").get())
    "testRuntimeOnly"(libs.findLibrary("junit-launcher").get())
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all,-requires-automatic,-exports,-missing-explicit-ctor", "-Werror"))
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Test methods run on all cores. They must not share anything that changes.
    systemProperty("junit.jupiter.execution.parallel.enabled", "true")
    systemProperty("junit.jupiter.execution.parallel.mode.default", "concurrent")
    // What the program remembers must not come from, or go to, the home folder of whoever tests it.
    val home = layout.buildDirectory.dir("test-home")
    systemProperty("nmode.home", home.get().asFile.path)
    val reference = rootProject.layout.projectDirectory.dir("reference")
    inputs.dir(reference).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("reference.dir", reference.asFile.path)
}

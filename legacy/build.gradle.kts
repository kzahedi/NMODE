// The original ISEE (2002-2008), unchanged, as the reference for the new modules.
// It is deleted in phase 6, see doc/refactoring/PLAN.md.
plugins {
    java
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(libs.versions.java.get().toInt())
    }
}

sourceSets {
    main {
        // src: the original code. shims: stand-ins for three libraries that are no longer available.
        java.setSrcDirs(listOf("src", "shims"))
        resources.setSrcDirs(listOf("src"))
        resources.include("**/*.gif")
    }
    create("tools") {
        // Records the data in /reference.
        java.setSrcDirs(listOf("tools"))
        compileClasspath += sourceSets.main.get().output
        runtimeClasspath += sourceSets.main.get().output
    }
    test {
        java.setSrcDirs(listOf("test"))
        resources.setSrcDirs(emptyList<String>())
        compileClasspath += sourceSets["tools"].output
        runtimeClasspath += sourceSets["tools"].output
    }
}

configurations["toolsImplementation"].extendsFrom(configurations.implementation.get())
configurations["toolsRuntimeOnly"].extendsFrom(configurations.runtimeOnly.get())

dependencies {
    implementation("log4j:log4j:1.2.17")
    implementation("jfree:jfreechart:1.0.0-rc1") {
        // An XML parser that Java has had built in for a long time and that no repository offers any more.
        exclude("gnujaxp")
    }
    implementation("jfree:jcommon:1.0.0-rc1")
    implementation("com.martiansoftware:jsap:2.1")
    runtimeOnly("crimson:crimson:1.1.3")

    // The new modules, for running them beside the old code.
    for (module in listOf("cholsey", "reading", "donnington", "wallingford", "brightwell")) {
        testImplementation(project(":$module"))
    }

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "ISO-8859-1"
}
tasks.compileJava {
    // Raw types and deprecated calls everywhere; the code is only kept for comparison.
    options.compilerArgs.add("-nowarn")
    options.compilerArgs.add("-Xlint:none")
}

// The old programs look for cfg, xml and dtd in the working directory.
val runDirectory = layout.buildDirectory.dir("run")
val prepareRun = tasks.register<Sync>("prepareRun") {
    from("src") { include("cfg/**", "xml/**", "dtd/**") }
    // Plug-ins are found by listing class files in folders below the working directory.
    from(sourceSets.main.get().output.classesDirs)
    into(runDirectory)
    // The old programs save their files here, for example evotask_<date>.xml. Do not delete those.
    preserve {
        exclude("**/*.class")
    }
}

val referenceDirectory = rootProject.layout.projectDirectory.dir("reference")

tasks.test {
    useJUnitPlatform()
    inputs.files(prepareRun).withPropertyName("runDirectory").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(referenceDirectory).withPathSensitivity(PathSensitivity.RELATIVE)
    workingDir(runDirectory)
    systemProperty("java.awt.headless", "true")
    systemProperty("reference.dir", referenceDirectory.asFile.path)
    if (providers.gradleProperty("noMathIntrinsics").isPresent) {
        // Uses Java's own sin, cos and exp instead of the processor-specific ones, like another platform would.
        jvmArgs(
            "-XX:+UnlockDiagnosticVMOptions",
            "-XX:DisableIntrinsic=_dsin,_dcos,_dtan,_dtanh,_dexp,_dlog,_dpow"
        )
        inputs.property("noMathIntrinsics", true)
    }
}

fun registerTool(name: String, mainClassName: String, text: String, target: Provider<String>) =
    tasks.register<JavaExec>(name) {
        group = "reference"
        description = text
        dependsOn(prepareRun)
        classpath = sourceSets["tools"].runtimeClasspath
        mainClass = mainClassName
        workingDir(runDirectory)
        systemProperty("java.awt.headless", "true")
        systemProperty("reference.dir", referenceDirectory.asFile.path)
        args(target.get())
    }

registerTool(
    "recordReference", "reference.RecordReference",
    "Records networks, pole physics and files from the old code into /reference.",
    provider { referenceDirectory.asFile.path }
)
registerTool(
    "recordBaseline", "reference.Baseline",
    "Runs the old evolution (30 runs, 200 generations) and writes the result to /reference/baseline.",
    provider { referenceDirectory.dir("baseline").asFile.path }
)
registerTool(
    "checkBaseline", "reference.Baseline",
    "Repeats the old evolution and compares it with /reference/baseline.",
    layout.buildDirectory.dir("baseline").map { it.asFile.path }
)

mapOf(
    "runEvoSun" to "Evolution.EvoSun",
    "runHinton" to "hinton.HintonMain",
    "runBrightwell" to "brightwell.BrightwellMain",
    "runReading" to "reading.ReadingMain",
    "runPole" to "Evolution.Pole.PoleFrame"
).forEach { (name, main) ->
    tasks.register<JavaExec>(name) {
        group = "old programs"
        description = "Starts the old program $main."
        dependsOn(prepareRun)
        classpath = sourceSets.main.get().runtimeClasspath
        mainClass = main
        workingDir(runDirectory)
    }
}

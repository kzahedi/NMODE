// The application with its window: ./gradlew :windsor:run
plugins {
    id("nmode.java-module")
    application
}

val system = System.getProperty("os.name").lowercase()
val arm = System.getProperty("os.arch") == "aarch64"
val platform = when {
    system.startsWith("mac") -> if (arm) "mac-aarch64" else "mac"
    system.startsWith("win") -> "win"
    else -> if (arm) "linux-aarch64" else "linux"
}

dependencies {
    implementation(project(":brightwell"))
    implementation(project(":cholsey"))
    implementation(project(":reading"))
    implementation(project(":donnington"))
    implementation(project(":wallingford"))
    for (part in listOf("base", "graphics", "controls")) {
        implementation("org.openjfx:javafx-$part:${libs.versions.javafx.get()}:$platform")
    }
}

// The ready settings for "New experiment". They stay in one place, the folder examples.
val examples = rootProject.layout.projectDirectory.dir("examples").asFileTree.matching { include("*.json") }

val listExamples by tasks.registering {
    val files: FileCollection = examples
    val list = layout.buildDirectory.file("examples/list.txt")
    inputs.files(files)
    outputs.file(list)
    doLast { list.get().asFile.writeText(files.files.map { it.name }.sorted().joinToString("\n", postfix = "\n")) }
}

tasks.processResources {
    from(examples) { into("nmode/windsor/examples") }
    from(listExamples) { into("nmode/windsor/examples") }
}

application {
    mainModule = "nmode.windsor"
    mainClass = "nmode.windsor.Windsor"
    applicationDefaultJvmArgs = listOf("--enable-native-access=javafx.graphics")
}

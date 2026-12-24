// The program with its own Java, for people who have none.
//   ./gradlew :installer:image      a folder (Linux) or NMODE.app (macOS) that runs as it is
//   ./gradlew :installer:installer  .dmg on macOS, .deb on Linux (needs fakeroot)
// Both only for the kind of computer they are built on.
plugins {
    base
    `jvm-toolchains`
}

val programs = configurations.create("programs") {
    isCanBeConsumed = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}

dependencies {
    programs(project(":windsor"))
    programs(project(":newbury"))
}

val jars = tasks.register<Sync>("jars") {
    from(programs)
    into(layout.buildDirectory.dir("jars"))
}

// The second program in the package. Not "nmode", because macOS takes that and "NMODE" for the same name.
val secondProgram = tasks.register<WriteProperties>("secondProgram") {
    destinationFile = layout.buildDirectory.file("nmode-cli.properties")
    property("module", "nmode.newbury/nmode.newbury.Main")
    property("win-console", "true")
    property("java-options", "-Dfile.encoding=UTF-8")
}

val jpackage = javaToolchains.launcherFor {
    languageVersion = JavaLanguageVersion.of(libs.versions.java.get().toInt())
}.map { it.metadata.installationPath.file("bin/jpackage").asFile.path }

val mac = System.getProperty("os.name").lowercase().startsWith("mac")
val licence = rootProject.layout.projectDirectory.file("COPYING").asFile.path

fun packageTask(name: String, about: String, type: String, vararg more: String) =
    tasks.register<Exec>(name) {
        group = "distribution"
        description = about
        val out = layout.buildDirectory.dir(name)
        inputs.files(jars, secondProgram)
        outputs.dir(out)
        // jpackage does not replace what is there.
        val old = out.get().asFile
        doFirst { old.deleteRecursively() }
        executable = "jpackage"
        val program = jpackage
        doFirst { executable = program.get() }
        args(
            "--type", type,
            "--name", "NMODE",
            "--app-version", "2.0.0",
            "--description", "Evolves neural networks that control simulated robots",
            "--module-path", layout.buildDirectory.dir("jars").get().asFile.path,
            "--module", "nmode.windsor/nmode.windsor.Windsor",
            "--add-modules", "nmode.newbury,jdk.compiler",
            "--java-options", "--enable-native-access=javafx.graphics",
            "--add-launcher", "nmode-cli=" + layout.buildDirectory.file("nmode-cli.properties").get().asFile.path,
            "--dest", old.path,
            *more,
        )
    }

packageTask("image", "The program in a folder, without installing it", "app-image")
packageTask(
    "installer", "An installer for this kind of computer", if (mac) "dmg" else "deb", "--license-file", licence,
)

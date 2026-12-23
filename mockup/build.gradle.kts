// A clickable draft of the new interface, see doc/refactoring/PLAN.md. Not the application: windsor replaces it in phase 4.
plugins {
    application
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(libs.versions.java.get().toInt())
    }
}

val system = System.getProperty("os.name").lowercase()
val arm = System.getProperty("os.arch") == "aarch64"
val platform = when {
    system.startsWith("mac") -> if (arm) "mac-aarch64" else "mac"
    system.startsWith("win") -> "win"
    else -> if (arm) "linux-aarch64" else "linux"
}

dependencies {
    for (part in listOf("base", "graphics", "controls")) {
        implementation("org.openjfx:javafx-$part:${libs.versions.javafx.get()}:$platform")
    }
}

application {
    mainModule = "isee.mockup"
    mainClass = "mockup.MockUp"
    applicationDefaultJvmArgs = listOf("--enable-native-access=javafx.graphics")
}

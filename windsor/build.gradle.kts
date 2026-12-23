// The application with its window: ./gradlew :windsor:run
plugins {
    id("isee.java-module")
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
    implementation(project(":cholsey"))
    implementation(project(":reading"))
    implementation(project(":donnington"))
    implementation(project(":wallingford"))
    for (part in listOf("base", "graphics", "controls")) {
        implementation("org.openjfx:javafx-$part:${libs.versions.javafx.get()}:$platform")
    }
}

application {
    mainModule = "isee.windsor"
    mainClass = "isee.windsor.Windsor"
    applicationDefaultJvmArgs = listOf("--enable-native-access=javafx.graphics")
}
